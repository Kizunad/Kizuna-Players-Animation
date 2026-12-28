#!/usr/bin/env python3
"""对 Bedrock 动画执行 60 Hz 正向运动学采样和验收门禁。"""

from __future__ import annotations

import argparse
import json
import math
import sys
from pathlib import Path
from typing import Any

sys.path.insert(0, str(Path(__file__).resolve().parent))

import bbmodel_store
from animation_analysis import (AnimationSampler, SkeletonModel, Vec, add, attach_item_rotation, load_json, mat_point,
                                rotation_matrix, sample_times, scale, sub)


# 第 3 节的命名常量。先以现有三段基线校准，改动时同步更新
# docs/animation-acceptance.md，不在动作资源中静默放宽。
EFFECTIVE_ROTATION_DEG = 3.0
EFFECTIVE_POSITION_PX = 0.3
MAX_ELBOW_KNEE_DEG = 150.0
MAX_WRIST_DEG = 120.0
MAX_ANKLE_DEG = 75.0
MAX_NECK_DEG = 75.0
MAX_WAIST_DEG = 45.0
MAX_CHEST_DEG = 60.0
MAX_ANGULAR_SPEED_DEG_S = 720.0
MAX_JERK_DEG_S3 = 1_500_000.0
# run 的既有 40 Hz 步态关键帧在 60 Hz 采样时会出现约 1,682°/s 的
# 小腿峰值；不改动已确认的 walk/run 资源，循环步态采用独立校准上限。
MAX_CYCLIC_SPEED_DEG_S = 1_800.0
MAX_CYCLIC_JERK_DEG_S3 = 7_000_000.0
MAX_IMPACT_SPEED_DEG_S = 1_800.0
MAX_IMPACT_JERK_DEG_S3 = 7_000_000.0
# 爆发窗口（索引 burst_windows）：只允许闪避与轻步，每段动作至多声明一段（蹬伸起跳），不超过 0.08 s。
# 窗口内角速度、角加加速度用放宽上限，窗口外仍按一次性动作的严格上限；差分按末帧时刻归属，与 impact_window 相同。
MAX_BURST_SPEED_DEG_S = 1_500.0
MAX_BURST_JERK_DEG_S3 = 6_000_000.0
MAX_BURST_WINDOW_S = 0.08
GROUND_TOLERANCE_PX = 0.25
MAX_FOOT_SLIP_PX = 0.5
# 鞋底哪几点算踩着：比这只脚最低点高不过这么多。脚趾下压、以前掌旋身时前掌略高于趾尖，也是支点；
# 整只脚平移时几点一起动，放宽它不会放过真滑。
SOLE_CONTACT_SPREAD_PX = 0.5
MAX_SEAM_POSITION_PX = 0.05
MAX_SEAM_SPEED_DEG_S = 12.0
# 原地循环步态的支撑脚会沿资源 +Z 方向后移；这里检查接触期间相对 root
# 的速度是否近似恒定，而不是把有意的步态位移当成“脚底滑动”。
MAX_GAIT_SUPPORT_SPEED_VARIATION_PX_S = 8.0
MIN_GAIT_CONTACT_FRAMES = 3
MAX_GAIT_CENTER_OFFSET_PX = 8.0
# 防止把同一条曲线乘不同系数伪装成全身联动。相关性取绝对值，因左右镜像
# 可能只改变符号；峰值必须落在同一采样帧才计入伪造对。
CURVE_CORRELATION_THRESHOLD = 0.98
MAX_CORRELATED_PAIR_RATIO = 0.20
CORRELATED_PEAK_FRAME_DISTANCE = 1
PEAK_ORDER_FRAME_TOLERANCE = 2
MULTI_AXIS_ROTATION_DEG = 3.0
MIN_MULTI_AXIS_BONES = 3


# 兵器在挂点局部的几何（像素，主手、副手同一套）：柄尾、尖端两点连成中心线，锤另有锤头方块。
# 数值由原版模型的第三人称 display 经 Rig.itemTransform 换算；只量中心线，不算兵器自身的粗细。
WEAPON_SHAPES: dict[str, dict[str, Any]] = {
    # 坑边来的人那把长铁钳：约 1 格长，右手握在后半截。
    "tongs": {"line": ((0.0, 2.0, 3.0), (0.0, -0.8, -14.0))},
    # 长柄斧照 menpai_axe 的手持模型量：柄尾到斧尖，斧头是薄片。
    "long_axe": {"line": ((0.0, 2.0, 16.8), (0.0, 0.0, -28.6)), "head": ((0.0, 0.0, -19.0), (0.0, 0.0, -27.0), (0.5, 3.5))},
    # 流火雁翎刀按实物模型的第三人称 display 量：柄尾到刀尖。
    "flowing_ember": {"line": ((0.0, 3.0, 9.3), (0.0, 0.4, -19.6))},
    # 坠星长剑同上。
    "falling_star": {"line": ((0.0, 3.0, 10.4), (0.0, -2.6, -21.2))},
    "sword": {"line": ((0.0, 2.0, 4.9), (0.0, -1.2, -13.5))},
    "axe": {"line": ((0.0, 2.0, 4.9), (0.0, -1.2, -13.5))},
    "staff": {"line": ((0.0, 2.0, 13.8), (0.0, 2.0, -17.8))},
    "spear": {"line": ((0.0, 2.0, 16.6), (0.0, 2.0, -20.6))},
    "mace": {"line": ((0.0, 2.7, 5.8), (0.0, -0.8, -14.5)), "head": ((0.0, 0.1, -9.3), (0.0, -0.8, -14.5), 2.6)},
    # 照照水匕的模型量：比护手双刀短 2。
    "spring_mirror": {"line": ((0.0, 2.9, 7.7), (0.0, -0.6, -10.1))},
    # 照寒戟、暑戟的模型量：杆长 25、月牙是薄片（厚 1、宽 4.4），不是锤头那样的方块。
    "halberd": {"line": ((0.0, 3.5, 10.6), (0.0, -1.3, -14.7)), "head": ((0.0, 0.5, -4.0), (0.0, -0.6, -12.5), (0.5, 2.2))},
    # 短兵照最长的护手双刀量；盾是左手外侧的一面圆板（藤牌：半径 7.4、离手 0.5～4.5），按板面取点，不是中心线。
    "dagger": {"line": ((0.0, 2.9, 7.7), (0.0, -0.8, -12.0))},
    "shield": {"plate": ((0.5, 2.5, 4.5), (0.0, 0.0, 2.0), 7.4)},
    # 以下几种按各仓正式手持模型（第三人称 display）在挂点局部的实际伸展量出，同类取最长的一件。
    "bow": {"line": ((-1.9, -0.6, 15.2), (3.4, 1.6, -11.6))},
    "crossbow": {"line": ((1.1, 6.1, 0.0), (-4.4, -9.6, 0.0))},
    "fan": {"line": ((0.0, 2.7, 5.6), (0.0, -0.9, -8.6))},
    "whip": {"line": ((0.0, 3.2, 12.2), (0.0, -2.1, -15.9))},
    "hoe": {"line": ((0.0, 2.4, 3.6), (0.0, -2.5, -10.6))},
    "lantern": {"line": ((-0.2, 1.1, 3.9), (2.3, -5.5, -6.3))},
    "gourd": {"line": ((0.0, 1.0, 1.4), (0.0, 1.0, -7.4))},
    "bench": {"line": ((-1.2, 0.0, 0.0), (12.4, 0.0, 0.0))},
}
# 剪辑 ID 前缀 → 拿的兵器；先写的先认。新的持械剪辑族必须在这里登记，否则量不到。弓弩、三叉戟的握姿各异，不在内。
WEAPON_PREFIXES: tuple[tuple[str, str | None], ...] = (
    ("gesture_treasure_ungird", "sword"), ("gesture_treasure_hand_sword", "sword"),      # 连鞘剑，握在左手
    # 宿敌手里夺来的那件按剑量（长枪另量过，见 PROGRESS-progress-a.md）；坑边来的人的长铁钳。
    ("gesture_passer_nemesis_heft", "sword"), ("gesture_passer_nemesis_brandish", "sword"), ("gesture_passer_nemesis_claim", "sword"), ("gesture_passer_nemesis_yield", "sword"), ("gesture_passer_nemesis_offer", "sword"), ("gesture_passer_seeker_tongs", "tongs"), ("gesture_passer_seeker_shade", "tongs"), ("gesture_passer_seeker_test_heat", "tongs"),
    # 长兵器左键送远（long_reach 组）：排在 attack_ 前面。
    ("attack_staff", "staff"), ("attack_longaxe", "long_axe"),
    # 大头目右手一直拿着刀。
    ("idle_outlaw_", "sword"), ("gesture_outlaw_", "sword"),
    # 拔惊蛰：剑拔出石头以后在右手里。
    ("player_thunder_draw", "sword"),
    # 山寨大头目拿流火，费听潮拿坠星；ember_ 四式写全名，炽焰呼吸也用 ember_ 开头。
    ("ember_chop", "flowing_ember"), ("ember_sweep", "flowing_ember"), ("ember_spin", "flowing_ember"), ("ember_upcut", "flowing_ember"), ("gesture_fort_chief_", "flowing_ember"),
    ("gesture_fei_tingchao_lay_sword", "falling_star"), ("gesture_fei_tingchao_yield_sword", "falling_star"),
    ("gate_", "staff"), ("gun_", "staff"),
    ("ferry_", "spear"), ("changbing_", "spear"), ("spear_", "spear"),
    ("hammer_", "mace"), ("chui_", "mace"),
    ("door_breaker_", "axe"), ("player_hungry_box_pry", "axe"), ("illager_vindicator_", "axe"),
    ("dao_", "sword"), ("saber_", "sword"), ("weijian_", "sword"), ("wj_", "sword"), ("yunxi_", "sword"),
    ("taiji_", "sword"), ("piglin_sword_", "sword"), ("xunxi_held_thrust", "sword"), ("xunxi_back_lift", "sword"),
    ("attack_", "sword"), ("block_one_hand", "sword"), ("block_two_hand", "sword"), ("guard_weapon", "sword"),
    ("idle_fame_bounty_hunter", "sword"), ("gesture_fame_bounty_hunter_", "sword"),
    # 锻打的进入段右手先拿剑、第 0.8 秒才抓锤：整段按剑量，抓锤以后另用锤子量过（docs/animation-specs/PROGRESS-smith.md）。
    ("idle_smith_reforge_enter", "sword"), ("idle_smith_reforge", "mace"), ("idle_smith_", "sword"), ("gesture_smith_", "sword"),
    ("idle_chenke_", "sword"), ("gesture_chenke_", "sword"),
    # 神兵待机：匕首先按剑形量（比真匕首长，只会偏严）；弓不登记。
    ("weaponidle_heavy_", "mace"), ("weaponidle_pole_", "staff"),
    ("weaponidle_sword_", "sword"), ("weaponidle_saber_", "sword"), ("weaponidle_dagger_", "sword"), ("weaponidle_spirit_", "sword"),
    # 山贼磨的、寻仇少年垂着的，都是主手里那把剑。
    ("idle_bandit_whet", "sword"), ("idle_avenger_hilt", "sword"),
    # 费听潮拭剑、走剑，手里是原版铁剑。
    ("idle_fei_", "sword"),
    # 埋人立碑：动土三段手里是锹，按剑形量。
    ("player_burial_dig", "sword"),
    # 四只鞘的拔、收。
    ("iron_hoop_sheath_", "sword"), ("falling_star_sheath_", "sword"), ("baleful_star_sheath_", "sword"), ("tide_bone_sheath_", "sword"),
    # 后六只：匕首、两把短戟照自己的尺寸量。
    ("flowing_ember_yi_sheath_", "sword"), ("frost_letter_sheath_", "sword"), ("waking_thunder_sheath_", "sword"), ("spring_mirror_sheath_", "spring_mirror"),
    ("cold_halberd_sheath_", "halberd"), ("heat_halberd_sheath_", "halberd"),
    # 战斗架势变体：按手里拿的类别登记（docs/animation-specs/PROGRESS-stance-variants.md）。
    ("stance_sword_", "sword"), ("stance_saber_", "sword"), ("stance_heavy_", "mace"),
    ("stance_dual_", "dagger"), ("stance_dagger_", "dagger"), ("stance_shield_", "sword"),
    # 战斗架势变体：按手里拿的类别登记。暗器两种（袖箭绑在小臂上、镖捏在指间）比手还短，不量。
    ("stance_spear_", "spear"), ("stance_staff_", "staff"), ("stance_bow_", "bow"), ("stance_crossbow_", "crossbow"),
    ("stance_fan_", "fan"), ("stance_whip_", "whip"), ("stance_prop_lantern_", "lantern"), ("stance_prop_gourd_", "gourd"),
    ("stance_prop_hoe_", "hoe"), ("stance_prop_bench_", "bench"),
    # 出身支线前半：路小棠的剑、屠掌柜的杀猪刀（按剑形量，比真刀长，只会偏严）。提灯照地、踢石子手里没有剑，写 None 先认走。
    ("idle_branch_manual_brother_search", None), ("idle_branch_manual_brother_pebble", None),
    ("idle_branch_manual_brother", "sword"), ("gesture_branch_manual_brother_", "sword"),
    ("idle_branch_pork_creditor", "sword"), ("gesture_branch_pork_creditor_talk", "sword"),
    # 发袖箭时另一只手拿着的兵器，按剑量；在哪只手见 OTHER_HAND_WEAPON_PREFIXES。
    ("sleeve_arrow_level_armed", "sword"), ("sleeve_arrow_aim_armed", "sword"),
    ("sleeve_arrow_fire_armed", "sword"), ("sleeve_arrow_ease_armed", "sword"),
)
# 兵器不在出招那只手上：_off 是左臂发箭，剑在右手；没有 _off 的反过来。
OTHER_HAND_WEAPON_PREFIXES = ("sleeve_arrow_level_armed", "sleeve_arrow_aim_armed",
                              "sleeve_arrow_fire_armed", "sleeve_arrow_ease_armed")
# 两只手都拿着东西的剪辑族：前缀 → 另一只手里的东西，同一道门一起量。
OFFHAND_PREFIXES: tuple[tuple[str, str], ...] = (("stance_dual_", "dagger"), ("stance_shield_", "shield"))
WEAPON_BODY_TOLERANCE_PX = 1.0
WEAPON_SAMPLE_STEP_PX = 0.5
# 拔、收剪辑里兵器不是全程在手：到手、离手的时刻就是剪辑 timeline 的 equip / release，游戏里换手读的是同一处（Quickbar 的 DrawClip）。
# 只认这两种后缀：别的剪辑的 release 是放箭、撒东西，不是兵器离手。游戏按整刻换手，两边各多量一刻。
WEAPON_HELD_MARKERS = (("_draw", "equip"), ("_stow", "release"))
WEAPON_HELD_MARGIN_S = 0.05
# 把兵器交出去的手势：松手那一刻（timeline 的 release）起兵器不在手里。
WEAPON_HANDOVER_IDS = {"gesture_passer_nemesis_yield", "gesture_passer_nemesis_offer", "gesture_fei_tingchao_yield_sword", "gesture_fort_chief_yield"}


YUNXI_IDS = {"yunxi_" + move + hand for move in
             ("wind_thrust", "moon_lift", "cloud_cleaver", "flash_parry", "flash_parry_hit", "flash_parry_lower")
             for hand in ("", "_off")}
# 尸修八段（僵尸借玩家骨架播，见 docs/animation-specs/undead_*.md）：纵是跳跃、掐和尸毒是攻击，吸、铜皮、拜月也是
# 全身动作，八段都按全身查。
UNDEAD_IDS = {"undead_leap", "undead_bronze_hide", "undead_moon_bow", "undead_moon_bow_hold", "undead_throttle",
              "undead_throttle_hold", "undead_inhale", "undead_corpse_venom"}
# 猪灵服金诀两段（猪灵借玩家骨架播，见 docs/animation-specs/swallow_gold.md、gold_cast.md）：服金弯腰探囊、低头送嘴，
# 铸金弓身合掌，都按全身查。
PIGLIN_GOLD_IDS = {"swallow_gold", "gold_cast"}
# 傀儡两式（铁傀儡、铜傀儡借玩家骨架播，见 docs/animation-specs/golem_heave.md、golem_flood.md）和玩家对傀儡用经络凿
# （golem_chisel_carve.md），以及傀儡自己的硬挡三段和踉跄（golem_guard*.md、golem_stagger.md，替换类人共用的
# guard_arms*、status_stagger），铜傀儡按自己比例另做的五段（golem_copper_*）：都按全身查。
GOLEM_IDS = {"golem_heave", "golem_flood", "golem_chisel_carve", "golem_guard", "golem_guard_hit", "golem_guard_lower",
             "golem_stagger", "golem_copper_heave", "golem_copper_flood", "golem_copper_guard", "golem_copper_guard_hit",
             "golem_copper_guard_lower"}
# 复用普查修复（REUSE-FIX-TASK.md「一、动作」）：唤魔者、幻术师各法术的施法，卫道士举斧，陈恪守架三段，商人递货。
# 都借 PA 玩家骨架由 PA-Mobs 播，全身参与；熬药副手三段是左臂覆盖层，登记在 ARM_OVERLAY_IDS。
REUSE_FIX_IDS = {"illager_evoker_fangs", "illager_evoker_summon", "illager_evoker_wololo", "illager_illusioner_mirror",
                 "illager_illusioner_blind", "illager_vindicator_axe_ready", "rival_guard", "rival_guard_hit",
                 "rival_guard_lower", "merchant_hand_over", "suxi_enter",
                 "xunxi_side_step_left", "xunxi_side_step_right", "xunxi_side_step_left_off", "xunxi_side_step_right_off"}
FULL_BODY_IDS = {
    "slip_left", "slip_right", "slip_back_left", "slip_back_right", "slip_forward", "slip_duck", "move_slide_hop",
    # 长兵器左键送远（long_reach 组）：FULL_BODY_IDS
    "spear_lunge", "spear_lunge_off",
    "spear_lunge_near", "spear_lunge_near_off",
    "attack_staff", "attack_staff_off",
    "attack_staff_near", "attack_staff_near_off",
    "attack_longaxe", "attack_longaxe_off",
    "attack_longaxe_near", "attack_longaxe_near_off",
    # 长兵器左键送远（long_reach 组）：完 FULL_BODY_IDS
    *GOLEM_IDS,
    *YUNXI_IDS,
    *UNDEAD_IDS,
    *PIGLIN_GOLD_IDS,
    "inner_jishi",
    "inner_tahui",
    "inner_bengyan",
    "inner_tuimo",
    "inner_dangang",
    "inner_chenzhuang",
    *REUSE_FIX_IDS,
    "jump",
    "equip_helmet", "equip_helmet_off", "equip_chestplate", "equip_chestplate_off",
    "equip_leggings", "equip_leggings_off", "equip_boots", "equip_boots_off",
    "attack", "attack_main", "attack_off", "mine", "mine_main", "mine_off",
    "climb", "swim", "ride", "sleep", "elytra", "qinggong_wall_kick", "qinggong_wall_climb",
    "qinggong_air_step", "qinggong_water_run", "qinggong_water_sink", "qinggong_wall_run_right", "qinggong_wall_run_left", "qinggong_wall_climb_fast", "qinggong_glide_open", "qinggong_glide", "qinggong_glide_land",
    "dodge_forward", "dodge_back", "dodge_left", "dodge_right",
    "move_slide_enter", "move_slide", "move_slide_exit", "move_roll", "move_slide_jump", "move_wall_run_up",
    "technique_dash_forward", "technique_dash_back", "technique_dash_left", "technique_dash_right", "technique_leap",
    "block_two_hand", "block_two_hand_hit",
    "guard_arms", "guard_arms_lower", "guard_arms_hit",
    "guard_weapon", "guard_weapon_lower", "guard_weapon_hit",
    "rattan_shield_raise", "rattan_shield_hold", "rattan_shield_hit", "rattan_shield_lower",
    "rattan_shield_raise_off", "rattan_shield_hold_off", "rattan_shield_hit_off", "rattan_shield_lower_off",
    "door_breaker_knock", "door_breaker_knock_off", "door_breaker_cleave", "door_breaker_cleave_off",
    "door_breaker_ram", "door_breaker_ram_off", "door_breaker_hook", "door_breaker_hook_off",
    "door_breaker_sweep", "door_breaker_sweep_off", "door_breaker_close", "door_breaker_close_off",
    "door_breaker_chain", "door_breaker_chain_off", "door_breaker_finale", "door_breaker_finale_off",
    "peddler_snap_kick", "peddler_push_kick", "peddler_ground_sweep", "peddler_roundhouse", "peddler_triple_kick",
    "peddler_mule_kick", "peddler_flying_kick", "peddler_axe_kick", "peddler_whirlwind", "peddler_horse_stance",
    "wayfarer_full_draw", "wayfarer_full_draw_off", "wayfarer_pearls", "wayfarer_pearls_off",
    "wayfarer_bow_strike", "wayfarer_bow_strike_off", "wayfarer_repeater", "wayfarer_repeater_off",
    "wayfarer_gale", "wayfarer_gale_off", "wayfarer_kneeling", "wayfarer_kneeling_off",
    "wayfarer_parthian", "wayfarer_parthian_off", "wayfarer_arrow_rain", "wayfarer_arrow_rain_off",
    "wayfarer_convergence", "wayfarer_convergence_off", "wayfarer_dry_draw", "wayfarer_dry_draw_off",

    "evoker_metal_arms", "evoker_earth_legs", "evoker_fire_heart", "evoker_water_return", "evoker_wood_sinew",
    "evoker_metal_edge", "evoker_earth_quake", "evoker_fire_burn", "evoker_water_frost", "evoker_wood_thunder",
    "evoker_refine_lung", "evoker_refine_spleen", "evoker_refine_heart", "evoker_refine_kidney", "evoker_refine_liver",
    "inner_lvxi", "inner_shouwan", "inner_anxiong", "inner_quxi", "inner_chuibi", "inner_xiedan",
    "witch_imbibe", "witch_anoint_arms", "witch_anoint_legs", "witch_lob_seed", "witch_fling_seed",
    "witch_spray_trigger", "witch_brew", "status_stagger",
    "herb_knife_draw", "herb_knife_cut",
    "villager_crushing_fist", "villager_golem_lift", "villager_shoulder_throw", "villager_dummy_drill",
    "villager_inch_power", "villager_wrist_lock",
    "piglin_sword_wind_around", "piglin_sword_wind_around_off", "piglin_sword_quiver", "piglin_sword_quiver_off",
    "piglin_sword_spring_back", "piglin_sword_spring_back_off",
    "piglin_sword_coil", "piglin_sword_coil_off", "piglin_sword_molten", "piglin_sword_molten_off",
    "piglin_sword_gold_splash", "piglin_sword_gold_splash_off",
}

# 昧妄（贡献者 NPC）的专属动作：火边坐三段 + 挨打快起，坐着的八个手势，站着的两个。
MEIWANG_SEATED_GESTURES = tuple(f"gesture_meiwang_{name}" for name in (
    "pick_teeth", "gourd_tap", "toss_bean", "wipe_hands", "temple_tap", "shrug", "gourd_wave",
    "gourd_give"))
MEIWANG_IDS = {"idle_meiwang_fireside_enter", "idle_meiwang_fireside", "idle_meiwang_fireside_exit",
               "idle_meiwang_fireside_exit_quick", *MEIWANG_SEATED_GESTURES,
               "gesture_meiwang_size_up", "gesture_meiwang_slink"}
# 盲眼算命人（孤星线，玩家骨架）：生火（站起跪下再站起）、摆卦三段，坐着的五个手势。
SEER_SEATED_GESTURES = tuple(f"gesture_seer_{name}" for name in (
    "stoke", "listen", "recite", "nudge_bowl", "feel_collar"))
SEER_IDS = {"gesture_seer_kindle", "idle_seer_divine_enter", "idle_seer_divine", "idle_seer_divine_exit",
            *SEER_SEATED_GESTURES}

GRIP_IDS = {
    # 长兵器左键送远（long_reach 组）：GRIP_IDS
    "spear_lunge", "spear_lunge_off",
    "spear_lunge_near", "spear_lunge_near_off",
    "attack_staff", "attack_staff_off",
    "attack_staff_near", "attack_staff_near_off",
    "attack_longaxe", "attack_longaxe_off",
    "attack_longaxe_near", "attack_longaxe_near_off",
    # 长兵器左键送远（long_reach 组）：完 GRIP_IDS
    *YUNXI_IDS,
    "attack", "attack_main", "attack_off", "mine", "mine_main", "mine_off", "use_item",
    "use_item_main", "use_item_off", "place_block", "place_block_off", "spyglass", "spyglass_off",
    "toot_horn", "toot_horn_off", "crossbow_charge", "crossbow_charge_off", "crossbow_hold",
    "crossbow_hold_off", "brush", "brush_off", "eat", "eat_off", "drink", "drink_off",
    "block_shield", "block_shield_off", "block_one_hand", "block_one_hand_hit", "block_two_hand",
    "block_two_hand_hit", "bow_draw", "bow_draw_off", "trident_charge", "trident_charge_off",
    "guard_arms", "guard_arms_lower", "guard_arms_hit",
    "guard_weapon", "guard_weapon_lower", "guard_weapon_hit",
    "rattan_shield_raise", "rattan_shield_hold", "rattan_shield_hit", "rattan_shield_lower",
    "rattan_shield_raise_off", "rattan_shield_hold_off", "rattan_shield_hit_off", "rattan_shield_lower_off",
    "door_breaker_knock", "door_breaker_knock_off", "door_breaker_cleave", "door_breaker_cleave_off",
    "door_breaker_ram", "door_breaker_ram_off", "door_breaker_hook", "door_breaker_hook_off",
    "door_breaker_sweep", "door_breaker_sweep_off", "door_breaker_close", "door_breaker_close_off",
    "door_breaker_chain", "door_breaker_chain_off", "door_breaker_finale", "door_breaker_finale_off",
    "peddler_snap_kick", "peddler_push_kick", "peddler_ground_sweep", "peddler_roundhouse", "peddler_triple_kick",
    "peddler_mule_kick", "peddler_flying_kick", "peddler_axe_kick", "peddler_whirlwind", "peddler_horse_stance",
    "wayfarer_full_draw", "wayfarer_full_draw_off", "wayfarer_pearls", "wayfarer_pearls_off",
    "wayfarer_bow_strike", "wayfarer_bow_strike_off", "wayfarer_repeater", "wayfarer_repeater_off",
    "wayfarer_gale", "wayfarer_gale_off", "wayfarer_kneeling", "wayfarer_kneeling_off",
    "wayfarer_parthian", "wayfarer_parthian_off", "wayfarer_arrow_rain", "wayfarer_arrow_rain_off",
    "wayfarer_convergence", "wayfarer_convergence_off", "wayfarer_dry_draw", "wayfarer_dry_draw_off",

    "evoker_grip", "evoker_grip_off",
    "spear_charge", "spear_charge_off", "spear_stab", "spear_stab_off",
    "witch_imbibe", "witch_anoint_arms", "witch_anoint_legs", "witch_lob_seed", "witch_fling_seed",
    "witch_spray_trigger", "witch_brew",
    "herb_knife_draw", "herb_knife_cut",
    "villager_crushing_fist", "villager_golem_lift", "villager_shoulder_throw", "villager_dummy_drill",
    "villager_inch_power", "villager_wrist_lock",
    "piglin_sword_wind_around", "piglin_sword_wind_around_off", "piglin_sword_quiver", "piglin_sword_quiver_off",
    "piglin_sword_spring_back", "piglin_sword_spring_back_off",
    "piglin_sword_coil", "piglin_sword_coil_off", "piglin_sword_molten", "piglin_sword_molten_off",
    "piglin_sword_gold_splash", "piglin_sword_gold_splash_off",
    "idle_lamp_tend_enter", "idle_lamp_tend", "idle_lamp_tend_exit", "gesture_sleeve_pinch",
    "idle_read_ground_enter", "idle_read_ground", "idle_read_ground_exit", "gesture_spine_tap",
    "idle_seal_pouch_enter", "idle_seal_pouch", "idle_seal_pouch_exit", "gesture_condition",
    # 昧妄（贡献者 NPC）右手一直拎着黑陶小葫芦。
    *MEIWANG_IDS,
}

# 跃步与 jump 同类：整段在空中，着地口径由原型自查的脚底高度代替（docs/animation-specs/technique_leap.md 第 9 节）。
# 二段跳整段在空中；失速下沉是脚下一空往水里沉（0.1.2 轻功，docs/animation-specs/qinggong_air_step.md、qinggong_water_sink.md）。
NON_STANDING_IDS = {"move_ledge_climb", "move_ledge_hang_one", "move_slide_jump", "move_wall_run_up", "meditate", "jump", "technique_leap", "qinggong_wall_kick", "qinggong_wall_climb", "qinggong_air_step", "qinggong_water_sink", "qinggong_wall_run_right", "qinggong_wall_run_left", "qinggong_wall_climb_fast", "qinggong_glide_open", "qinggong_glide", "climb", "swim", "ride", "sleep", "elytra"}
# 站立循环：静止潜行双脚全程锁定，循环动作也要检查脚底、滑动与重心。
# 村民骨架版剪辑以这个后缀结尾，只在 --robed 给的几何上量（docs/animation-specs/PROGRESS-npc-poses.md 第 2 节）。
ROBED_SUFFIX = "_robed"
# 日常站姿与蹲坐的循环和架势站姿一样查站立地面：换脚、踱步也要不滑、重心在支撑面内。
IDLE_LOOP_IDS = {f"idle_{pose}{suffix}"
                 for pose in ("akimbo", "arms_crossed", "squat", "hands_behind", "lean_counter")
                 for suffix in ("", ROBED_SUFFIX)} | {
    "idle_lamp_tend", "idle_read_ground", "idle_weigh_herbs", "idle_seal_pouch",
    # 剧情人物的活计：抛铜钱、磨刀、抱头、按剑手、扫地、擦桌、抿酒两脚不离地；捆着手是坐着；失主来回倒脚，迈步那几下另有失衡窗。
    "idle_bandit_coin", "idle_bandit_whet", "idle_frantic_clutch", "idle_avenger_hilt", "idle_cartowner_pace",
    "idle_disciple_sweep", "idle_innkeeper_wipe", "idle_traveler_bound", "idle_guest_sip",
    # 费听潮拭剑、走剑，渡口账房拨算盘、翻账：都站着。
    "idle_fei_wipe_sword", "idle_fei_solo_sword", "idle_clerk_abacus", "idle_clerk_ledger",
    # 拄拐站着：两脚不离地，伤脚前掌点着。
    "medical_crutch_idle_left", "medical_crutch_idle_right",
    # 白苇馆主看练剑、苦主攥衣角、比武围观（踮脚张望、攥拳较劲）：都站着，两脚着地。
    "idle_guan_watch", "idle_fame_aggrieved", "idle_onlook_crane", "idle_onlook_crane_robed",
    "idle_onlook_tense", "idle_onlook_tense_robed",
    # 江湖榜席主的活计：压腿、撑篙、理缆绳、试掌，都站着，两脚不离地。
    "idle_he_leg_press", "idle_ye_pole_punt", "idle_ye_coil_rope", "idle_guan_palm_post",
    # 埋人立碑的动土：两脚扎开站定，铲土、撂土、拍坟头都不挪脚。
    "player_burial_dig",
    # 出身支线后半（孤星 L2–L6、重生 R3–R5）的活计：蹲着、站着，两脚着地；岳守时挪一步按迈步算。
    "idle_branch_roof_thief", "idle_branch_escort_mother", "idle_branch_escort_mother_bowl", "idle_branch_mill_owner",
    "idle_branch_sick_child_mother", "idle_branch_false_star", "idle_branch_mule_captain", "idle_branch_caravan_cook",
    "idle_branch_mule_boy", "idle_branch_caravan_timekeeper", "idle_branch_cliff_guide", "idle_branch_young_escort_eat",
    "idle_branch_lame_healer", "idle_branch_tip_buyer", "idle_branch_inn_clerk",
    "idle_branch_young_escort", "idle_branch_village_spokesman", "idle_branch_cliff_guide_prone", "idle_branch_boat_sister",
    # 出身支线前半（铜钟镇、药人谷、断碑冢等）的活计：站着，两脚着地；褚有田量缺口踮着脚，另在 TIPTOE_IDS。
    "idle_branch_bell_headman", "idle_branch_bell_headman_measure", "idle_branch_feast_cook", "idle_branch_porter_head",
    "idle_branch_bacon_boy", "idle_branch_bacon_boy_mimic", "idle_branch_bacon_boy_ready", "idle_branch_joiner",
    "idle_branch_joiner_wait", "idle_branch_tofu_girl", "idle_branch_rope_boy", "idle_branch_wine_keeper",
    "idle_branch_manual_brother", "idle_branch_manual_brother_search", "idle_branch_manual_brother_pebble",
    "idle_branch_manual_sister_stand", "idle_branch_rope_boy_incense", "idle_branch_star_seeker",
    # 踏江老人背手看水。
    "idle_river_elder",
    # 蹲着按函、转铜片，搂着石匣站着，两手盘闸轮：脚都不挪。
    "player_wax_case_press", "player_qi_path_hold", "player_casket_hold", "player_sluice_turn",
}
# 生人平和待机的站姿循环（垂手站和五种站姿）同样两脚着地，换脚、踱步不滑。
CALM_LOOP_IDS = {f"calm_{pose}{suffix}"
                 for pose in ("hands_down", "hands_behind", "akimbo", "arms_folded", "belt", "sleeves")
                 for suffix in ("", ROBED_SUFFIX)}
# 踮脚：脚跟抬起来、前掌着地，踝本来就要升高，拿踝点量会把抬脚跟当成滑脚。
# 这几段改量脚尖前沿着地那条边的左右、前后位移（踝点那一路不看前后，这里要看），阈值不变。
TIPTOE_IDS = ({f"idle_onlook_crane{part}{suffix}" for part in ("", "_enter", "_exit") for suffix in ("", ROBED_SUFFIX)}
              | {f"idle_branch_bell_headman_measure{part}" for part in ("", "_enter", "_exit")})   # 褚有田踮脚量钟
# 战斗架势变体的待机循环：两脚钉在地上，查陷地、滑脚和重心。逐个列名，新变体必须加进来，不然循环段不查脚。
STANCE_VARIANT_LOOP_IDS = {f"stance_{name}_idle" for name in (
    "spear_level", "spear_low", "sword_high", "sword_level", "unarmed_ball", "unarmed_boxer", "unarmed_bridge",
    "unarmed_crane", "unarmed_drunk", "unarmed_elbow", "unarmed_longfist", "unarmed_santi", "unarmed_snake", "unarmed_tiger",
    "unarmed_beckon", "unarmed_folded", "unarmed_beast", "unarmed_horse", "unarmed_grapple", "unarmed_wounded", "unarmed_brawler",
    "unarmed_slant", "unarmed_palm", "unarmed_hidden", "dagger_forward", "dagger_reverse", "dual_cross", "dual_stagger",
    "dual_wide", "heavy_overhead", "heavy_planted", "heavy_shoulder", "saber_cross", "saber_drag", "saber_high",
    "shield_front", "shield_open", "sword_back", "sword_low", "bow_half", "bow_low", "crossbow_aim",
    "crossbow_low", "dart_fingers", "dart_sleeve", "fan_point", "fan_veil", "prop_bench", "prop_gourd",
    "prop_hoe", "prop_lantern", "spear_back", "staff_armpit", "staff_brow", "staff_shoulders", "whip_swing",
    "whip_wrap")}
# 尸修拜月、掐的保持循环同样两脚锁定。
STANDING_LOOP_IDS = ({"rattan_shield_hold", "rattan_shield_hold_off", "sleeve_arrow_ready", "sleeve_arrow_aim", "plum_dart_aim", "plum_dart_cock", "iron_lotus_aim", "locust_stone_aim", "sleeve_arrow_ready_off", "sleeve_arrow_aim_off", "sleeve_arrow_aim_armed", "sleeve_arrow_aim_armed_off", "sneak", "stance_idle", "undead_moon_bow_hold", "undead_throttle_hold"} | IDLE_LOOP_IDS
                     | CALM_LOOP_IDS | STANCE_VARIANT_LOOP_IDS)
# 坐地与蹲：凡是最低点贴地的骨都算支撑（臀、袍子、大腿、小腿、撑地的手），重心投影落在这些接地点的
# 包围盒加支撑余量内；坐着的帧不查脚滑，改查臀在着地期间不滑。
# 算命人生火是单膝跪地（右膝、小腿着地承重），也按触地即支撑查。
# 求饶是右膝跪地（膝、小腿着地承重），同算命人生火按触地即支撑查；护物求饶站着，不在这里。
GROUND_SUPPORT_PREFIXES = (
                           # 看香头跪坐；宿敌认栽、奉还单膝跪着：膝和小腿也是支撑面。
                           "idle_incense_gaze", "gesture_passer_nemesis_yield", "gesture_passer_nemesis_offer",
                           # 揭榜的大头目、盗墓贼：坐着磨刀、扶刀单膝跪、蹲着翻土、跪地抱头，以及从这些姿势起落的几段。
                           "idle_outlaw_", "gesture_outlaw_", "idle_grave_robber_", "gesture_grave_robber_",
                           # 守霜信的人盘腿坐着，臀和腿着地，起身从坐着起；拔惊蛰弓步俯身，前脚掌、后脚尖撑着地。
                           "idle_frost_keeper_", "gesture_frost_keeper_", "player_thunder_",
                           # 单膝跪地：喂饿匣、埋匣起土、铁匠跪着拖匣开匣，膝和小腿算支撑。
                           "player_hungry_box_", "player_cache_bury", "player_cache_unearth", "gesture_backroom_drag_case", "gesture_backroom_wait", "gesture_backroom_open_case",
                           # 大头目认输：右膝跪地，膝和小腿承重，同求饶。
                           "gesture_fort_chief_yield",
                           "stance_unarmed_beast",  # 低伏扑击：右手撑地承重。
                           "gesture_react_plead", "campfire_", "idle_squat", "idle_meiwang_fireside", *MEIWANG_SEATED_GESTURES,
                           "idle_seer_divine", *SEER_SEATED_GESTURES, "gesture_seer_kindle",
                           "idle_read_ground", "gesture_spine_tap",
                           # 0.1.2 带伤赶路的坐地裹伤：坐着那段靠胯和大腿着地。
                           "gesture_passer_wounded_dress",
                           # 0.1.2 重做的腿上包扎、上夹板：右膝跪地，膝和小腿也是支撑面。
                           "medical_wrap_leg", "medical_splint_leg",
                           # 自己治伤：坐地给手臂上夹板、单膝跪着缠躯干、从坐蹲跪的半道撑地站起来，臀、膝、小腿和撑地的手着地。
                           "medical_splint_arm_seated", "medical_wrap_torso_kneeling", "medical_drop_and_rise",
                           # 姜照砚坐石闭目：坐着，臀、大腿和盘着的那条腿着地；坐下、起身也按触地即支撑查。
                           "idle_jiang_sit_rock",
                           # 柴房旅人捆着手：抱膝坐地，臀和两脚着地。
                           "idle_traveler_bound",
                           # 出身支线：蒯家旺倒完土豆坐下、连横舟坐在火边削木船（进出、撞肩、匀酒都坐着）。
                           "idle_branch_mill_owner_heap", "gesture_branch_mill_owner_dump",
                           "idle_branch_unsworn_brother", "gesture_branch_unsworn_brother_talk", "gesture_branch_unsworn_brother_share",
                           # 岳守时伤了腿，坐在泥地里撑着。
                           "idle_branch_caravan_timekeeper_hurt",
                           # 出身支线前半：米三担坐着剥芒刺、阿满摔坐在地、钱串子躺棺坐棺、屠掌柜和谈砚农坐着、
                           # 闻素跪坐压谱、春苗坐上箱子，连同从这些姿势起落的手势。
                           "idle_branch_mule_driver", "gesture_branch_mule_driver", "idle_branch_bacon_boy_fallen",
                           "gesture_branch_bacon_boy_getup", "idle_branch_coffin_debtor", "gesture_branch_coffin_debtor",
                           "idle_branch_pork_creditor", "gesture_branch_pork_creditor_talk", "idle_branch_survey_clerk",
                           "gesture_branch_survey_clerk", "idle_branch_manual_sister", "gesture_branch_manual_sister",
                           "idle_branch_tofu_girl_sit", "gesture_branch_tofu_girl_sit",
                           # 0.1.2 滑铲贴地的循环：臀、大腿外侧、脚跟和撑地的手着地。
                           "move_slide",
                           # 揭榜的逃犯：蹲着啃干粮，双膝跪地撑手等发落，以及从这两个姿势起落的几段。
                           "idle_fugitive_", "gesture_fugitive_",
                           # 埋人立碑的收遗物：蹲到席边单膝着地，膝和小腿也是支撑面。
                           "player_burial_take_relic")
SEAT_BONES = ("pelvis", "r_thigh", "l_thigh")
# 位移由程序给的移动过渡段：着地的脚跟着地面往后走，原地看就是滑，不查脚滑和重心，只查全身不穿地。
TRAVEL_GROUND_IDS = {"move_slide_enter", "move_slide_exit", "move_roll", "move_slide_hop", "slip_left", "slip_right", "slip_back_left", "slip_back_right", "slip_forward"}
# 时长由位移程序定死的极短全身动作（翻上沿 6 刻、身子同时被抬起 1.4 格）：手脚钉在世界里，关节转速由位移决定，
# 按移动循环的上限查，不按一次性动作的 720°/s。只给这一类，别的剪辑不许进来凑数。
# 让身里挪步的五段（第 1–5 刻挪完）、铲过坎（9 刻，身子升半格）同属这一类；低头不挪位置，不在内。
SHORT_TRAVEL_IDS = {"move_ledge_climb", "move_roll", "move_slide_jump", "move_wall_run_up", "move_slide_hop", "slip_left", "slip_right", "slip_back_left", "slip_back_right", "slip_forward"}
# 要从矮洞下过的剪辑：全身（不计膨胀）离地不超过这么高（格）。玩家模型 16 像素 = 0.9375 格。
CEILING_BLOCKS = {"move_slide": 0.95}
BLOCKS_PER_PX = 0.9375 / 16
SUPPORT_MARGIN_PX = 2.0
# 原地循环步态：支撑脚相对 root 匀速后移，使用 walk/run 的循环支撑检查。
GAIT_IDS = {"walk", "run", "sneak_walk", "stance_walk_forward", "stance_walk_back", "stance_walk_left",
            "stance_walk_right", "stance_run",
            # 水上漂：水面当地面，原地循环碎步（docs/animation-specs/qinggong_water_run.md）。
            "qinggong_water_run",
            # 0.1.2 路过的江湖人：挑担走、跛行、回头跑（代替公共走路/跑步，脚着地段匀速后移）。
            "idle_passer_scrap_carry", "idle_passer_wounded_limp", "idle_passer_runaway",
            # 0.1.2 拄拐走路：原地循环，宿主按水平距离推进度。
            "medical_crutch_walk_left", "medical_crutch_walk_right",
            # 0.1.3 镖队商人牵着骡子走。
            "idle_passer_convoy_lead",
            # 战斗架势·低伏扑击：手脚并用的爬行，现成的架势步子对不上，自己一套。
            "stance_unarmed_beast_walk", "stance_unarmed_beast_run",
            # 水宫：抱石匣走、在水底走，涉水；宿主按水平距离推进度。
            "player_casket_walk", "player_casket_wade", "player_wade_walk"}
# 侧滑步的支撑脚沿 X 后移，循环支撑检查改查 X 向速度。
LATERAL_GAIT_IDS = {"stance_walk_left", "stance_walk_right"}
# 失衡窗口（索引字段 unbalanced_windows）：验收规则允许闪避类写明失衡，窗口内不查重心投影。
# 破门的两次前脚迈步、撞门冲刺的两步与收步、破盾后脚的三次迈步、横扫的外撤步与单脚回旋、掩门的两次撤步与收脚、
# 连门的两次垫步、弓步与收脚、万门一斩的前迈、起跳落地与收脚是单脚支撑或腾空期
# （docs/animation-specs/door_breaker_cleave.md、door_breaker_ram.md、door_breaker_hook.md、door_breaker_sweep.md、door_breaker_close.md、
# door_breaker_chain.md、door_breaker_finale.md 第 4 节）。行矢各式的射位换步、转身与跪起同样有单脚支撑期
# （docs/animation-specs/PROGRESS-wayfarer.md C4、C9、C10）。袖手拳背摔转身、回身时右脚离地垫步，各有一段只有左脚着地
# （docs/animation-specs/villager_shoulder_throw.md 第 3 节）。
# 挨打反应（惊慌撤步、拔兵器撤步、空手上步）是挨打后的踉跄，迈步那一段单脚撑、重心往迈出的脚上倒（docs/animation-specs/PROGRESS-npc-react.md）。
UNBALANCED_WINDOW_PREFIXES = (
                              # 长兵器左键送远（long_reach 组）：上步、收步那一段重心出脚。
                              "spear_lunge", "attack_staff", "attack_longaxe",
                              "hand_crossbow_", "repeating_crossbow_", "hunting_bow_", "gesture_client_entrust", "gesture_steward_assign_crate", "gesture_steward_strike_name", "gesture_outlaw_", "gesture_grave_robber_", "idle_grave_robber_cower", "gesture_frost_keeper_",
                              # 藤牌：举牌、挨打、放下时重心出脚。
                              "rattan_shield_",
                              # 坑边来的人、宿敌、宝物有主：上步、收步、起跪，挪脚那一段重心出脚。
                              "gesture_passer_seeker_", "gesture_passer_nemesis_", "player_filch_", "gesture_treasure_",
                              # 滑脚返工后真迈步的四个动作：只有后落的那只脚悬空那一下重心出脚。
                              "idle_lean_counter_enter", "idle_lean_counter_exit", "calm_guard_up",
                              "gesture_fame_bounty_hunter_yield",
    # 往上练第一轮（docs/animation-specs/PROGRESS-treasure.md）：跺水、推浪、点水单脚站着那几下，开箱搬匣放葫芦迈步那几下。
    "river_", "player_hungry_box_", "player_wax_case_", "player_qi_", "player_casket_", "player_sluice_", "player_pack_", "player_cache_", "gesture_backroom_", "gesture_cache_",
                              # 神兵三个人物：四式踏前、撤步半跪、转身一圈，应战换架、认输落膝起身、交剑退半步，挪脚那一段重心出脚。
                              "ember_chop", "ember_sweep", "ember_spin", "ember_upcut", "gesture_fort_chief_",
                              "gesture_fei_tingchao_yield_sword",
                              # 日常公用：拾取、接东西上半步再收脚，挪脚那一段重心出脚。
                              "gesture_common_pick_up", "gesture_common_take",
                              "idle_smith_", "gesture_fugitive_", "gesture_runner_", "sleeve_arrow_", "plum_dart_", "iron_lotus_", "locust_stone_", "draw_dart_pouch", "gesture_react_", "dodge_", "xunxi_", "technique_dash_", "gun_pi_tuishao", "gun_sao_zhuankua", "gun_chuo_chouba", "gun_wuhua_suibu", "gun_cheng_chenggao", "gun_wuhua_celun", "gun_wuhua_xuanding", "gun_liao_fenshui", "gun_xuan_dutou", "gun_tui_dengbu", "gun_bo_lizhu", "gun_chu_chenxi", "gun_pi_fengpai", "gun_chuo_tuibu", "gun_chuo_dianxi", "gun_liao_dianjian", "gun_chuo_daoba", "quanjiao_zhua_banzhua", "quanjiao_zhua_guadi", "quanjiao_dian_chuxiu", "quanjiao_zhua_fumian", "quanjiao_zhua_yangshou", "quanjiao_zhua_hekou", "quanjiao_zhua_raowan", "quanjiao_baiquan_luannao", "quanjiao_zhua_chenjian", "quanjiao_zhua_ningwan", "quanjiao_zhua_jiuling", "quanjiao_dian_ningzhi", "quanjiao_dian_tanzhi", "quanjiao_tuizhang_fubing", "quanjiao_dian_xunbi", "quanjiao_dian_ningqi", "quanjiao_dian_shanbei", "quanjiao_dian_kouding", "quanjiao_dian_dianjian", "quanjiao_dian_chuoxi", "quanjiao_dian_shuanglian", "quanjiao_dian_jiebei", "quanjiao_dian_yuesuo", "quanjiao_tuizhang_tiexiong", "quanjiao_tuizhang_shuangan", "quanjiao_pizhang_pailei", "quanjiao_tuizhang_fanan", "quanjiao_tuizhang_hezhang", "quanjiao_baiquan_sanzhuang", "dao_houliao_dicao", "dao_pumo_fanmo", "dao_puliao_tiaohou", "quanjiao_dian_zuanye", "quanjiao_zhiquan_daofu", "quanjiao_zhiquan_chonghe", "quanjiao_baiquan_hengbai", "dao_pumo_beipai", "dao_xiepi_yaza", "dao_tiedi_huansao", "dao_cebai_jiehou", "dao_puliao_kangzhuang", "dao_dinghuan", "changbing_chuo_dianxi", "changbing_tiao_shudun", "changbing_chuo_suohou", "changbing_huishen_chema", "changbing_sao_tiedi", "changbing_lun", "changbing_chuo_huagan", "changbing_chuo_tabu", "changbing_chuo_huidian", "door_breaker_cleave", "door_breaker_ram", "door_breaker_hook",
                              "door_breaker_sweep", "door_breaker_close", "door_breaker_chain", "door_breaker_finale",
                              "peddler_", "wayfarer_", "quanjiao_", "evoker_earth_legs", "evoker_water_return", "wj_", "chui_", "dao_",
                              "villager_shoulder_throw", "yunxi_wind_thrust", "changbing_", "yunxi_twin_pearls", "yunxi_shadow_return", "taiji_",
                              # 0.1.2 路过的江湖人：落担、坐地、退步这类挪脚的手势，挪脚那一段重心出脚。
                              "gesture_passer_",
                              # 出身支线：上步、让步、蹲下起身，挪脚那一段重心出脚。
                              "gesture_branch_", "idle_branch_",
                              # 0.1.2 真炁功法：苇间五剑的上步、跟步和转身一圈，重脊四刀的伏步、跟步和周斩一圈，转身时右脚离地绕左脚走。
                              "weijian_zhenqi_", "saber_zhenqi_",
                              # 渡舷五枪：上步、拔身上步、回刺退步和转身一圈。
                              "ferry_zhenqi_",
                              # 守院四棍：起手扎开宽步、封拍上步、收势收脚。
                              "gate_zhenqi_",
                              # 透腑四掌：让步、落膝、三桩；崩岳四锤：上步、旋锤转身一圈。
                              "through_zhenqi_", "hammer_zhenqi_",
                              # 截脉指、藏鸩爪：上步和转身；千里腿：每一腿单脚撑。弓的那条归 wayfarer_。
                              "seal_zhenqi_", "venom_zhenqi_", "legwork_zhenqi_",
                              # 神兵待机：换步、收脚。四只鞘的拔收：撤步、收脚。
                              "weaponidle_", "iron_hoop_sheath_", "baleful_star_sheath_", "tide_bone_sheath_",
                              "flowing_ember_yi_sheath_", "frost_letter_sheath_", "waking_thunder_sheath_", "spring_mirror_sheath_",
                              "cold_halberd_sheath_", "heat_halberd_sheath_",
                              # 0.1.2 炼丹工序：掀盖后右脚撤半步、出丹渣退一步、武火开马步和收脚，挪脚那一段重心出脚。
                              "alchemy_",
                              # 练身卷蛙跳：起势开脚、蹬地腾空落地那一段重心不在两脚上；收势收脚。
                              # 0.1.2 治疗物自用（伤在右腿的 _off）：先右脚上前、左脚撤后，换成伤腿在前，干完再换回来，换脚时单脚撑。
                              "medical_salve_leg_off", "medical_plaster_leg_off", "medical_pull_arrow_leg_off",
                              "medical_tourniquet_leg_off", "medical_unwrap_leg_off", "medical_unsplint_leg_off",
                              "medical_peel_plaster_leg_off", "medical_untie_tourniquet_leg_off",
                              # 0.1.2 剧情人物的活计：进、出时两脚依次挪位，失主循环里来回迈步，都是单脚撑的那一下。
                              "idle_cartowner_pace", "idle_bandit_coin_", "idle_bandit_whet_", "idle_frantic_clutch_", "idle_avenger_hilt_",
                              "idle_disciple_sweep_", "idle_innkeeper_wipe_", "idle_guest_sip_",
                              # 0.1.2 江湖榜席主、渡口账房的活计：进、出时两脚依次挪位，压腿换边时挪脚，都是单脚撑的那一下。
                              "idle_he_leg_press", "idle_ye_pole_punt_", "idle_ye_coil_rope_", "idle_guan_palm_post_",
                              "idle_fei_wipe_sword_", "idle_fei_solo_sword_", "idle_clerk_abacus_", "idle_clerk_ledger_",
                              # 自己治伤：坐下、跪下、起身时两脚依次挪位，都是单脚撑、重心往后落的那一下。
                              "medical_wrap_leg_seated", "medical_splint_leg_seated", "medical_splint_arm_seated", "medical_wrap_arm_crouched",
                              "medical_wrap_torso_kneeling", "medical_look_out",
                              # 埋人立碑：起手开脚、收手并脚、蹲下起身、立牌上步，亲友上前和退回，都是单脚撑的那一下。
                              "player_burial_", "gesture_burial_",
                              "frog_jump", "step_up", "high_knee_breath",
                              # 战斗架势变体的进入、退出：两脚一先一后挪位，单脚撑的那一下重心在迈出的脚那边。
                              "stance_unarmed_", "stance_sword_", "stance_saber_", "stance_heavy_", "stance_dual_", "stance_dagger_", "stance_shield_",
                              "stance_spear_", "stance_staff_", "stance_bow_", "stance_crossbow_", "stance_fan_",
                              "stance_whip_", "stance_dart_", "stance_prop_")
# 爆发窗口（索引字段 burst_windows）开放给闪避、轻步与撞门的后脚蹬伸、弓梢的前脚蹬地后撤
# （每段至多一段、≤ 0.08 s）。
BURST_WINDOW_PREFIXES = ("dodge_", "technique_dash_", "door_breaker_ram", "wayfarer_bow_strike")
# 视线叠加层（索引 layer: look）：时间轴表示视线角度而不是时间，只对这两个 ID 使用姿势层判据。
LOOK_LAYER_IDS = {"head_follow": ("y", 50.0), "head_follow_pitch": ("x", -90.0)}
MIN_LOOK_LAYER_BONES = 5
# 睡眠是静止姿势上的轻微全身呼吸：只对 sleep 把“有效运动”阈值降到 1°，仍要求至少 10 根骨、
# 双臂双腿与躯干头都参与；多轴门禁（要求 3° 双轴）对呼吸不适用。其他动作不受影响。
SLEEP_POSE_IDS = {"sleep"}
SLEEP_EFFECTIVE_ROTATION_DEG = 1.0
LOOK_LAYER_SUM_TOLERANCE_DEG = 1.0
LOOK_LAYER_SYMMETRY_TOLERANCE_DEG = 0.05
# 破门斩各式的打击时段（每段 ≤ 0.35 s，见 docs/animation-specs/door_breaker_knock.md）与攻击、挖掘共用放宽上限。
# 千里腿除扫堂、蹲马步外各式的出腿段同理；连环三下各一段（impact_window 可写多段，PROGRESS-peddler.md 待决定第 6 条）。
# 袖手拳只有崩拳的出拳超过一次性动作上限（docs/animation-specs/villager_crushing_fist.md 第 3 节）。
# 流金剑的抖三点相隔 0.1 s、弹的回弹与反手横斩都超过一次性动作上限（docs/animation-specs/piglin_sword_quiver.md、
# piglin_sword_spring_back.md 第 5 节）；绕不声明。
# 尸修尸毒的斜抓超过一次性动作上限（docs/animation-specs/undead_corpse_venom.md 第 5 节）。
IMPACT_WINDOW_IDS = {"river_stomp_ring", "river_push_wave",
                     "undead_corpse_venom",
                     # 山寨大头目流火四式、寒玉洞练功的人三掌：出手段各一窗（≤ 0.35 s）。
                     "ember_chop", "ember_chop_off",
                     "ember_sweep", "ember_sweep_off",
                     "ember_spin", "ember_spin_off",
                     "ember_upcut", "ember_upcut_off",
                     "ice_sit_push", "ice_sit_press", "ice_sit_backhand",
                     # 暗器出手：袖箭压腕弹起、甩镖弹指都在一两刻里走完（≤ 0.25 s）。
                     "sleeve_arrow_fire", "sleeve_arrow_snap", "plum_dart_throw", "plum_dart_toss", "plum_dart_fan",
                     "iron_lotus_flick", "locust_stone_hurl", "sleeve_arrow_fire_off", "sleeve_arrow_snap_off",
                     "sleeve_arrow_fire_armed", "sleeve_arrow_fire_armed_off",
                     # 0.1.2 真炁功法：一条剪辑连着五剑（四刀），每一剑的出剑段各一窗（≤ 0.35 s）。
                     "weijian_zhenqi_chain", "weijian_zhenqi_chain_off", "saber_zhenqi_chain", "saber_zhenqi_chain_off",
                     "ferry_zhenqi_chain", "ferry_zhenqi_chain_off",
                     "gate_zhenqi_chain", "gate_zhenqi_chain_off", "through_zhenqi_chain",
                     "hammer_zhenqi_chain", "hammer_zhenqi_chain_off",
                     "seal_zhenqi_chain", "venom_zhenqi_chain", "legwork_zhenqi_chain",
                     # 练身卷蛙跳：蹬地起跳（两臂前上甩）、落地压下各一窗。
                     "frog_jump",
                     "gun_pi_tuishao", "gun_pi_tuishao_off",
                     "gun_sao_zhuankua", "gun_sao_zhuankua_off",
                     "gun_chuo_chouba", "gun_chuo_chouba_off",
                     "gun_wuhua_suibu", "gun_wuhua_suibu_off",
                     "gun_cheng_chenggao", "gun_cheng_chenggao_off",
                     "gun_wuhua_celun", "gun_wuhua_celun_off",
                     "gun_wuhua_xuanding", "gun_wuhua_xuanding_off",
                     "gun_liao_fenshui", "gun_liao_fenshui_off",
                     "gun_xuan_dutou", "gun_xuan_dutou_off",
                     "gun_tui_dengbu", "gun_tui_dengbu_off",
                     "gun_bo_lizhu", "gun_bo_lizhu_off",
                     "gun_chu_chenxi", "gun_chu_chenxi_off",
                     "gun_pi_fengpai", "gun_pi_fengpai_off",
                     "gun_chuo_tuibu", "gun_chuo_tuibu_off",
                     "gun_chuo_dianxi", "gun_chuo_dianxi_off",
                     "gun_liao_dianjian", "gun_liao_dianjian_off",
                     "gun_chuo_daoba", "gun_chuo_daoba_off",
                     "quanjiao_zhua_banzhua", "quanjiao_zhua_banzhua_off",
                     "quanjiao_zhua_guadi", "quanjiao_zhua_guadi_off",
                     "quanjiao_dian_chuxiu", "quanjiao_dian_chuxiu_off",
                     "quanjiao_zhua_fumian", "quanjiao_zhua_fumian_off",
                     "quanjiao_zhua_yangshou", "quanjiao_zhua_yangshou_off",
                     "quanjiao_zhua_hekou", "quanjiao_zhua_hekou_off",
                     "quanjiao_zhua_raowan", "quanjiao_zhua_raowan_off",
                     "quanjiao_baiquan_luannao", "quanjiao_baiquan_luannao_off",
                     "quanjiao_zhua_chenjian", "quanjiao_zhua_chenjian_off",
                     "quanjiao_zhua_ningwan", "quanjiao_zhua_ningwan_off",
                     "quanjiao_zhua_jiuling", "quanjiao_zhua_jiuling_off",
                     "quanjiao_dian_ningzhi", "quanjiao_dian_ningzhi_off",
                     "quanjiao_dian_tanzhi", "quanjiao_dian_tanzhi_off",
                     "quanjiao_tuizhang_fubing", "quanjiao_tuizhang_fubing_off",
                     "quanjiao_dian_xunbi", "quanjiao_dian_xunbi_off",
                     "quanjiao_dian_ningqi", "quanjiao_dian_ningqi_off",
                     "quanjiao_dian_shanbei", "quanjiao_dian_shanbei_off",
                     "quanjiao_dian_kouding", "quanjiao_dian_kouding_off",
                     "quanjiao_dian_dianjian", "quanjiao_dian_dianjian_off",
                     "quanjiao_dian_chuoxi", "quanjiao_dian_chuoxi_off",
                     "quanjiao_dian_shuanglian", "quanjiao_dian_shuanglian_off",
                     "quanjiao_dian_jiebei", "quanjiao_dian_jiebei_off",
                     "quanjiao_dian_yuesuo", "quanjiao_dian_yuesuo_off",
                     "quanjiao_tuizhang_tiexiong", "quanjiao_tuizhang_tiexiong_off",
                     "quanjiao_tuizhang_shuangan", "quanjiao_tuizhang_shuangan_off",
                     "quanjiao_pizhang_pailei", "quanjiao_pizhang_pailei_off",
                     "quanjiao_tuizhang_fanan", "quanjiao_tuizhang_fanan_off",
                     "quanjiao_tuizhang_hezhang", "quanjiao_tuizhang_hezhang_off",
                     "quanjiao_baiquan_sanzhuang", "quanjiao_baiquan_sanzhuang_off",
                     "dao_houliao_dicao", "dao_houliao_dicao_off",
                     "dao_pumo_fanmo", "dao_pumo_fanmo_off",
                     "dao_puliao_tiaohou", "dao_puliao_tiaohou_off",
                     "quanjiao_dian_zuanye", "quanjiao_dian_zuanye_off",
                     "quanjiao_zhiquan_daofu", "quanjiao_zhiquan_daofu_off",
                     "quanjiao_zhiquan_chonghe", "quanjiao_zhiquan_chonghe_off",
                     "quanjiao_baiquan_hengbai", "quanjiao_baiquan_hengbai_off",
                     "dao_pumo_beipai", "dao_pumo_beipai_off",
                     "dao_xiepi_yaza", "dao_xiepi_yaza_off",
                     "dao_tiedi_huansao", "dao_tiedi_huansao_off",
                     "dao_cebai_jiehou", "dao_cebai_jiehou_off",
                     "dao_puliao_kangzhuang", "dao_puliao_kangzhuang_off",
                     "dao_dinghuan", "dao_dinghuan_off",
                     "changbing_chuo_dianxi", "changbing_chuo_dianxi_off",
                     "changbing_tiao_shudun", "changbing_tiao_shudun_off",
                     "changbing_chuo_suohou", "changbing_chuo_suohou_off",
                     "changbing_huishen_chema", "changbing_huishen_chema_off",
                     "changbing_sao_tiedi", "changbing_sao_tiedi_off",
                     "changbing_lun", "changbing_lun_off",
                     # 长兵器左键送远（long_reach 组）：打击时段
                     "spear_lunge", "spear_lunge_off",
                     "spear_lunge_near", "spear_lunge_near_off",
                     "attack_staff", "attack_staff_off",
                     "attack_staff_near", "attack_staff_near_off",
                     "attack_longaxe", "attack_longaxe_off",
                     "attack_longaxe_near", "attack_longaxe_near_off",
                     # 长兵器左键送远（long_reach 组）：完
                     "changbing_chuo_huagan", "changbing_chuo_huagan_off",
                     "changbing_chuo_tabu", "changbing_chuo_tabu_off",
                     "changbing_chuo_huidian", "changbing_chuo_huidian_off",
                     "attack_main", "attack_off", "mine_main", "mine_off",
                     "door_breaker_knock", "door_breaker_knock_off", "door_breaker_cleave", "door_breaker_cleave_off",
                     "door_breaker_ram", "door_breaker_ram_off", "door_breaker_hook", "door_breaker_hook_off",
                     "door_breaker_close", "door_breaker_close_off", "door_breaker_chain", "door_breaker_chain_off",
                     "door_breaker_finale", "door_breaker_finale_off",
                     "changbing_chuo", "changbing_chuo_off",
                     "changbing_sao", "changbing_sao_off",
                     "changbing_tiao", "changbing_tiao_off",
                     "changbing_huishen", "changbing_huishen_off",
                     "peddler_snap_kick", "peddler_push_kick", "peddler_roundhouse", "peddler_triple_kick",
                     "peddler_mule_kick", "peddler_flying_kick", "peddler_axe_kick", "peddler_whirlwind",
                     "wayfarer_bow_strike", "wayfarer_bow_strike_off",
                     "villager_crushing_fist",
                     "quanjiao_zhiquan", "quanjiao_zhiquan_off",
                     "quanjiao_baiquan", "quanjiao_baiquan_off",
                     "quanjiao_shanggou", "quanjiao_shanggou_off",
                     "quanjiao_tuizhang", "quanjiao_tuizhang_off",
                     "quanjiao_pizhang", "quanjiao_pizhang_off",
                     "quanjiao_zhouji", "quanjiao_zhouji_off",
                     "quanjiao_zhua", "quanjiao_zhua_off",
                     "quanjiao_dian", "quanjiao_dian_off",
                     "quanjiao_xizhuang", "quanjiao_xizhuang_off",
                     "quanjiao_qiandeng", "quanjiao_qiandeng_off",
                     "quanjiao_cechuai", "quanjiao_cechuai_off",
                     "quanjiao_saotui", "quanjiao_saotui_off",
                     "piglin_sword_quiver", "piglin_sword_quiver_off",
                     "piglin_sword_spring_back", "piglin_sword_spring_back_off",
                     "wj_chuanwei", "wj_chuanwei_off",
                     "wj_yuebo", "wj_yuebo_off",
                     "wj_dianshui", "wj_dianshui_off",
                     "wj_tanwei", "wj_tanwei_off",
                     "wj_cigen", "wj_cigen_off",
                     "wj_pengjian", "wj_pengjian_off",
                     "wj_fenwei", "wj_fenwei_off",
                     "wj_juanye", "wj_juanye_off",
                     "wj_tieshui", "wj_tieshui_off",
                     "wj_huifeng", "wj_huifeng_off",
                     "wj_baiwei", "wj_baiwei_off",
                     "wj_chuansuo", "wj_chuansuo_off",
                     "wj_hengzhou", "wj_hengzhou_off",
                     "wj_jiaolang", "wj_jiaolang_off",
                     "wj_chougao", "wj_chougao_off",
                     "wj_huishen", "wj_huishen_off",
                     "wj_raozhuang", "wj_raozhuang_off",
                     "chui_duanchui", "chui_duanchui_off",
                     "chui_gouyan", "chui_gouyan_off",
                     "chui_bengdi", "chui_bengdi_off",
                     "chui_hengzhuang", "chui_hengzhuang_off",
                     "chui_puzhuang", "chui_puzhuang_off",
                     "chui_xuanzhen", "chui_xuanzhen_off",
                     "dao_xiepi", "dao_xiepi_off",
                     "dao_houliao", "dao_houliao_off",
                     "dao_yexia", "dao_yexia_off",
                     "dao_dingpi", "dao_dingpi_off",
                     "dao_tiedi", "dao_tiedi_off",
                     "dao_chantou", "dao_chantou_off",
                     "dao_pumo", "dao_pumo_off",
                     "dao_cebai", "dao_cebai_off",
                     "dao_tuodao", "dao_tuodao_off",
                     "dao_puliao", "dao_puliao_off",
                     "dao_fenliao", "dao_fenliao_off",
                     "dao_xuansao", "dao_xuansao_off",
                     "dao_titiao", "dao_titiao_off",
                     "dao_fanpi", "dao_fanpi_off",
                     "dao_beiliao", "dao_beiliao_off",
                     "xunxi_held_thrust", "xunxi_held_thrust_off",
                     "xunxi_back_lift", "xunxi_back_lift_off",
                     "yunxi_moon_lift", "yunxi_moon_lift_off", "yunxi_cloud_cleaver", "yunxi_cloud_cleaver_off",
                     "yunxi_shadow_return", "yunxi_shadow_return_off",
                     "yunxi_twin_pearls", "yunxi_twin_pearls_off",
                     "taiji_yanzi_chaoshui", "taiji_yanzi_chaoshui_off",
                     "taiji_huangfeng_rudong", "taiji_huangfeng_rudong_off",
                     "taiji_lingmao_bushu", "taiji_lingmao_bushu_off",
                     "taiji_qingting_dianshui", "taiji_qingting_dianshui_off",
                     "taiji_yanzi_ruchao", "taiji_yanzi_ruchao_off",
                     "taiji_fenghuang_zhanchi", "taiji_fenghuang_zhanchi_off",
                     "taiji_zuoyou_xuanfeng", "taiji_zuoyou_xuanfeng_off",
                     "taiji_wulong_baiwei", "taiji_wulong_baiwei_off",
                     "taiji_fengjuan_heye", "taiji_fengjuan_heye_off",
                     "taiji_qinglong_tanzhao", "taiji_qinglong_tanzhao_off",
                     "taiji_sheyan", "taiji_sheyan_off",
                     "taiji_baiyuan_xianguo", "taiji_baiyuan_xianguo_off",
                     "taiji_yunv_chuansuo", "taiji_yunv_chuansuo_off",
                     "taiji_baihu_jiaowei", "taiji_baihu_jiaowei_off",
                     "taiji_yutiao_longmen", "taiji_yutiao_longmen_off",
                     "taiji_wulong_jiaozhu", "taiji_wulong_jiaozhu_off",
                     "taiji_fengsao_meihua", "taiji_fengsao_meihua_off",
                     "taiji_qishi", "taiji_qishi_off",
                     "taiji_shangbu_hejian", "taiji_shangbu_hejian_off",
                     "taiji_xianren_zhilu", "taiji_xianren_zhilu_off",
                     "taiji_da_kuixing", "taiji_da_kuixing_off",
                     "taiji_yanzi_chaoshui_you", "taiji_yanzi_chaoshui_you_off",
                     "taiji_xiao_kuixing", "taiji_xiao_kuixing_off",
                     "taiji_songfeng_rulin", "taiji_songfeng_rulin_off",
                     "taiji_sheyan_chou", "taiji_sheyan_chou_off",
                     "taiji_baihe_zhanchi", "taiji_baihe_zhanchi_off",
                     "taiji_zuoyou_kualan", "taiji_zuoyou_kualan_off",
                     "taiji_xianren_tuojia", "taiji_xianren_tuojia_off",
                     "taiji_shoupeng_yahu", "taiji_shoupeng_yahu_off",
                     "taiji_baojian_guiyuan", "taiji_baojian_guiyuan_off",
                     "yunxi_wind_thrust", "yunxi_wind_thrust_off"}
# 索引 item_states 的通道：pull、pulling、charged、arrow 给弓弩谓词，open 给 item_state 数值属性（药刀刀刃）。
# pull、open 线性取 [0, 1]，其余为 0 / 1 阶跃开关。
ITEM_STATE_CHANNELS = {"pull", "pulling", "charged", "arrow", "open"}
LINEAR_ITEM_STATE_CHANNELS = {"pull", "open"}
AIM_WINDOW_MODES = {"pitch", "yaw"}
# 单臂覆盖层（遮罩只含一条手臂，叠在双手式上，见 docs/animation-specs/door_breaker_guard.md 第 10 节）：
# 值为覆盖臂一侧。躯干、腿、预备跟随、主链峰值、着地重心归下层的式；有效运动按覆盖臂三骨计，错峰链改为覆盖臂。
ARM_OVERLAY_IDS = {"door_breaker_guard": "l", "door_breaker_guard_off": "r",
                   "spear_charge": "r", "spear_charge_off": "l",
                   "spear_stab": "r", "spear_stab_off": "l",
                   "witch_brew_feed_off": "l", "idle_fame_admirer_carry": "r",
                   "witch_brew_pour_off": "l", "witch_brew_stoke_off": "l",
                   "witch_brew_rake_off": "l",
                   "medical_sling_hold_left": "l", "medical_sling_hold_right": "r"}
MIN_ARM_OVERLAY_BONES = 3
# 手指覆盖层（遮罩只含一只手的拇指与两组手指，见 docs/animation-specs/evoker_grip.md 第 6 节）：值为覆盖手一侧。
# 整段保持握拳，不要求运动：三片手指旋转绝对值都不低于有效运动阈值即算参与；躯干、腿、预备跟随、错峰不适用。
FINGER_OVERLAY_IDS = {"evoker_grip": "r", "evoker_grip_off": "l"}
MIN_FINGER_OVERLAY_BONES = 3
# 两手相触（索引 hand_contact_windows，见 docs/animation-specs/PROGRESS-evoker.md E9）：窗口内每帧至少一对
# 「手 ↔ 目标」的分离轴间隙不超过该值，且所有对的穿入不超过手臂穿模容差；窗口外不查。只加要求、不放宽，不设白名单。
MAX_HAND_CONTACT_GAP_PX = 0.5
ARM_INTERSECTION_TOLERANCE_PX = 0.25
MIN_PREPARATION_FOLLOW_RATIO = 0.60
SEGMENT_MASS = {"torso": 50.0, "head": 8.0, "leg": 16.0, "arm": 5.0}


def wrap_degrees(value: float) -> float:
    """角度差折回 (−180°, 180°]。"""
    return value - 360.0 * math.ceil((value - 180.0) / 360.0)


def unwrap_degrees(values: list[float]) -> list[float]:
    """逐帧累加折回后的角度差，把 pre / post 换回 0° 造成的整圈跳变展开成连续曲线。"""
    result = [values[0]]
    for index in range(1, len(values)):
        result.append(result[-1] + wrap_degrees(values[index] - values[index - 1]))
    return result


def vec_range(values: list[tuple[float, float, float]]) -> tuple[float, float, float]:
    return tuple(max(v[i] for v in values) - min(v[i] for v in values) for i in range(3))


def max_abs(values: list[tuple[float, float, float]]) -> float:
    return max((abs(value) for vector in values for value in vector), default=0.0)


def bone_local_values(sampler: AnimationSampler, bone: str, channel: str, times: list[float]) -> list[tuple[float, float, float]]:
    return [sampler.value(bone, channel, time) for time in times]


def pivot_ranges(sampler: AnimationSampler, times: list[float]) -> dict[str, float]:
    positions: dict[str, list[tuple[float, float, float]]] = {bone: [] for bone in sampler.model.bones}
    for time in times:
        world, _ = sampler.forward_kinematics(time)
        for bone in positions:
            positions[bone].append(world[bone].point(sampler.model.origins[bone]))
    return {bone: max(vec_range(values)) for bone, values in positions.items()}


def effective_bones(sampler: AnimationSampler, times: list[float],
                    rotation_threshold: float = EFFECTIVE_ROTATION_DEG) -> tuple[set[str], dict[str, dict[str, float]]]:
    pivot = pivot_ranges(sampler, times)
    ranges: dict[str, dict[str, float]] = {}
    active: set[str] = set()
    for bone in sampler.model.bones:
        rotations = bone_local_values(sampler, bone, "rotation", times)
        positions = bone_local_values(sampler, bone, "position", times)
        r = max(vec_range(rotations))
        p = max(vec_range(positions))
        ranges[bone] = {"rotation_range_deg": r, "position_range_px": p, "world_pivot_range_px": pivot[bone]}
        if max(r, p, pivot[bone]) >= rotation_threshold:
            active.add(bone)
        elif max(p, pivot[bone]) >= EFFECTIVE_POSITION_PX:
            active.add(bone)
    return active, ranges


def angle_gates(sampler: AnimationSampler, times: list[float]) -> dict[str, Any]:
    limits = {
        "forearm": MAX_ELBOW_KNEE_DEG,
        "shin": MAX_ELBOW_KNEE_DEG,
        "hand": MAX_WRIST_DEG,
        "foot": MAX_ANKLE_DEG,
        "head": MAX_NECK_DEG,
        "waist": MAX_WAIST_DEG,
        "chest": MAX_CHEST_DEG,
    }
    measured: dict[str, float] = {}
    failures = []
    for bone in sampler.model.bones:
        family = next((key for key in limits if bone.endswith(key) or bone == key), None)
        if family is None:
            continue
        value = max_abs(bone_local_values(sampler, bone, "rotation", times))
        measured[bone] = value
        if value > limits[family] + 0.001:
            failures.append(f"{bone} {value:.3f}° > {limits[family]:.3f}°")
    return {"pass": not failures, "applicable": True, "reason": "所有有旋转通道的动作都受关节角度上限约束",
            "max_abs_deg": measured, "failures": failures}


def dominant_series(sampler: AnimationSampler, bone: str, times: list[float]) -> tuple[list[float], int, float]:
    values = bone_local_values(sampler, bone, "rotation", times)
    ranges = vec_range(values)
    axis = max(range(3), key=lambda index: ranges[index])
    series = [value[axis] for value in values]
    peak = max(range(len(series)), key=lambda index: abs(series[index]))
    return series, axis, series[peak]


def _timeline_time(sampler: AnimationSampler, name: str) -> float | None:
    """读取资源声明的动作标记；没有标记时由动作的门禁窗口推断。"""
    timeline = sampler.animation.get("timeline", {})
    values = []
    for raw_time, raw_names in timeline.items():
        names = raw_names if isinstance(raw_names, list) else [raw_names]
        if name in names:
            values.append(float(raw_time))
    return min(values) if values else None


def _directional_peak(values: list[float], times: list[float]) -> tuple[int, float, int]:
    """用主动作方向的有符号角速度取峰值，而不是取绝对角度最大值。"""
    if len(values) < 2:
        return 0, 0.0, 1
    derivatives = [(values[index] - values[index - 1]) /
                   (times[index] - times[index - 1])
                   for index in range(1, len(values))]
    peak = max(range(len(derivatives)), key=lambda index: abs(derivatives[index]))
    direction = 1 if derivatives[peak] >= 0 else -1
    return peak + 1, derivatives[peak], direction


def preparation_follow_gates(sampler: AnimationSampler, times: list[float]) -> dict[str, Any]:
    """检查主动作速度峰值前的反向蓄力和峰值后的跟随回落。

    旧判定用整段绝对角度最大值后再要求更大的过冲，条件本身不可能成立。
    这里以每根骨骼的有符号角速度峰值为主动作时刻：峰值前相对首帧反向
    至少 3 度，峰值后沿主方向继续至少 3 度，随后回到首帧附近。
    """
    if sampler.loop:
        return {"pass": True, "applicable": False, "reason": "循环动作没有唯一的进入/退出边界，改由循环接缝门禁覆盖"}
    animation_id = sampler.key.rsplit(".", 1)[-1]
    hit_reaction = sampler.animation.get("reaction") == "hit"
    if animation_id == "jump":
        chain = ["r_thigh", "r_shin", "l_thigh", "l_shin"]
    else:
        side = "l" if animation_id.endswith("_off") else "r"
        chain = ["waist", "chest", f"{side}_upper_arm", f"{side}_forearm", f"{side}_hand"]
    checks: dict[str, Any] = {}
    active = []
    for bone in chain:
        selected = _motion_series(sampler, bone, times)
        if selected is None:
            continue
        series, channel, _ = selected
        axis = "xyz".index(channel[-1])
        if max(series) - min(series) < EFFECTIVE_ROTATION_DEG:
            continue
        active.append(bone)
        peak, angular_speed, direction = _directional_peak(series, times)
        start = series[0]
        at_peak = series[peak]
        before = series[:peak]
        after = series[peak:]
        opposite_distance = max((-direction * (value - start) for value in before), default=0.0)
        follow_distance = max((direction * (value - at_peak) for value in after), default=0.0)
        # 一次性动作的落点可能回到零姿态而不是首帧预备姿态（jump 尤其如此）。
        recovery_tolerance = max(3.0, (max(series) - min(series)) * 0.25)
        if sampler.hold:
            # 保持动作没有回到零姿态的退出段；检查峰值后的曲线已经收敛到
            # 末帧保持姿态，而不是要求一个永远不存在的过冲或复位。
            tail_count = max(3, math.ceil(len(series) * 0.10))
            tail = series[-tail_count:]
            recovered = bool(tail) and max(abs(value - series[-1]) for value in tail) <= recovery_tolerance
            follow_distance = max((abs(value - series[-1]) for value in tail), default=0.0)
            overshoot = recovered
        else:
            # 回到首帧或零姿态附近（验收规则第 3 节）；架势类动作的起点不是零姿态。
            recovered = bool(after) and min(min(abs(value), abs(value - start)) for value in after) <= recovery_tolerance
            overshoot = follow_distance >= EFFECTIVE_ROTATION_DEG
        # 受击类（索引 reaction: hit）是被动动作，没有反向蓄力；跟随与回落照查。
        opposite = opposite_distance >= EFFECTIVE_ROTATION_DEG or hit_reaction
        hold_pass = sampler.hold and recovered
        checks[bone] = {
            "axis": axis,
            "peak_time_s": times[peak],
            "angular_speed_deg_s": angular_speed,
            "direction": direction,
            "opposite_distance_deg": opposite_distance,
            "follow_distance_deg": follow_distance,
            "preparation": opposite,
            "preparation_exempt_hit_reaction": hit_reaction,
            "overshoot": overshoot,
            "recovered": recovered,
            "pass": hold_pass or (opposite and overshoot and recovered),
        }
    passed = sum(checks[bone]["pass"] for bone in active)
    return {
        "pass": bool(active) and passed / len(active) >= MIN_PREPARATION_FOLLOW_RATIO,
        "applicable": True,
        "reason": "保持动作检查峰值后收敛到末帧；一次性动作检查反向蓄力、同向跟随和恢复"
                   if sampler.hold else "以有符号角速度峰值为主动作时刻，检查反向蓄力、同向跟随和恢复",
        "active_chain": active,
        "checks": checks,
        "passed_count": passed,
        "active_count": len(active),
        "minimum_ratio": MIN_PREPARATION_FOLLOW_RATIO,
    }


def velocity_gates(sampler: AnimationSampler, times: list[float],
                   impact_window: list[tuple[float, float]] | None = None) -> dict[str, Any]:
    # impact_window 是若干段 [开始, 结束]（多击的式每击一段）；差分按末帧时刻落在任一段内即算窗口内。
    dt = 1 / 60
    max_speed = 0.0
    max_jerk = 0.0
    max_speed_inside = 0.0
    max_speed_outside = 0.0
    max_jerk_inside = 0.0
    max_jerk_outside = 0.0
    speed_at: tuple[str, float] | None = None
    jerk_at: tuple[str, float] | None = None
    bursts = [tuple(map(float, window)) for window in sampler.animation.get("burst_windows", [])]
    in_burst = lambda at: any(start <= at <= end for start, end in bursts)
    max_speed_burst = 0.0
    max_jerk_burst = 0.0
    values = {bone: [sampler.value(bone, "rotation", time) for time in times] for bone in sampler.model.bones}
    for bone, frames in values.items():
        # 角度差折回后再求速度：root 转满一圈后用 pre / post 由 ±360° 换回 0°，那一帧不是转动。
        speeds = [max(abs(wrap_degrees(frames[i][axis] - frames[i - 1][axis])) for axis in range(3)) / dt
                  for i in range(1, len(frames))]
        for index, speed in enumerate(speeds):
            at = times[index + 1]
            inside = impact_window is not None and any(start <= at <= end for start, end in impact_window)
            if speed > max_speed:
                max_speed, speed_at = speed, (bone, times[index + 1])
            if inside:
                max_speed_inside = max(max_speed_inside, speed)
            elif in_burst(at):
                max_speed_burst = max(max_speed_burst, speed)
            else:
                max_speed_outside = max(max_speed_outside, speed)
        accelerations = [(speeds[i] - speeds[i - 1]) / dt for i in range(1, len(speeds))]
        jerks = [(accelerations[i] - accelerations[i - 1]) / dt for i in range(1, len(accelerations))]
        for index, jerk in enumerate(jerks):
            at = times[index + 3]
            inside = impact_window is not None and any(start <= at <= end for start, end in impact_window)
            if abs(jerk) > max_jerk:
                max_jerk, jerk_at = abs(jerk), (bone, times[index + 3])
            if inside:
                max_jerk_inside = max(max_jerk_inside, abs(jerk))
            elif in_burst(at):
                max_jerk_burst = max(max_jerk_burst, abs(jerk))
            else:
                max_jerk_outside = max(max_jerk_outside, abs(jerk))
    fast = sampler.loop or sampler.key.rsplit(".", 1)[-1] in SHORT_TRAVEL_IDS
    speed_limit = MAX_CYCLIC_SPEED_DEG_S if fast else MAX_ANGULAR_SPEED_DEG_S
    jerk_limit = MAX_CYCLIC_JERK_DEG_S3 if fast else MAX_JERK_DEG_S3
    if impact_window is not None and sampler.loop:
        raise ValueError("循环动画不能声明 impact_window")
    if bursts and sampler.loop:
        raise ValueError("循环动画不能声明 burst_windows")
    if impact_window is not None or bursts:
        # 打击时段、爆发窗口与其余帧各按各的上限查；没声明的那类最大值为 0，自然通过。
        # 帧同时落在两种窗口里时按打击时段归类（上面的分支先判 inside）。
        speed_pass = (max_speed_inside <= MAX_IMPACT_SPEED_DEG_S + 0.001
                      and max_speed_burst <= MAX_BURST_SPEED_DEG_S + 0.001
                      and max_speed_outside <= MAX_ANGULAR_SPEED_DEG_S + 0.001)
        jerk_pass = (max_jerk_inside <= MAX_IMPACT_JERK_DEG_S3 + 1
                     and max_jerk_burst <= MAX_BURST_JERK_DEG_S3 + 1
                     and max_jerk_outside <= MAX_JERK_DEG_S3 + 1)
    else:
        speed_pass = max_speed <= speed_limit + 0.001
        jerk_pass = max_jerk <= jerk_limit + 1
    return {
        "pass": speed_pass and jerk_pass,
        "applicable": True,
        "reason": ("窗口内打击动作使用声明的放宽上限，窗口外严格限制" if impact_window
                   else "爆发窗口内蹬伸使用声明的放宽上限，窗口外严格限制" if bursts
                   else "所有动作检查角速度与角加加速度；循环步态使用基线校准上限"),
        "max_speed_deg_s": max_speed,
        "max_speed_at": speed_at,
        "max_jerk_deg_s3": max_jerk,
        "max_jerk_at": jerk_at,
        "impact_window_s": impact_window,
        "max_speed_inside_deg_s": max_speed_inside,
        "max_speed_outside_deg_s": max_speed_outside,
        "max_jerk_inside_deg_s3": max_jerk_inside,
        "max_jerk_outside_deg_s3": max_jerk_outside,
        "burst_windows_s": bursts,
        "max_speed_burst_deg_s": max_speed_burst,
        "max_jerk_burst_deg_s3": max_jerk_burst,
        "limits": {"speed_deg_s": speed_limit, "jerk_deg_s3": jerk_limit,
                    "strict_one_shot_speed_deg_s": MAX_ANGULAR_SPEED_DEG_S,
                    "strict_one_shot_jerk_deg_s3": MAX_JERK_DEG_S3,
                    "impact_speed_deg_s": MAX_IMPACT_SPEED_DEG_S,
                    "impact_jerk_deg_s3": MAX_IMPACT_JERK_DEG_S3,
                    "burst_speed_deg_s": MAX_BURST_SPEED_DEG_S,
                    "burst_jerk_deg_s3": MAX_BURST_JERK_DEG_S3,
                    "cyclic_baseline_calibration": sampler.loop},
    }


def planted_foot_slip(*tracks: list[Vec]) -> float:
    """一段连续着地里脚滑了多少像素（水平面，左右与前后都算）。

    只看鞋底钉没钉住：tracks 从前到后是脚尖前沿、前掌（脚趾后沿）、脚跟后沿的逐帧位置。踩着脚尖抬跟、
    以跟或前掌为轴拧脚，踝点会动，但鞋底有一点不动，不算滑。先看有没有一个点从头到尾贴地不动；
    再逐帧跟着「这一刻贴地、动得最少」的那一点累加位移，脚跟滚到脚尖换支点时也不会误算；相邻两点
    都贴地时，连线上的任一点都算鞋底。取两种量法里小的。
    """
    count = len(tracks[0])
    lowest = [min(track[index][1] for track in tracks) for index in range(count)]
    grounded = [[track[index][1] <= lowest[index] + SOLE_CONTACT_SPREAD_PX for index in range(count)] for track in tracks]
    candidates = []
    for track, down in zip(tracks, grounded):
        if all(down):
            spread = vec_range(track)
            candidates.append(max(spread[0], spread[2]))
    path = [(0.0, 0.0, 0.0)]
    for index in range(1, count):
        steps = [(track[index][0] - track[index - 1][0], 0.0, track[index][2] - track[index - 1][2]) for track in tracks]
        choices = [step for step, down in zip(steps, grounded) if down[index - 1]]
        for near in range(len(tracks) - 1):
            if grounded[near][index - 1] and grounded[near + 1][index - 1]:
                # 两端位移连线上离零最近的一点，就是这一截鞋底上动得最少的那一点。
                along = sub(steps[near + 1], steps[near])
                length = sum(value * value for value in along)
                share = 0.0 if length < 1e-12 else min(1.0, max(0.0, -sum(
                    a * b for a, b in zip(steps[near], along)) / length))
                choices.append(add(steps[near], scale(along, share)))
        step = min(choices, key=lambda move: math.hypot(move[0], move[2]))
        path.append(add(path[-1], step))
    spread = vec_range(path)
    candidates.append(max(spread[0], spread[2]))
    return min(candidates)


def ground_and_center_gates(sampler: AnimationSampler, times: list[float],
                            slip_known_px: float | None = None) -> dict[str, Any]:
    # 循环步态与坐姿没有固定支撑脚，仍报告几何接触数据供接触表核对。
    feet = ("r_foot", "r_toe", "l_foot", "l_toe")
    foot_positions = {bone: [] for bone in feet}
    toe_edges: dict[str, list[Vec]] = {"r": [], "l": []}
    ball_edges: dict[str, list[Vec]] = {"r": [], "l": []}
    heel_edges: dict[str, list[Vec]] = {"r": [], "l": []}
    toe_boxes, heel_boxes = ({side: [element for element in sampler.model.elements if element.get("type") == "cube"
                                     and sampler.model.element_bones.get(element.get("uuid")) == f"{side}_{part}"]
                              for side in ("r", "l")} for part in ("toe", "foot"))
    centers = []
    soles: list[float] = []
    tops: list[float] = []
    contacts: list[dict[str, Any]] = []
    # 触地即支撑要用的逐帧数据：贴地的方块角点、臀部最低点和胯枢轴位置。
    ground_points: list[list[Vec]] = []
    seat_lows: list[float] = []
    pelvis_positions: list[Vec] = []
    corners = lambda element: [
        (x, y, z)
        for x in (float(element["from"][0]), float(element["to"][0]))
        for y in (float(element["from"][1]), float(element["to"][1]))
        for z in (float(element["from"][2]), float(element["to"][2]))
    ]
    for time in times:
        world, _ = sampler.forward_kinematics(time)
        for bone in feet:
            foot_positions[bone].append(world[bone].point(sampler.model.origins[bone]))
        for side, boxes in toe_boxes.items():
            # 脚尖前沿下边的中点（前方是 -Z）；同一块的后沿就是前掌。
            box = min(boxes, key=lambda element: float(element["from"][2]))
            middle = (float(box["from"][0]) + float(box["to"][0])) / 2
            toe_edges[side].append(world[f"{side}_toe"].point((middle, float(box["from"][1]), float(box["from"][2]))))
            ball_edges[side].append(world[f"{side}_toe"].point((middle, float(box["from"][1]), float(box["to"][2]))))
        for side, boxes in heel_boxes.items():
            # 脚跟后沿下边的中点。
            box = max(boxes, key=lambda element: float(element["to"][2]))
            heel_edges[side].append(world[f"{side}_foot"].point((
                (float(box["from"][0]) + float(box["to"][0])) / 2, float(box["from"][1]), float(box["to"][2]))))
        points = []
        weighted_centers: list[tuple[Vec, float]] = []
        bone_volume: dict[str, float] = {}
        foot_points: dict[str, list[Vec]] = {"r": [], "l": []}
        frame_ground: list[Vec] = []
        seat_low = math.inf
        for element in sampler.model.elements:
            bone = sampler.model.element_bones.get(element.get("uuid"))
            if bone not in world or element.get("type") != "cube":
                continue
            transformed = [world[bone].point(point) for point in corners(element)]
            points.extend(transformed)
            frame_ground.extend(point for point in transformed if point[1] <= GROUND_TOLERANCE_PX)
            if bone in SEAT_BONES:
                seat_low = min(seat_low, min(point[1] for point in transformed))
            volume = math.prod(abs(float(element["to"][axis]) - float(element["from"][axis])) for axis in range(3))
            if volume > 0:
                bone_volume[bone] = bone_volume.get(bone, 0.0) + volume
                weighted_centers.append((tuple(sum(point[axis] for point in transformed) / len(transformed)
                                               for axis in range(3)), volume))
            if bone.startswith("r_") and ("foot" in bone or "toe" in bone):
                foot_points["r"].extend(transformed)
            if bone.startswith("l_") and ("foot" in bone or "toe" in bone):
                foot_points["l"].extend(transformed)
        if not points:
            points = [world[bone].point(sampler.model.origins[bone]) for bone in sampler.model.bones]
        if weighted_centers:
            # 以节段质量而非 cube 数量估算重心：躯干 50%、头 8%、每条腿 16%、
            # 每条手臂 5%。同一节段的多个 cube 按体积分配，避免双手前伸把
            # 等权角点平均值错误地拖出单脚支撑范围。
            def segment_mass(bone: str) -> float:
                if bone == "head":
                    return SEGMENT_MASS["head"]
                if bone in {"root", "pelvis", "waist", "chest"}:
                    return SEGMENT_MASS["torso"]
                if "leg" in bone or any(bone.endswith(part) for part in ("thigh", "shin", "foot", "toe")):
                    return SEGMENT_MASS["leg"]
                if "arm" in bone or bone.endswith(("forearm", "hand", "thumb", "fingers_a", "fingers_b")):
                    return SEGMENT_MASS["arm"]
                return 0.0
            total_mass = sum(segment_mass(bone) for bone in bone_volume)
            if total_mass <= 0:
                total_mass = sum(weight for _, weight in weighted_centers)
                centers.append(tuple(sum(center[axis] * weight for center, weight in weighted_centers) / total_mass
                                     for axis in range(3)))
            else:
                centers_by_bone: dict[str, Vec] = {}
                for bone in bone_volume:
                    values = [tuple(sum(world[bone].point(point)[axis] for point in corners(element)) /
                                    len(corners(element)) for axis in range(3))
                              for element in sampler.model.elements
                              if sampler.model.element_bones.get(element.get("uuid")) == bone
                              and element.get("type") == "cube"]
                    volume_values = [math.prod(abs(float(element["to"][axis]) - float(element["from"][axis])) for axis in range(3))
                                     for element in sampler.model.elements
                                     if sampler.model.element_bones.get(element.get("uuid")) == bone
                                     and element.get("type") == "cube"]
                    volume = sum(volume_values)
                    centers_by_bone[bone] = tuple(sum(value[axis] * weight for value, weight in zip(values, volume_values)) /
                                                  volume for axis in range(3))
                centers.append(tuple(sum(centers_by_bone[bone][axis] * segment_mass(bone) for bone in centers_by_bone) /
                                     total_mass for axis in range(3)))
        else:
            centers.append(tuple(sum(point[i] for point in points) / len(points) for i in range(3)))
        sole = min(point[1] for point in points)
        soles.append(sole)
        tops.append(max(point[1] for point in points))
        contacts.append({side: min((point[1] for point in values), default=math.inf) for side, values in foot_points.items()})
        ground_points.append(frame_ground)
        seat_lows.append(seat_low)
        pelvis_positions.append(world["pelvis"].point(sampler.model.origins["pelvis"]))
    slips = {bone: max(vec_range(values)[:2]) for bone, values in foot_positions.items()}
    animation_id = sampler.key.rsplit(".", 1)[-1]
    standing = (not sampler.loop and animation_id not in NON_STANDING_IDS) or animation_id in STANDING_LOOP_IDS
    # 坐地与蹲的剪辑按触地即支撑查：循环段也查地面；臀着地的帧不算脚的支撑段。
    travel = animation_id in TRAVEL_GROUND_IDS
    ground_support = animation_id.startswith(GROUND_SUPPORT_PREFIXES) and not travel and animation_id not in NON_STANDING_IDS
    standing = standing or ground_support
    seated = [ground_support and low <= GROUND_TOLERANCE_PX for low in seat_lows]
    contact_frames = [index for index, value in enumerate(soles) if value >= -GROUND_TOLERANCE_PX]
    support_slip = {side: 0.0 for side in ("r", "l")}
    slip_limit = MAX_FOOT_SLIP_PX if slip_known_px is None else max(MAX_FOOT_SLIP_PX, slip_known_px + 0.02)
    for side in support_slip:
        # 按每段连续着地分别统计：脚离地后落到别处是迈步，不是滑动。
        segments: list[list[int]] = []
        for index in contact_frames:
            if contacts[index][side] > GROUND_TOLERANCE_PX or seated[index]:
                continue
            if segments and index == segments[-1][-1] + 1:
                segments[-1].append(index)
            else:
                segments.append([index])
        for segment in segments:
            if animation_id in TIPTOE_IDS:
                spread = vec_range([toe_edges[side][index] for index in segment])
                support_slip[side] = max(support_slip[side], spread[0], spread[2])
                continue
            support_slip[side] = max(support_slip[side], planted_foot_slip(
                *([track[side][index] for index in segment] for track in (toe_edges, ball_edges, heel_edges))))
    center_pass = True
    unbalanced = [tuple(map(float, window)) for window in sampler.animation.get("unbalanced_windows", [])]
    if standing and contact_frames:
        for index in contact_frames:
            if any(start <= times[index] <= end for start, end in unbalanced):
                continue
            if ground_support:
                support = ground_points[index]
            else:
                support = [foot_positions[f"{side}_foot"][index] for side in ("r", "l")
                           if contacts[index][side] <= GROUND_TOLERANCE_PX]
            if support:
                for axis in (0, 2):
                    values = [point[axis] for point in support]
                    if not (min(values) - 2 <= centers[index][axis] <= max(values) + 2):
                        center_pass = False
    seat_slip = seat_slip_gate(seated, pelvis_positions) if ground_support else 0.0
    gait_support: dict[str, Any] = {
        "pass": True,
        "applicable": False,
        "reason": "仅对 walk/run/sneak_walk 原地循环步态检查支撑脚相对 root 的后移速度",
    }
    if animation_id in GAIT_IDS and sampler.loop:
        # 走/跑的脚在接触地面时允许沿资源 +Z 后移；把每段连续接触分组，
        # 用相邻采样的相对 root 速度衡量是否匀速，避免把抬脚阶段混入统计。
        segments: list[dict[str, Any]] = []
        failures: list[str] = []
        gait_center_pass = True
        gait_center_max_offset = 0.0
        for side in ("r", "l"):
            indices = [index for index, value in enumerate(contacts)
                       if value[side] <= GROUND_TOLERANCE_PX]
            grouped: list[list[int]] = []
            for index in indices:
                if not grouped or index != grouped[-1][-1] + 1:
                    grouped.append([index])
                else:
                    grouped[-1].append(index)
            for group in grouped:
                if len(group) < MIN_GAIT_CONTACT_FRAMES:
                    continue
                relative = []
                for index in group:
                    foot = foot_positions[f"{side}_foot"][index]
                    root = sampler.forward_kinematics(times[index])[0]["root"].point(sampler.model.origins["root"])
                    relative.append(tuple(foot[axis] - root[axis] for axis in range(3)))
                    support = foot_positions[f"{side}_foot"][index]
                    for axis in (0, 2):
                        offset = abs(centers[index][axis] - support[axis])
                        gait_center_max_offset = max(gait_center_max_offset, offset)
                        if offset > MAX_GAIT_CENTER_OFFSET_PX:
                            gait_center_pass = False
                axis = 0 if animation_id in LATERAL_GAIT_IDS else 2
                speeds = [(relative[index + 1][axis] - relative[index][axis]) / (times[index + 1] - times[index])
                          for index in range(len(relative) - 1)]
                median = sorted(speeds)[len(speeds) // 2]
                variation = max(abs(speed - median) for speed in speeds)
                direction = all(speed * median >= -0.5 for speed in speeds)
                item = {
                    "side": side,
                    "start_time_s": times[group[0]],
                    "end_time_s": times[group[-1]],
                    "frame_count": len(group),
                    "median_rearward_speed_px_s": median,
                    "max_speed_deviation_px_s": variation,
                    "direction_consistent": direction,
                    "pass": variation <= MAX_GAIT_SUPPORT_SPEED_VARIATION_PX_S and direction,
                }
                segments.append(item)
                if not item["pass"]:
                    failures.append(f"{side}@{times[group[0]]:.3f}s deviation={variation:.3f}px/s")
        gait_support = {
            "pass": (bool(segments) and not failures and gait_center_pass
                     and min(soles, default=0.0) >= -0.35),
            "applicable": True,
            "reason": "原地循环步态：接触期间支撑脚相对 root 的 +Z 后移速度应保持方向一致且近似恒定",
            "segments": segments,
            "failures": failures,
            "min_sole_y_px": min(soles, default=math.inf),
            "center_pass": gait_center_pass,
            "max_center_offset_px": gait_center_max_offset,
            "limits": {
                "speed_variation_px_s": MAX_GAIT_SUPPORT_SPEED_VARIATION_PX_S,
                "ground_tolerance_px": 0.35,
                "minimum_contact_frames": MIN_GAIT_CONTACT_FRAMES,
                "center_offset_px": MAX_GAIT_CENTER_OFFSET_PX,
            },
        }
    if gait_support["applicable"]:
        ground_pass = bool(gait_support["pass"])
        ground_applicable = True
        ground_reason = gait_support["reason"]
    elif travel:
        ground_pass = min(soles) >= -GROUND_TOLERANCE_PX
        ground_applicable = True
        ground_reason = "位移由程序给的移动过渡段：只查全身不穿地"
    elif standing:
        ground_pass = bool(contact_frames) and max(support_slip.values(), default=0) <= slip_limit \
            and min(soles) >= -GROUND_TOLERANCE_PX and center_pass and seat_slip <= MAX_FOOT_SLIP_PX
        ground_applicable = True
        ground_reason = "站立/一次性动作：检查脚底不穿地、支撑脚滑动和重心投影"
        if ground_support:
            ground_reason = "坐地与蹲：全身不穿地，触地的骨都算支撑面，重心投影在接地点包围盒内；脚和臀着地期间不滑"
    else:
        ground_pass = True
        ground_applicable = False
        ground_reason = "游泳、攀爬、骑乘、鞘翅、跳跃腾空、睡觉或打坐没有站立地面支撑"
    ceiling = CEILING_BLOCKS.get(animation_id)
    if ceiling is not None:
        ground_pass = ground_pass and max(tops) * BLOCKS_PER_PX <= ceiling
    result = {
        "pass": ground_pass,
        "applicable": ground_applicable,
        "reason": ground_reason,
        "max_height_blocks": max(tops, default=0.0) * BLOCKS_PER_PX,
        "ceiling_blocks": ceiling,
        "standing_checks": "applied" if standing else "not_applicable_without_standing_support",
        "min_sole_y_px": min(soles, default=math.inf),
        "contact_frame_count": len(contact_frames),
        "support_foot_slip_px": support_slip,
        "foot_pivot_range_px": slips,
        "center_of_mass_range_px": vec_range(centers),
        "center_pass": center_pass,
        "unbalanced_windows_s": unbalanced,
        "gait_support": gait_support,
        "limits": {"ground_tolerance_px": GROUND_TOLERANCE_PX, "foot_slip_px": slip_limit,
                    "support_margin_px": 2.0},
    }
    if ground_support:
        result["seated_frame_count"] = sum(seated)
        result["seat_slip_px"] = seat_slip
    return result


def seat_slip_gate(seated: list[bool], pelvis_positions: list[Vec]) -> float:
    """臀每段连续着地期间胯枢轴的水平漂移：站起再坐下算重新落座，不算滑。"""
    worst = 0.0
    run: list[Vec] = []
    for flag, position in zip([*seated, False], [*pelvis_positions, (0.0, 0.0, 0.0)]):
        if flag:
            run.append(position)
            continue
        if run:
            worst = max(worst, max(vec_range(run)[0], vec_range(run)[2]))
        run = []
    return worst


def cycle_gates(sampler: AnimationSampler) -> dict[str, Any]:
    if not sampler.loop:
        return {"pass": True, "applicable": False, "reason": "一次性/保持动作没有循环接缝"}
    before = sampler.duration - 1 / 60
    after = sampler.duration
    max_position = 0.0
    max_speed = 0.0
    world0, _ = sampler.forward_kinematics(0.0, wrap=False)
    world_dt, _ = sampler.forward_kinematics(1 / 60, wrap=False)
    world1, _ = sampler.forward_kinematics(after, wrap=False)
    world_before, _ = sampler.forward_kinematics(before, wrap=False)
    for bone in sampler.model.bones:
        p0 = world0[bone].point(sampler.model.origins[bone])
        pdt = world_dt[bone].point(sampler.model.origins[bone])
        p1 = world1[bone].point(sampler.model.origins[bone])
        pb = world_before[bone].point(sampler.model.origins[bone])
        max_position = max(max_position, max(abs(p0[i] - p1[i]) for i in range(3)))
        start_velocity = [(pdt[i] - p0[i]) * 60 for i in range(3)]
        end_velocity = [(p1[i] - pb[i]) * 60 for i in range(3)]
        max_speed = max(max_speed, max(abs(start_velocity[i] - end_velocity[i]) for i in range(3)))
    # 现有 run 的离散根位移在首帧/末帧的有限差分为 31.45 px/s；
    # 位置本身仍连续，阈值按该采样误差校准为 40 px/s。
    seam_speed_limit = 40.0
    return {"pass": max_position <= MAX_SEAM_POSITION_PX and max_speed <= seam_speed_limit,
            "applicable": True, "reason": "循环动画首尾位置与离散速度必须连续",
            "max_position_gap_px": max_position, "max_position_speed_gap_px_s": max_speed,
            "limits": {"position_px": MAX_SEAM_POSITION_PX, "speed_gap_px_s": seam_speed_limit}}


def overlap_gates(sampler: AnimationSampler, times: list[float], chains: list[str] | None = None) -> dict[str, Any]:
    # 对循环基线只报告峰值错开；一次性动作再启用 pre/follow 判定。单臂覆盖层由调用方传入覆盖臂链。
    chains = chains or ["waist", "chest", "r_upper_arm", "r_forearm", "r_hand"]
    peak_times = {}
    for bone in chains:
        values = [max(abs(value) for value in sampler.value(bone, "rotation", time)) for time in times]
        peak_times[bone] = times[values.index(max(values))]
    distinct = len(set(peak_times.values()))
    offsets = [abs(values[0] - values[1]) for values in zip(peak_times.values(), list(peak_times.values())[1:])]
    return {"pass": distinct >= 2 or sampler.loop, "peak_times_s": peak_times, "distinct_peak_times": distinct,
            "minimum_adjacent_offset_s": min(offsets, default=0), "applicable": not sampler.loop,
            "reason": "一次性动作检查躯干→肩→肘→腕错峰；循环动作由周期连续性覆盖"}


def _dot(a: Vec, b: Vec) -> float:
    return sum(a[index] * b[index] for index in range(3))


def _cross(a: Vec, b: Vec) -> Vec:
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def _unit(value: Vec) -> Vec | None:
    length = math.sqrt(_dot(value, value))
    return None if length < 1e-9 else tuple(component / length for component in value)


def _mat_vec(matrix: tuple[float, ...], value: Vec) -> Vec:
    return (matrix[0] * value[0] + matrix[1] * value[1] + matrix[2] * value[2],
            matrix[3] * value[0] + matrix[4] * value[1] + matrix[5] * value[2],
            matrix[6] * value[0] + matrix[7] * value[1] + matrix[8] * value[2])


def _cube_obb(transform: Any, element: dict[str, Any]) -> tuple[Vec, tuple[Vec, Vec, Vec], Vec]:
    low = tuple(float(value) for value in element["from"])
    high = tuple(float(value) for value in element["to"])
    center = tuple((low[index] + high[index]) * 0.5 for index in range(3))
    half = tuple(abs(high[index] - low[index]) * 0.5 for index in range(3))
    origin = tuple(float(value) for value in element.get("origin", center))
    local_rotation = rotation_matrix(tuple(float(value) for value in element.get("rotation", (0, 0, 0))))
    local_center = add(origin, mat_point(local_rotation, sub(center, origin)))
    axes = []
    for basis in ((1, 0, 0), (0, 1, 0), (0, 0, 1)):
        axes.append(_unit(_mat_vec(transform.matrix, mat_point(local_rotation, basis))) or basis)
    return transform.point(local_center), tuple(axes), half


def _obb_separation(first: tuple[Vec, tuple[Vec, Vec, Vec], Vec],
                    second: tuple[Vec, tuple[Vec, Vec, Vec], Vec]) -> float:
    """分离轴上的最大间隙：正值为分开的距离（不小于该值），负值的绝对值为最小穿入深度。"""
    center_a, axes_a, half_a = first
    center_b, axes_b, half_b = second
    candidates = [*axes_a, *axes_b]
    candidates.extend(_cross(axis_a, axis_b) for axis_a in axes_a for axis_b in axes_b)
    delta = sub(center_b, center_a)
    maximum = -math.inf
    for candidate in candidates:
        axis = _unit(candidate)
        if axis is None:
            continue
        radius_a = sum(half_a[index] * abs(_dot(axis, axes_a[index])) for index in range(3))
        radius_b = sum(half_b[index] * abs(_dot(axis, axes_b[index])) for index in range(3))
        maximum = max(maximum, abs(_dot(delta, axis)) - radius_a - radius_b)
    return maximum if math.isfinite(maximum) else 0.0


def _obb_overlap(first: tuple[Vec, tuple[Vec, Vec, Vec], Vec],
                 second: tuple[Vec, tuple[Vec, Vec, Vec], Vec]) -> float:
    return max(0.0, -_obb_separation(first, second))


def _obb_contains_center(box: tuple[Vec, tuple[Vec, Vec, Vec], Vec], point: Vec, tolerance: float) -> bool:
    center, axes, half = box
    delta = sub(point, center)
    return all(abs(_dot(delta, axes[index])) <= half[index] + tolerance for index in range(3))


def arm_intersection_gates(sampler: AnimationSampler, times: list[float]) -> dict[str, Any]:
    """用定向盒分离轴检查前臂/手是否穿入头、胸、腰或胯。"""
    body_names = {"head", "chest", "waist", "pelvis"}
    arm_names = {f"{side}_{part}" for side in ("r", "l") for part in ("forearm", "hand")}
    by_bone: dict[str, list[dict[str, Any]]] = {bone: [] for bone in body_names | arm_names}
    for element in sampler.model.elements:
        bone = sampler.model.element_bones.get(element.get("uuid"))
        if bone in by_bone and element.get("type") == "cube":
            by_bone[bone].append(element)
    if not any(by_bone.values()):
        return {"pass": True, "applicable": False, "reason": "模型没有可用于穿模检查的前臂/手与躯干方块"}
    maximum = 0.0
    worst: dict[str, Any] | None = None
    failures: list[str] = []
    candidates = 0
    for time in times:
        world, _ = sampler.forward_kinematics(time)
        boxes: dict[str, list[tuple[Vec, tuple[Vec, Vec, Vec], Vec]]] = {bone: [] for bone in by_bone}
        for bone, elements in by_bone.items():
            if bone not in world:
                continue
            for element in elements:
                boxes[bone].append(_cube_obb(world[bone], element))
        for arm in sorted(arm_names):
            for body in sorted(body_names):
                if arm not in world or body not in world:
                    continue
                for arm_box in boxes[arm]:
                    for body_box in boxes[body]:
                        # 肩部切口和相邻蒙皮的共面不算穿入；只有前臂/手的
                        # 实际中心进入躯干定向盒（含容差）才继续计算穿透深度。
                        if not _obb_contains_center(body_box, arm_box[0], ARM_INTERSECTION_TOLERANCE_PX):
                            continue
                        depth = _obb_overlap(arm_box, body_box)
                        if depth <= 0:
                            continue
                        candidates += 1
                        if depth > maximum:
                            maximum = depth
                            worst = {"arm": arm, "body": body, "time_s": time, "overlap_px": depth}
                        if depth > ARM_INTERSECTION_TOLERANCE_PX:
                            failures.append(f"{arm} 与 {body} 在 {time:.3f}s 重叠 {depth:.3f}px")
    return {
        "pass": not failures,
        "applicable": True,
        "reason": "前臂/手 cube 与头、胸、腰、胯 OBB 的最大穿入深度不得超过容差",
        "max_overlap_px": maximum,
        "candidate_intersections": candidates,
        "worst": worst,
        "failures": failures[:20],
        "failure_count": len(failures),
        "tolerance_px": ARM_INTERSECTION_TOLERANCE_PX,
    }


def weapon_of(animation_id: str) -> str | None:
    return next((weapon for prefix, weapon in WEAPON_PREFIXES if animation_id.startswith(prefix)), None)


# 不带 _off、兵器却握在左手的剪辑。
LEFT_HAND_WEAPON_IDS = {"gesture_treasure_ungird", "gesture_treasure_hand_sword", "gesture_passer_seeker_test_heat"}


def weapon_held_window(sampler: AnimationSampler) -> tuple[float, float]:
    """兵器画在手里的时段；不是拔、收剪辑，或者没有标记，就是全程。"""
    animation_id = sampler.key.rsplit(".", 1)[-1].removesuffix(ROBED_SUFFIX).removesuffix("_off")
    if animation_id == "gesture_passer_nemesis_claim":      # 地上那件攥到手里才算
        return _timeline_time(sampler, "grab"), math.inf
    if animation_id == "gesture_treasure_ungird":           # 解开带扣，连鞘剑才到手里
        return _timeline_time(sampler, "grab"), math.inf
    if animation_id in WEAPON_HANDOVER_IDS:
        moment = _timeline_time(sampler, "release")
        assert moment is not None, f"{animation_id} 缺 release 标记"
        return 0.0, moment
    for suffix, marker in WEAPON_HELD_MARKERS:
        moment = _timeline_time(sampler, marker) if animation_id.endswith(suffix) else None
        if moment is not None:
            return (moment, math.inf) if marker == "equip" else (0.0, moment)
    return 0.0, math.inf


def _plate_points(origin: Vec, plate: tuple, outward: float) -> list[Vec]:
    """盾面：手外侧一块圆板，里、中、外三层，每像素一点（只取两层会把 4 像素厚的躯干夹在中间漏掉）。outward 是手背朝外那一侧的 X 正负。"""
    layers, center, radius = plate
    reach = range(-math.floor(radius), math.floor(radius) + 1)
    return [(origin[0] + outward * layer, origin[1] + center[1] + y, origin[2] + center[2] + z)
            for layer in layers for y in reach for z in reach if y * y + z * z <= radius * radius]


def _weapon_points(origin: Vec, shape: dict[str, Any], outward: float = 1.0) -> list[Vec]:
    if "plate" in shape:
        return _plate_points(origin, shape["plate"], outward)

    def along(start: Vec, end: Vec) -> list[Vec]:
        count = max(1, math.ceil(math.dist(start, end) / WEAPON_SAMPLE_STEP_PX))
        return [tuple(origin[k] + start[k] + (end[k] - start[k]) * i / count for k in range(3)) for i in range(count + 1)]

    points = along(*shape["line"])
    if "head" in shape:
        start, end, half = shape["head"]
        wide, tall = half if isinstance(half, tuple) else (half, half)
        corners = [(x, y, 0.0) for x in (-wide, 0.0, wide) for y in (-tall, 0.0, tall) if (x, y) != (0.0, 0.0)]
        points += [add(point, corner) for point in along(start, end) for corner in corners]
    return points


def weapon_body_gates(sampler: AnimationSampler, times: list[float], known_px: dict[str, float] | None = None) -> dict[str, Any]:
    """兵器中心线（锤连锤头）扎进头、胸、腰、胯方块的深度不得超过容差。

    known_px 是立这道门以前就有的旧账（骨 → 深度），这段剪辑只许变浅，不许变深。
    """
    animation_id = sampler.key.rsplit(".", 1)[-1]
    weapon = weapon_of(animation_id)
    if weapon is None:
        return {"pass": True, "applicable": False, "reason": "不是登记过的持械剪辑"}
    name = animation_id.removesuffix(ROBED_SUFFIX)
    left = name.endswith("_off") or name in LEFT_HAND_WEAPON_IDS
    if name.startswith(OTHER_HAND_WEAPON_PREFIXES):
        left = not left
    socket = "l_item" if left else "r_item"
    held = [(socket, _weapon_points(sampler.model.origins[socket], WEAPON_SHAPES[weapon]))]
    offhand = next((shape for prefix, shape in OFFHAND_PREFIXES if animation_id.startswith(prefix)), None)
    if offhand is not None:
        other = "r_item" if socket == "l_item" else "l_item"
        held.append((other, _weapon_points(sampler.model.origins[other], WEAPON_SHAPES[offhand], 1.0 if other == "l_item" else -1.0)))
    boxes: list[tuple[str, dict[str, Any]]] = []
    for element in sampler.model.elements:
        bone = sampler.model.element_bones.get(element.get("uuid"))
        if bone in {"head", "chest", "waist", "pelvis"} and element.get("type") == "cube" and not element.get("inflate"):
            boxes.append((bone, element))
    deepest: dict[str, dict[str, float]] = {}
    spans: dict[str, list[list[float]]] = {}
    held_from, held_to = weapon_held_window(sampler)
    for time in times:
        if not held_from - WEAPON_HELD_MARGIN_S <= time <= held_to + WEAPON_HELD_MARGIN_S:
            continue
        world, _ = sampler.forward_kinematics(time)
        placed = [world[bone].point(point) for bone, points in held for point in points]
        for bone, element in boxes:
            center, axes, half = _cube_obb(world[bone], element)
            depth = max(min(half[k] - abs(_dot(axes[k], sub(point, center))) for k in range(3)) for point in placed)
            if depth > deepest.get(bone, {"depth_px": 0.0})["depth_px"]:
                deepest[bone] = {"depth_px": depth, "time_s": time}
            if depth > WEAPON_BODY_TOLERANCE_PX:
                runs = spans.setdefault(bone, [])
                if runs and time - runs[-1][1] < 0.03:
                    runs[-1][1] = time
                else:
                    runs.append([time, time])
    known = known_px or {}
    failures = [f"{weapon if offhand is None else weapon + '＋' + offhand} 穿 {bone} {depth['depth_px']:.2f}px，最深在 {depth['time_s']:.2f}s"
                for bone, depth in deepest.items()
                if depth["depth_px"] > max(WEAPON_BODY_TOLERANCE_PX, known.get(bone, 0.0) + 0.05)]
    return {"pass": not failures, "applicable": True,
            "reason": "兵器中心线（锤连锤头）穿进头、胸、腰、胯的深度不得超过容差；旧账只许变浅",
            "weapon": weapon, "deepest": deepest, "spans_s": spans, "known_px": known,
            "failures": failures, "tolerance_px": WEAPON_BODY_TOLERANCE_PX}


def hand_contact_gates(sampler: AnimationSampler, times: list[float]) -> dict[str, Any]:
    """两手相触窗口：每帧至少一对手与目标贴合，所有手与目标对的穿入不超过容差。"""
    windows = [tuple(map(float, window)) for window in sampler.animation.get("hand_contact_windows", [])]
    if not windows:
        return {"pass": True, "applicable": False, "reason": "未声明 hand_contact_windows"}
    # 手含手掌、拇指与两组手指；目标是另一只手、另一条前臂和躯干、头、两条大腿。两只手互为目标的对只记一次。
    hand_parts = ("hand", "thumb", "fingers_a", "fingers_b")
    body_targets = ("head", "chest", "waist", "pelvis", "r_thigh", "l_thigh")
    pairs = [(f"r_{first}", f"l_{second}") for first in hand_parts for second in hand_parts]
    for side, other in (("r", "l"), ("l", "r")):
        for part in hand_parts:
            pairs.append((f"{side}_{part}", f"{other}_forearm"))
            pairs.extend((f"{side}_{part}", target) for target in body_targets)
    # 内外两层方块的定向盒相同（外层只是 inflate），只取不膨胀的皮肤内层。
    by_bone: dict[str, list[dict[str, Any]]] = {bone: [] for pair in pairs for bone in pair}
    for element in sampler.model.elements:
        bone = sampler.model.element_bones.get(element.get("uuid"))
        if bone in by_bone and element.get("type") == "cube" and not element.get("inflate"):
            by_bone[bone].append(element)
    failures: list[str] = []
    max_gap = 0.0
    max_penetration = 0.0
    worst_gap: dict[str, Any] | None = None
    worst_penetration: dict[str, Any] | None = None
    checked = 0
    for time in times:
        if not any(start - 1e-9 <= time <= end + 1e-9 for start, end in windows):
            continue
        checked += 1
        world, _ = sampler.forward_kinematics(time)
        boxes = {bone: [_cube_obb(world[bone], element) for element in elements]
                 for bone, elements in by_bone.items()}
        best_gap = math.inf
        best_pair: tuple[str, str] | None = None
        for hand, target in pairs:
            separation = max(_obb_separation(first, second) for first in boxes[hand] for second in boxes[target])
            # 贴合看最近的一对；穿入对窗口里所有对都查。
            if separation < best_gap:
                best_gap = separation
                best_pair = (hand, target)
            penetration = max(0.0, -separation)
            if penetration > max_penetration:
                max_penetration = penetration
                worst_penetration = {"pair": [hand, target], "time_s": time, "penetration_px": penetration}
            if penetration > ARM_INTERSECTION_TOLERANCE_PX:
                failures.append(f"{hand} 与 {target} 在 {time:.3f}s 穿入 {penetration:.3f}px")
        gap = max(0.0, best_gap)
        if worst_gap is None or gap > max_gap:
            max_gap = gap
            worst_gap = {"pair": list(best_pair or ()), "time_s": time, "gap_px": gap}
        if gap > MAX_HAND_CONTACT_GAP_PX:
            failures.append(f"{time:.3f}s 最近一对 {best_pair} 间隙 {gap:.3f}px")
    if checked == 0:
        failures.append("hand_contact_windows 内没有采样帧")
    return {
        "pass": not failures,
        "applicable": True,
        "reason": f"相触窗口内每帧至少一对手与目标间隙 ≤ {MAX_HAND_CONTACT_GAP_PX}px，所有对穿入 ≤ {ARM_INTERSECTION_TOLERANCE_PX}px",
        "windows_s": windows,
        "checked_frames": checked,
        "max_gap_px": max_gap,
        "worst_gap": worst_gap,
        "max_penetration_px": max_penetration,
        "worst_penetration": worst_penetration,
        "failures": failures[:20],
        "failure_count": len(failures),
    }


def _motion_series(sampler: AnimationSampler, bone: str, times: list[float],
                   rotation_threshold: float = EFFECTIVE_ROTATION_DEG) -> tuple[list[float], str, int] | None:
    """选择骨骼最主要的局部运动通道，返回归一化前曲线和峰值帧。"""
    rotations = bone_local_values(sampler, bone, "rotation", times)
    positions = bone_local_values(sampler, bone, "position", times)
    rotation_ranges = vec_range(rotations)
    position_ranges = vec_range(positions)
    if max(rotation_ranges, default=0.0) >= rotation_threshold:
        axis = max(range(3), key=lambda index: rotation_ranges[index])
        # 先展开角度：root 换回 0° 的整圈跳变不能进入相关性和峰值判定。
        values = unwrap_degrees([frame[axis] for frame in rotations])
        channel = f"rotation_{'xyz'[axis]}"
    elif max(position_ranges, default=0.0) >= EFFECTIVE_POSITION_PX:
        axis = max(range(3), key=lambda index: position_ranges[index])
        values = [frame[axis] for frame in positions]
        channel = f"position_{'xyz'[axis]}"
    else:
        return None
    peak = max(range(len(values)), key=lambda index: abs(values[index]))
    return values, channel, peak


def anti_forgery_correlation_gates(sampler: AnimationSampler, times: list[float], active: set[str]) -> dict[str, Any]:
    """检查有效骨骼是否共享同一条按比例复制的时间曲线。"""
    normalized: dict[str, list[float]] = {}
    peaks: dict[str, int] = {}
    channels: dict[str, str] = {}
    # 睡眠的有效运动阈值是 1°，相关性也按同一阈值取曲线，防伪造检查不因幅度小而失效。
    animation_id = sampler.key.rsplit(".", 1)[-1]
    threshold = SLEEP_EFFECTIVE_ROTATION_DEG if animation_id in SLEEP_POSE_IDS else EFFECTIVE_ROTATION_DEG
    for bone in sorted(active):
        selected = _motion_series(sampler, bone, times, threshold)
        if selected is None:
            continue
        values, channel, peak = selected
        mean = sum(values) / len(values)
        variance = sum((value - mean) ** 2 for value in values) / len(values)
        if variance <= 1e-12:
            continue
        deviation = math.sqrt(variance)
        normalized[bone] = [(value - mean) / deviation for value in values]
        peaks[bone] = peak
        channels[bone] = channel
    pairs: list[dict[str, Any]] = []
    total_pairs = len(normalized) * (len(normalized) - 1) // 2
    names = sorted(normalized)
    for left_index, left in enumerate(names):
        for right in names[left_index + 1:]:
            correlation = sum(a * b for a, b in zip(normalized[left], normalized[right])) / len(times)
            peak_distance = abs(peaks[left] - peaks[right])
            if abs(correlation) > CURVE_CORRELATION_THRESHOLD and peak_distance < CORRELATED_PEAK_FRAME_DISTANCE:
                pairs.append({"left": left, "right": right, "correlation": correlation,
                              "peak_frame_distance": peak_distance})
    ratio = len(pairs) / total_pairs if total_pairs else 0.0
    return {
        "pass": ratio <= MAX_CORRELATED_PAIR_RATIO,
        "applicable": len(normalized) >= 2,
        "reason": "有效骨骼的归一化时间曲线不能按比例复制；左右镜像按绝对相关系数计",
        "effective_series": len(normalized),
        "channels": channels,
        "correlated_pairs": pairs,
        "correlated_pair_count": len(pairs),
        "total_pair_count": total_pairs,
        "ratio": ratio,
        "limits": {"correlation": CURVE_CORRELATION_THRESHOLD,
                    "peak_frame_distance_lt": CORRELATED_PEAK_FRAME_DISTANCE,
                    "max_ratio": MAX_CORRELATED_PAIR_RATIO},
    }


def _phase_ranges(sampler: AnimationSampler) -> tuple[list[tuple[str, float, float]], bool]:
    """读取资源声明的阶段；穿戴事件也提供一个不改变资源的阶段边界回退。"""
    raw = sampler.animation.get("phases")
    ranges: list[tuple[str, float, float]] = []
    if isinstance(raw, list):
        for index, item in enumerate(raw):
            if isinstance(item, dict):
                start, end = item.get("start", item.get("start_s")), item.get("end", item.get("end_s"))
                name = str(item.get("id", item.get("name", f"phase_{index}")))
            elif isinstance(item, list) and len(item) == 2:
                start, end, name = item[0], item[1], f"phase_{index}"
            else:
                continue
            if isinstance(start, (int, float)) and isinstance(end, (int, float)) and 0 <= start < end <= sampler.duration:
                ranges.append((name, float(start), float(end)))
    elif isinstance(raw, dict):
        for name, item in raw.items():
            if isinstance(item, list) and len(item) == 2:
                start, end = item
                if isinstance(start, (int, float)) and isinstance(end, (int, float)) and 0 <= start < end <= sampler.duration:
                    ranges.append((str(name), float(start), float(end)))
    if ranges:
        return sorted(ranges, key=lambda item: (item[1], item[2])), True
    # equip 事件把取物、穿戴和（靴子）第二次穿戴自然分开；这也是
    # 没有额外元数据时唯一可审计的阶段声明。
    event_times = sorted({float(time) for time, names in sampler.animation.get("timeline", {}).items()
                          if "equip" in (names if isinstance(names, list) else [names])})
    if event_times:
        boundaries = [0.0, *event_times, sampler.duration]
        return ([(f"event_phase_{index}", start, end)
                 for index, (start, end) in enumerate(zip(boundaries, boundaries[1:])) if end > start], False)
    return [("whole_clip", 0.0, sampler.duration)], False


def _phase_chains(sampler: AnimationSampler) -> dict[str, list[str]]:
    """对象写法的阶段可带 chain（近端到远端的骨名列表），覆盖按 id 推断的主链；踢腿段用胯 → 大腿 → 小腿 → 脚。"""
    chains: dict[str, list[str]] = {}
    raw = sampler.animation.get("phases")
    if not isinstance(raw, list):
        return chains
    for index, item in enumerate(raw):
        if not isinstance(item, dict) or "chain" not in item:
            continue
        chain = item["chain"]
        # 资源边界校验一次：骨名必须存在，至少 3 根才能判错峰。
        if not isinstance(chain, list) or len(chain) < 3 or any(bone not in sampler.model.bones for bone in chain):
            raise ValueError(f"phases[{index}].chain 必须是至少 3 根已有骨骼的列表: {chain}")
        chains[str(item.get("id", item.get("name", f"phase_{index}")))] = [str(bone) for bone in chain]
    return chains


def anti_forgery_peak_order_gates(sampler: AnimationSampler, times: list[float], active: set[str]) -> dict[str, Any]:
    """在每个声明阶段内按主动作方向角速度峰值检查传力链错峰。"""
    if sampler.loop:
        return {"pass": True, "applicable": False, "reason": "循环动作没有唯一主动作峰值，错峰由周期和曲线相关性覆盖"}
    animation_id = sampler.key.rsplit(".", 1)[-1]
    if animation_id == "jump":
        chain = ["r_thigh", "r_shin", "r_foot"]
    elif animation_id.startswith(("crossbow_charge", "bow_draw", "wayfarer_")):
        # 弩装填、拉弓与行矢各式的主动作在拉弦臂（弓梢的戳、弩的推拉也在这条臂）：主手持弓/弩时是左臂。
        side = "r" if animation_id.endswith("_off") else "l"
        chain = ["waist", "chest", f"{side}_upper_arm", f"{side}_forearm", f"{side}_hand"]
    else:
        side = "l" if animation_id.endswith("_off") else "r"
        chain = ["waist", "chest", f"{side}_upper_arm", f"{side}_forearm", f"{side}_hand"]
    phase_results: list[dict[str, Any]] = []
    all_peak_times: dict[str, float] = {}
    all_details: dict[str, Any] = {}
    missing: list[str] = []
    tolerance = PEAK_ORDER_FRAME_TOLERANCE / 60
    phase_ranges, explicitly_declared = _phase_ranges(sampler)
    phase_chains = _phase_chains(sampler)
    default_chain = chain
    for phase_name, start, end in phase_ranges:
        chain = phase_chains.get(phase_name, default_chain)
        indices = [index for index, time in enumerate(times) if start <= time <= end]
        if animation_id == "jump":
            indices = [index for index in indices if times[index] >= 0.55]
        if len(indices) < 2:
            continue
        phase_peaks: dict[str, float] = {}
        phase_details: dict[str, Any] = {}
        phase_missing: list[str] = []
        for bone in chain:
            selected = _motion_series(sampler, bone, times)
            if selected is None:
                phase_missing.append(bone)
                continue
            values = [selected[0][index] for index in indices]
            phase_times = [times[index] for index in indices]
            if max(values) - min(values) < EFFECTIVE_ROTATION_DEG:
                continue
            peak, speed, direction = _directional_peak(values, phase_times)
            peak_time = phase_times[peak]
            phase_peaks[bone] = peak_time
            phase_details[bone] = {"time_s": peak_time, "speed_deg_s": speed, "direction": direction,
                                   "axis": selected[1][-1]}
            all_peak_times[bone] = peak_time
            all_details[bone] = phase_details[bone]
        ordered = [phase_peaks[bone] for bone in chain if bone in phase_peaks]
        if len(ordered) < 3:
            continue
        monotonic = all(left <= right + tolerance for left, right in zip(ordered, ordered[1:]))
        strict_shift = any(left < right - 1e-9 for left, right in zip(ordered, ordered[1:]))
        phase_results.append({"id": phase_name, "start_s": start, "end_s": end, "chain": chain,
                              "peak_times_s": phase_peaks, "peaks": phase_details,
                              "missing": phase_missing, "pass": monotonic and (strict_shift or animation_id == "jump")})
        missing.extend(phase_missing)
    # timeline equip 只能提供边界，不能声明每段的主动作方向和骨骼链；它们
    # 仍输出诊断峰值，但不把缺少阶段声明的动作伪造为通过/失败。
    applicable = bool(phase_results) and (explicitly_declared or not any(
        name.startswith("event_phase_") for name, _, _ in phase_ranges))
    return {
        "pass": (all(item["pass"] for item in phase_results) if explicitly_declared
                 else all(item["pass"] for item in phase_results) if applicable else True),
        "applicable": applicable,
        "reason": "每个显式声明阶段按主动作方向角速度峰值检查近端先于远端；同帧允许 60 Hz 两帧量化容差"
                   if explicitly_declared else "仅有 equip 事件边界，缺少阶段主动作声明；峰值仅作诊断",
        "chain": default_chain,
        "phases": phase_results,
        "peak_times_s": all_peak_times,
        "peaks": all_details,
        "missing": sorted(set(missing)),
        "strictly_later": all(item["pass"] for item in phase_results) if phase_results else False,
    }


def anti_forgery_multi_axis_gates(sampler: AnimationSampler, times: list[float], active: set[str], applicable: bool) -> dict[str, Any]:
    """全身动作至少有若干主要骨骼在两个旋转轴上有效运动。"""
    if not applicable:
        return {"pass": True, "applicable": False, "reason": "非第 3 节定义的全身动作"}
    major = ["pelvis", "waist", "chest", "head",
             "r_upper_arm", "r_forearm", "r_hand", "l_upper_arm", "l_forearm", "l_hand",
             "r_thigh", "r_shin", "r_foot", "l_thigh", "l_shin", "l_foot"]
    measurements: dict[str, list[str]] = {}
    for bone in major:
        if bone not in active:
            continue
        values = bone_local_values(sampler, bone, "rotation", times)
        ranges = vec_range(values)
        axes = ["xyz"[index] for index, value in enumerate(ranges) if value >= MULTI_AXIS_ROTATION_DEG]
        if len(axes) >= 2:
            measurements[bone] = axes
    return {
        "pass": len(measurements) >= MIN_MULTI_AXIS_BONES,
        "applicable": True,
        "reason": "全身动作至少 3 根主要骨骼必须在两个以上旋转轴有效运动",
        "bones": measurements,
        "count": len(measurements),
        "minimum": MIN_MULTI_AXIS_BONES,
        "threshold_deg": MULTI_AXIS_ROTATION_DEG,
    }


def splash_grip_gates(sampler: AnimationSampler, times: list[float], side: str) -> dict[str, Any]:
    """按目录放手点检查每一片指骨；末帧回架时手指已重新收拢。"""
    release = 0.60
    open_times = [t for t in times if 0.74 <= t <= 0.77]
    sign = 1 if side == "r" else -1
    failures = []
    measures = {}
    if _timeline_time(sampler, "release") != release:
        failures.append("放手标记必须在第 12 tick")
    for part, minimum in (("thumb", 30), ("fingers_a", 55), ("fingers_b", 55)):
        bone = f"{side}_{part}"
        grip = min(sign * sampler.value(bone, "rotation", t, wrap=False)[2] for t in times if t < release)
        spread = max((abs(sampler.value(bone, "rotation", t, wrap=False)[2]) for t in open_times), default=math.inf)
        measures[bone] = {"minimum_grip_deg": grip, "open_max_curl_deg": spread}
        if grip < minimum:
            failures.append(f"{bone} 放手前握持不足 {minimum}°")
        if spread > 12:
            failures.append(f"{bone} 空手跟随时屈曲超过 12°")
    return {"pass": not failures, "applicable": True, "release_s": release,
            "fingers": measures, "failures": failures}


def grip_gates(sampler: AnimationSampler, times: list[float], active: set[str]) -> dict[str, Any]:
    animation_id = sampler.key.rsplit(".", 1)[-1]
    if animation_id not in GRIP_IDS:
        return {"pass": True, "applicable": False, "reason": "非持物动作"}
    sides = ("l",) if animation_id.endswith("_off") else ("r",)
    if animation_id in {"piglin_sword_gold_splash", "piglin_sword_gold_splash_off"}:
        return splash_grip_gates(sampler, times, sides[0])
    measurements = {}
    failures = []
    for side in sides:
        fingers = [f"{side}_thumb", f"{side}_fingers_a", f"{side}_fingers_b"]
        values = [max_abs(bone_local_values(sampler, bone, "rotation", times)) for bone in fingers]
        measurements[side] = dict(zip(fingers, values))
        if not any(value >= EFFECTIVE_ROTATION_DEG for value in values):
            failures.append(f"{side} 手指没有握持姿势")
    return {"pass": not failures, "applicable": True, "sides": sides,
            "max_abs_deg": measurements, "failures": failures}


def look_layer_gates(sampler: AnimationSampler, times: list[float]) -> dict[str, Any]:
    """视线层：头/胸/腰主轴随角度单调，两端合计等于原版视线角度；偏航层左右镜像对称。"""
    animation_id = sampler.key.rsplit(".", 1)[-1]
    axis_name, end_angle = LOOK_LAYER_IDS[animation_id]
    axis = "xyz".index(axis_name)
    chain = ("head", "chest", "waist")
    failures: list[str] = []
    # 主轴方向：时间从 0 到 1 时，偏航层角度增大、俯仰层（Minecraft 正值低头）面板 X 减小。
    direction = 1.0 if end_angle > 0 else -1.0
    for bone in chain:
        values = [sampler.value(bone, "rotation", time, wrap=False)[axis] for time in times]
        drops = [direction * (right - left) for left, right in zip(values, values[1:])]
        if min(drops) < -1e-6:
            failures.append(f"{bone} 主轴不单调")
    end_sum = sum(sampler.value(bone, "rotation", sampler.duration, wrap=False)[axis] for bone in chain)
    start_sum = sum(sampler.value(bone, "rotation", 0.0, wrap=False)[axis] for bone in chain)
    if abs(end_sum - end_angle) > LOOK_LAYER_SUM_TOLERANCE_DEG or abs(start_sum + end_angle) > LOOK_LAYER_SUM_TOLERANCE_DEG:
        failures.append(f"头胸腰合计 {start_sum:.2f}/{end_sum:.2f}° 不等于原版 ±{abs(end_angle)}°")
    symmetry = 0.0
    if axis_name == "y":
        # 偏航层：pose(t) 必须等于 pose(1-t) 的左右镜像（交换 r_/l_，Y、Z 取反）。
        for time in times:
            for bone in sampler.model.bones:
                mirrored = ("l_" + bone[2:]) if bone.startswith("r_") else ("r_" + bone[2:]) if bone.startswith("l_") else bone
                a = sampler.value(bone, "rotation", time, wrap=False)
                b = sampler.value(mirrored, "rotation", sampler.duration - time, wrap=False)
                symmetry = max(symmetry, abs(a[0] - b[0]), abs(a[1] + b[1]), abs(a[2] + b[2]))
        if symmetry > LOOK_LAYER_SYMMETRY_TOLERANCE_DEG:
            failures.append(f"左右镜像误差 {symmetry:.3f}°")
    neutral = max(abs(component) for bone in sampler.model.bones
                  for component in sampler.value(bone, "rotation", sampler.duration / 2, wrap=False))
    if neutral > LOOK_LAYER_SYMMETRY_TOLERANCE_DEG:
        failures.append(f"零视线姿态不为零（{neutral:.3f}°）")
    return {"pass": not failures, "applicable": True,
            "reason": "视线层：主轴单调、两端合计等于原版视线角度、零点为零；偏航层左右镜像",
            "start_sum_deg": start_sum, "end_sum_deg": end_sum, "symmetry_error_deg": symmetry,
            "failures": failures}


def report(sampler: AnimationSampler, impact_window: list[tuple[float, float]] | None = None,
           weapon_known_px: dict[str, float] | None = None, slip_known_px: float | None = None) -> dict[str, Any]:
    times = sample_times(sampler)
    animation_id = sampler.key.rsplit(".", 1)[-1]
    threshold = SLEEP_EFFECTIVE_ROTATION_DEG if animation_id in SLEEP_POSE_IDS else EFFECTIVE_ROTATION_DEG
    active, ranges = effective_bones(sampler, times, threshold)
    torso = {bone: bone in active for bone in ("pelvis", "waist", "chest", "head")}
    arms = {side: any(bone in active for bone in (f"{side}_upper_arm", f"{side}_forearm", f"{side}_hand"))
            for side in ("r", "l")}
    full_body = animation_id in FULL_BODY_IDS
    all_body_pass = (not full_body) or (arms["r"] and arms["l"]
                                      and all(torso.values())
                                      and any(bone in active for bone in ("r_thigh", "l_thigh")))
    effective_pass = len(active) >= 10 if not sampler.loop or animation_id not in {"walk", "run", "meditate"} else True
    torso_pass = all(torso.values()) if not sampler.loop or animation_id not in {"walk", "run", "meditate"} else True
    preparation = preparation_follow_gates(sampler, times)
    ground = ground_and_center_gates(sampler, times, slip_known_px)
    grip = grip_gates(sampler, times, active)
    angle = angle_gates(sampler, times)
    overlap = overlap_gates(sampler, times)
    arm_intersection = arm_intersection_gates(sampler, times)
    weapon_body = weapon_body_gates(sampler, times, weapon_known_px)
    hand_contact = hand_contact_gates(sampler, times)
    correlation = anti_forgery_correlation_gates(sampler, times, active)
    peak_order = anti_forgery_peak_order_gates(sampler, times, active)
    multi_axis = anti_forgery_multi_axis_gates(sampler, times, active, full_body and animation_id not in SLEEP_POSE_IDS)
    if animation_id in SLEEP_POSE_IDS:
        multi_axis["reason"] = "睡眠姿势判据：静止睡姿上的轻微呼吸，不要求 3° 双轴运动"
    cycle = cycle_gates(sampler)
    velocity = velocity_gates(sampler, times, impact_window)
    look_layer: dict[str, Any] = {"pass": True, "applicable": False, "reason": "仅 layer: look 的视线层资源适用"}
    if animation_id in LOOK_LAYER_IDS:
        # 视线层没有时间意义：时间型门禁写明不适用，改由姿势层判据；其他动作不受影响。
        reason = "视线层是姿势空间剪辑（时间轴表示视线角度），改由视线层判据检查"
        for item in (preparation, overlap, correlation, peak_order, velocity, ground):
            item.update({"pass": True, "applicable": False, "reason": reason})
        look_layer = look_layer_gates(sampler, times)
        effective_pass = len(active) >= MIN_LOOK_LAYER_BONES
        torso_pass = all(torso[bone] for bone in ("waist", "chest", "head"))
    effective_minimum = 10
    effective_reason = "一次性/保持动作至少 10 根骨骼；三段基线循环按实测数量单独报告"
    torso_applicable = True
    torso_reason = "一次性/保持动作必须有胯腰胸头；循环基线记录实际参与部位"
    if animation_id in ARM_OVERLAY_IDS:
        # 单臂覆盖层只接管一条手臂：手指恒定、挂点随手走，有效运动只数覆盖臂上臂、前臂、手。
        side = ARM_OVERLAY_IDS[animation_id]
        chain = [f"{side}_upper_arm", f"{side}_forearm", f"{side}_hand"]
        effective_minimum = MIN_ARM_OVERLAY_BONES
        effective_reason = "单臂覆盖层按覆盖臂上臂、前臂、手计数"
        effective_pass = sum(bone in active for bone in chain) >= MIN_ARM_OVERLAY_BONES
        torso_applicable = False
        torso_reason = "单臂覆盖层的遮罩不含躯干与头"
        torso_pass = True
        overlap = overlap_gates(sampler, times, chain)
        overlap["reason"] = "单臂覆盖层检查覆盖臂肩→肘→腕错峰"
        reason = "单臂覆盖层：遮罩外的躯干与腿归下层的式，收臂到位后保持，没有主动作峰值"
        for item in (preparation, peak_order, ground):
            item.update({"pass": True, "applicable": False, "reason": reason})
        if not animation_id.startswith("spear_"):
            grip.update({"pass": True, "applicable": False,
                         "reason": "单臂覆盖层手指恒为下层双手式 0 s 握拳，由原型自查核对"})
    if animation_id in FINGER_OVERLAY_IDS:
        # 手指覆盖层整段保持握拳：不要求运动，覆盖手三片手指的旋转绝对值都达到有效阈值才算参与。
        side = FINGER_OVERLAY_IDS[animation_id]
        fingers = [f"{side}_thumb", f"{side}_fingers_a", f"{side}_fingers_b"]
        held = [bone for bone in fingers
                if max_abs(bone_local_values(sampler, bone, "rotation", times)) >= EFFECTIVE_ROTATION_DEG]
        effective_minimum = MIN_FINGER_OVERLAY_BONES
        effective_reason = "手指覆盖层按覆盖手三片手指的保持角度计数（静止保持，不要求运动）"
        effective_pass = len(held) >= MIN_FINGER_OVERLAY_BONES
        torso_applicable = False
        torso_reason = "手指覆盖层的遮罩不含躯干与头"
        torso_pass = True
        reason = "手指覆盖层：静止保持握拳，没有主动作峰值；遮罩不含腿"
        for item in (preparation, overlap, peak_order, ground):
            item.update({"pass": True, "applicable": False, "reason": reason})
    # 总结果必须包含角速度/抽搐检查，不能只在明细中报告失败却返回成功。
    gate_pass = all((item.get("pass", True) or not item.get("applicable", True))
                    for item in (angle, preparation, overlap, arm_intersection, weapon_body, hand_contact, grip, ground, cycle,
                                 correlation, peak_order, multi_axis, velocity, look_layer))
    return {
        "pass": gate_pass and effective_pass and torso_pass and all_body_pass,
        "animation": animation_id,
        "duration_s": sampler.duration,
        "loop": sampler.loop,
        "sample_hz": 60,
        "effective_motion": {"pass": effective_pass, "applicable": True,
                              "reason": effective_reason,
                              "count": len(active), "bones": sorted(active), "ranges": ranges,
                              "minimum": effective_minimum, "loop_baseline_exemption": sampler.loop},
        "torso_and_head": {"pass": torso_pass, "applicable": torso_applicable, "participating": torso,
                            "reason": torso_reason,
                            "loop_baseline_exemption": sampler.loop and animation_id in {"walk", "run", "meditate"}},
        "both_arms_and_legs": {"pass": all_body_pass, "applicable": full_body,
                                "reason": "跳跃、闪避、攀爬、游泳、骑乘、睡觉、鞘翅、穿戴、攻击/挖掘和双手格挡要求双臂双腿",
                                "legs": {side: any(bone in active for bone in (f"{side}_thigh", f"{side}_shin"))
                                         for side in ("r", "l")},
                                "required_for": sorted(FULL_BODY_IDS)},
        "preparation_follow_through": preparation,
        "overlap_and_offset": overlap,
        "arm_intersection": arm_intersection,
        "weapon_body": weapon_body,
        "hand_contact": hand_contact,
        "anti_forgery_correlation": correlation,
        "anti_forgery_peak_order": peak_order,
        "anti_forgery_multi_axis": multi_axis,
        "joint_angles": angle,
        "speed_and_twitch": velocity,
        "ground_and_center": ground,
        "grip_pose": grip,
        "cycle_seam": cycle,
        "look_layer": look_layer,
    }


def gate_label(item: dict[str, Any]) -> str:
    """把门禁的适用性和理由一起打印，避免把不适用误读为 SKIP/通过。"""
    applicable = item.get("applicable", True)
    status = "PASS" if item.get("pass", True) else "FAIL"
    if not applicable:
        return f"N/A({item.get('reason', '未提供理由')})"
    return f"{status}({item.get('reason', '适用')})"


def validate_item_states(animation_id: str, raw: dict[str, Any], duration: float) -> None:
    """索引 item_states 在资源边界校验一次：通道名、时间在剪辑内且严格递增、pull 和 open 在 [0, 1]、开关只取 0 / 1。"""
    states = raw["item_states"]
    if raw.get("hand") not in ("main", "off"):
        raise SystemExit(f"item_states 只能用于 hand 为 main / off 的动作: {animation_id}")
    if not isinstance(states, dict) or not states:
        raise SystemExit(f"item_states 必须是非空对象: {animation_id}")
    for channel, keys in states.items():
        if channel not in ITEM_STATE_CHANNELS:
            raise SystemExit(f"item_states 未知通道 {channel}（只认 {sorted(ITEM_STATE_CHANNELS)}）: {animation_id}")
        if not isinstance(keys, list) or not keys:
            raise SystemExit(f"item_states.{channel} 必须是非空 [[秒, 值], ...]: {animation_id}")
        previous = -1.0
        for key in keys:
            if (not isinstance(key, list) or len(key) != 2
                    or not all(type(v) in (int, float) and math.isfinite(v) for v in key)):
                raise SystemExit(f"item_states.{channel} 的键必须是 [秒, 值]: {animation_id}")
            time, value = float(key[0]), float(key[1])
            if time < 0 or not previous < time <= duration:
                raise SystemExit(f"item_states.{channel} 时间必须在剪辑内且严格递增（{time}）: {animation_id}")
            if channel in LINEAR_ITEM_STATE_CHANNELS and not 0 <= value <= 1:
                raise SystemExit(f"item_states.{channel} 必须在 [0, 1]（{value}）: {animation_id}")
            if channel not in LINEAR_ITEM_STATE_CHANNELS and value not in (0, 1):
                raise SystemExit(f"item_states.{channel} 只取 0 / 1（{value}）: {animation_id}")
            previous = time


def validate_item_rotation(animation_id: str, raw: dict[str, Any], duration: float, field: str = "item_rotation") -> None:
    """索引 item_rotation / item_offset 在资源边界校验一次：只用于 main / off，键见 validate_offset_keys。"""
    if raw.get("hand") not in ("main", "off"):
        raise SystemExit(f"{field} 只能用于 hand 为 main / off 的动作: {animation_id}")
    validate_offset_keys(animation_id, raw[field], duration, field)


def validate_fpv_offset(animation_id: str, groups: Any, duration: float) -> None:
    """索引 fpv_offset：arms、r_arm_turn、l_arm_turn、items、legs 至少写一组，每组的键同 item_offset；*_arm_turn 第三个数只能是 0。"""
    if not isinstance(groups, dict) or not groups or not set(groups) <= {"arms", "r_arm_turn", "l_arm_turn", "items", "legs"}:
        raise SystemExit(f"fpv_offset 必须是 arms / r_arm_turn / l_arm_turn / items / legs 的键表，至少写一组: {animation_id}")
    for name, keys in groups.items():
        validate_offset_keys(animation_id, keys, duration, f"fpv_offset.{name}")
        if name.endswith("_arm_turn") and any(key[1][2] != 0 for key in keys):
            raise SystemExit(f"fpv_offset.{name} 的键是 [往前抬, 往中线收, 0]: {animation_id}")


def validate_offset_keys(animation_id: str, keys: Any, duration: float, field: str) -> None:
    """非空 [[秒, [x, y, z]], ...]，时间在剪辑内且严格递增，分量为有限数。"""
    if not isinstance(keys, list) or not keys:
        raise SystemExit(f"{field} 必须是非空 [[秒, [x, y, z]], ...]: {animation_id}")
    finite = lambda value: type(value) in (int, float) and math.isfinite(value)
    previous = -1.0
    for key in keys:
        if (not isinstance(key, list) or len(key) != 2 or not finite(key[0]) or not isinstance(key[1], list)
                or len(key[1]) != 3 or not all(finite(value) for value in key[1])):
            raise SystemExit(f"{field} 的键必须是 [秒, [x, y, z]]: {animation_id}")
        time = float(key[0])
        if time < 0 or not previous < time <= duration:
            raise SystemExit(f"{field} 时间必须在剪辑内且严格递增（{time}）: {animation_id}")
        previous = time


def validate_aim_windows(animation_id: str, windows: Any, duration: float) -> None:
    """索引 aim_windows 校验：start < end、在剪辑内、按时间不重叠，模式只认 pitch / yaw。"""
    if not isinstance(windows, list) or not windows:
        raise SystemExit(f"aim_windows 必须是非空数组: {animation_id}")
    previous_end = 0.0
    for window in windows:
        if not isinstance(window, dict) or set(window) != {"start", "end", "mode"}:
            raise SystemExit(f"aim_windows 每段必须是 {{start, end, mode}}: {animation_id}")
        if not all(type(window[key]) in (int, float) and math.isfinite(window[key]) for key in ("start", "end")):
            raise SystemExit(f"aim_windows 时刻必须是有限数值: {animation_id}")
        start, end = float(window["start"]), float(window["end"])
        if not previous_end <= start < end <= duration:
            raise SystemExit(f"aim_windows 时段越界、倒序或重叠（{start}, {end}）: {animation_id}")
        if window["mode"] not in AIM_WINDOW_MODES:
            raise SystemExit(f"aim_windows 模式只认 {sorted(AIM_WINDOW_MODES)}: {animation_id}")
        previous_end = end


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("animation", nargs="+", help="动画 ID")
    parser.add_argument("--source", type=Path, default=bbmodel_store.CLASSIC, help="分组目录，或单个 .bbmodel")
    parser.add_argument("--slim", type=Path, default=Path("models/player_skeleton_slim.bbmodel"))
    parser.add_argument("--robed", type=Path,
                        help=f"村民骨架几何 .bbmodel；以 {ROBED_SUFFIX} 结尾的动画只在它上面量，不再量粗臂、细臂")
    parser.add_argument("--json-dir", type=Path, default=Path("src/main/resources/assets/kizuna_players_animation/animations"))
    parser.add_argument("--index", type=Path,
                        default=Path("src/main/resources/assets/kizuna_players_animation/player_anim_index.json"))
    parser.add_argument("--json", action="store_true", help="输出完整 JSON 报告")
    args = parser.parse_args()
    index = load_json(args.index)
    entries = {raw.get("id"): raw for raw in index.get("animations", [])}
    weapon_known = load_json(Path(__file__).with_name("weapon_body_known.json"))
    slip_known = {name: entry["px"] for name, entry in load_json(Path(__file__).with_name("foot_slip_known.json")).items()}
    impact_windows: dict[str, list[tuple[float, float]]] = {}
    phase_declarations: dict[str, Any] = {}
    index_extras: dict[str, dict[str, Any]] = {}
    for raw in index.get("animations", []):
        animation_id = raw.get("id")
        if "rig" in raw:
            # 非人形骨架（四足）的条目归 analyze_quadruped.py 查，窗口白名单也在那边。
            continue
        if "phases" in raw:
            phase_declarations[animation_id] = raw["phases"]
        if "unbalanced_windows" in raw:
            if not animation_id.startswith(UNBALANCED_WINDOW_PREFIXES):
                raise SystemExit(f"unbalanced_windows 只能用于 {UNBALANCED_WINDOW_PREFIXES}: {animation_id}")
            index_extras.setdefault(animation_id, {})["unbalanced_windows"] = raw["unbalanced_windows"]
        if "burst_windows" in raw:
            windows = raw["burst_windows"]
            if not animation_id.startswith(BURST_WINDOW_PREFIXES):
                raise SystemExit(f"burst_windows 只能用于 {BURST_WINDOW_PREFIXES}: {animation_id}")
            # 每段动作只开放一个爆发窗口，时长上限在资源边界校验一次。
            if not isinstance(windows, list) or len(windows) != 1 or len(windows[0]) != 2:
                raise SystemExit(f"burst_windows 必须是只含一段的 [[开始, 结束]]: {animation_id}")
            start, end = map(float, windows[0])
            if not 0 <= start < end or end - start > MAX_BURST_WINDOW_S + 1e-9:
                raise SystemExit(f"burst_windows 时长必须在 (0, {MAX_BURST_WINDOW_S}] s 内: {animation_id}")
            index_extras.setdefault(animation_id, {})["burst_windows"] = windows
        if "hand_contact_windows" in raw:
            # 相触窗口只加要求、不放宽，不设白名单；格式在资源边界校验一次。
            windows = raw["hand_contact_windows"]
            if not isinstance(windows, list) or not windows or any(
                    not isinstance(window, list) or len(window) != 2 or not 0 <= float(window[0]) < float(window[1])
                    for window in windows):
                raise SystemExit(f"hand_contact_windows 必须是 [[开始, 结束], ...] 且开始 < 结束: {animation_id}")
            index_extras.setdefault(animation_id, {})["hand_contact_windows"] = windows
        if "reaction" in raw:
            if raw["reaction"] != "hit" or not animation_id.removesuffix("_off").endswith("_hit"):
                raise SystemExit(f"reaction 只能为 hit，且只用于 *_hit 动作: {animation_id}")
            index_extras.setdefault(animation_id, {})["reaction"] = "hit"
        if "impact_window" not in raw:
            continue
        values = raw["impact_window"]
        if animation_id not in IMPACT_WINDOW_IDS:
            raise SystemExit(f"impact_window 只能用于 {sorted(IMPACT_WINDOW_IDS)}: {animation_id}")
        # 单段写 [开始, 结束]，多段写 [[开始, 结束], ...]；多段按时间先后、互不重叠。
        segments = values if isinstance(values, list) and values and all(isinstance(item, list) for item in values) else [values]
        if not all(isinstance(item, list) and len(item) == 2 for item in segments):
            raise SystemExit(f"impact_window 必须为 [start,end] 或 [[start,end], ...]: {animation_id}")
        windows = [(float(start), float(end)) for start, end in segments]
        if any(start >= end for start, end in windows) or any(left[1] > right[0] for left, right in zip(windows, windows[1:])):
            raise SystemExit(f"impact_window 各段必须开始早于结束、按时间先后且互不重叠: {animation_id}")
        impact_windows[animation_id] = windows
    robed_ids = [animation_id for animation_id in args.animation if animation_id.endswith(ROBED_SUFFIX)]
    if robed_ids and args.robed is None:
        raise SystemExit(f"{', '.join(robed_ids)} 是村民骨架版，需要 --robed 指定几何")
    geometries = [("classic", args.source), ("slim", args.slim)]
    if robed_ids:
        geometries.append(("robed", args.robed))
    reports = []
    for label, model_path in geometries:
        # 村民骨架版只量村民几何，玩家版只量粗臂、细臂。
        selected = [animation_id for animation_id in args.animation
                    if animation_id.endswith(ROBED_SUFFIX) == (label == "robed")]
        if not selected:
            continue
        model = SkeletonModel(load_json(model_path))
        for animation_id in selected:
            path = args.json_dir / f"{animation_id}.animation.json"
            document = load_json(path)
            raw_entry = entries.get(animation_id, {})
            duration = float(next(iter(document["animations"].values()))["animation_length"])
            if "item_states" in raw_entry:
                validate_item_states(animation_id, raw_entry, duration)
            if "item_rotation" in raw_entry:
                validate_item_rotation(animation_id, raw_entry, duration)
            if "item_offset" in raw_entry:
                validate_item_rotation(animation_id, raw_entry, duration, "item_offset")
            if "fpv_offset" in raw_entry:
                validate_fpv_offset(animation_id, raw_entry["fpv_offset"], duration)
            if "aim_windows" in raw_entry:
                validate_aim_windows(animation_id, raw_entry["aim_windows"], duration)
            if animation_id in phase_declarations:
                # 阶段属于索引契约，临时注入采样文档供门禁使用；不改写资源文件。
                for animation in document.get("animations", {}).values():
                    animation["phases"] = phase_declarations[animation_id]
            for animation in document.get("animations", {}).values():
                animation.update(index_extras.get(animation_id, {}))
                # 挂点旋转与骨骼旋转一起进角速度、角加加速度检查。
                attach_item_rotation(animation, raw_entry)
            key = next(name for name in document["animations"] if name.rsplit(".", 1)[-1] == animation_id)
            item = report(AnimationSampler(model, document, key), impact_windows.get(animation_id),
                          weapon_known.get(animation_id), slip_known.get(animation_id))
            item["model"] = label
            reports.append(item)
    failed = [f"{item['animation']}[{item['model']}]" for item in reports if not item["pass"]]
    if args.json:
        print(json.dumps(reports, ensure_ascii=False, indent=2))
    else:
        for item in reports:
            print(f"{item['animation']}[{item['model']}]: active={item['effective_motion']['count']} "
                  f"effective={gate_label(item['effective_motion'])} "
                  f"torso={gate_label(item['torso_and_head'])} "
                  f"full_body={gate_label(item['both_arms_and_legs'])} "
                  f"angles={gate_label(item['joint_angles'])} "
                  f"speed={item['speed_and_twitch']['max_speed_deg_s']:.1f}°/s "
                  f"jerk={item['speed_and_twitch']['max_jerk_deg_s3']:.1f}°/s³ "
                  f"speed_gate={gate_label(item['speed_and_twitch'])} "
                  f"pre={gate_label(item['preparation_follow_through'])} "
                  f"overlap={gate_label(item['overlap_and_offset'])} "
                  f"arm_intersection={gate_label(item['arm_intersection'])} "
                  f"weapon_body={gate_label(item['weapon_body'])} "
                  f"hand_contact={gate_label(item['hand_contact'])} "
                  f"correlation={gate_label(item['anti_forgery_correlation'])} "
                  f"peak_order={gate_label(item['anti_forgery_peak_order'])} "
                  f"multi_axis={gate_label(item['anti_forgery_multi_axis'])} "
                  f"grip={gate_label(item['grip_pose'])} "
                  f"ground={gate_label(item['ground_and_center'])} "
                  f"seam={gate_label(item['cycle_seam'])} look={gate_label(item['look_layer'])} "
                  f"overall={'PASS' if item['pass'] else 'FAIL'}")
    if failed:
        print(f"门禁失败: {', '.join(failed)}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
