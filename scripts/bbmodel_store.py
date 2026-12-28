#!/usr/bin/env python3
"""classic 模型的动画按组分在几个 .bbmodel 里，这里负责读回成一整份、按名字写回各组，并检查它们。

为什么分：一个文件装全部动画会超过 GitHub 单文件 100 MB 的上限。每个分组文件都带完整的骨架、几何和贴图，
单独用 Blockbench 打开就能编辑那一组动画。动画进哪个文件只看名字，见 GROUPS。

文件写法（dumps）：两格缩进的 JSON，只有关键帧一帧写成一行。一帧一行比全部展开小一半多，按行对比仍然能看出改了哪一帧。
Blockbench 存出来的写法不一样，存完跑一次 `bbmodel_store.py normalize` 改回本仓写法。
"""

from __future__ import annotations

import argparse
import json
from pathlib import Path
import sys
from typing import Any, Iterator


CLASSIC = Path("models/player_skeleton_classic")
PREFIX = "animation.kizuna_players_animation.player."
# 从上往下第一个对上前缀的算；都对不上的进 BASE。加新模组的动画就在这里加一行。
GROUPS: tuple[tuple[str, tuple[str, ...]], ...] = (
    ("batch_a", ("changbing_chuo_huagan", "changbing_chuo_huagan_off", "changbing_chuo_tabu", "changbing_chuo_tabu_off", "changbing_chuo_huidian", "changbing_chuo_huidian_off", "changbing_chuo_dianxi", "changbing_chuo_dianxi_off", "changbing_tiao_shudun", "changbing_tiao_shudun_off", "changbing_chuo_suohou", "changbing_chuo_suohou_off", "changbing_huishen_chema", "changbing_huishen_chema_off", "changbing_sao_tiedi", "changbing_sao_tiedi_off", "changbing_lun", "changbing_lun_off", "dao_pumo_beipai", "dao_pumo_beipai_off", "dao_xiepi_yaza", "dao_xiepi_yaza_off", "dao_tiedi_huansao", "dao_tiedi_huansao_off", "dao_cebai_jiehou", "dao_cebai_jiehou_off", "dao_puliao_kangzhuang", "dao_puliao_kangzhuang_off", "dao_dinghuan", "dao_dinghuan_off", "quanjiao_zhiquan_daofu", "quanjiao_zhiquan_daofu_off", "quanjiao_zhiquan_chonghe", "quanjiao_zhiquan_chonghe_off", "quanjiao_baiquan_hengbai", "quanjiao_baiquan_hengbai_off", "inner_tuimo", "inner_dangang", "inner_chenzhuang", "quanjiao_dian_zuanye", "quanjiao_dian_zuanye_off", "inner_jishi", "inner_tahui", "inner_bengyan", "dao_houliao_dicao", "dao_houliao_dicao_off", "dao_pumo_fanmo", "dao_pumo_fanmo_off", "dao_puliao_tiaohou", "dao_puliao_tiaohou_off",)),
    # 第二批功法（第 30–36 部）的拳掌指爪；batch_a 再往里加会超过 50 MB，合并时过不了大文件那道门。
    ("batch_b", ("quanjiao_tuizhang_tiexiong", "quanjiao_tuizhang_tiexiong_off", "quanjiao_tuizhang_shuangan", "quanjiao_tuizhang_shuangan_off", "quanjiao_pizhang_pailei", "quanjiao_pizhang_pailei_off", "quanjiao_tuizhang_fanan", "quanjiao_tuizhang_fanan_off", "quanjiao_tuizhang_hezhang", "quanjiao_tuizhang_hezhang_off", "quanjiao_baiquan_sanzhuang", "quanjiao_baiquan_sanzhuang_off", "quanjiao_dian_dianjian", "quanjiao_dian_dianjian_off", "quanjiao_dian_chuoxi", "quanjiao_dian_chuoxi_off", "quanjiao_dian_shuanglian", "quanjiao_dian_shuanglian_off", "quanjiao_dian_jiebei", "quanjiao_dian_jiebei_off", "quanjiao_dian_yuesuo", "quanjiao_dian_yuesuo_off", "quanjiao_zhua_fumian", "quanjiao_zhua_fumian_off", "quanjiao_zhua_yangshou", "quanjiao_zhua_yangshou_off", "quanjiao_zhua_hekou", "quanjiao_zhua_hekou_off", "quanjiao_zhua_raowan", "quanjiao_zhua_raowan_off", "quanjiao_baiquan_luannao", "quanjiao_baiquan_luannao_off", "quanjiao_zhua_chenjian", "quanjiao_zhua_chenjian_off", "quanjiao_zhua_ningwan", "quanjiao_zhua_ningwan_off", "quanjiao_zhua_jiuling", "quanjiao_zhua_jiuling_off", "quanjiao_dian_ningzhi", "quanjiao_dian_ningzhi_off", "quanjiao_dian_tanzhi", "quanjiao_dian_tanzhi_off", "quanjiao_tuizhang_fubing", "quanjiao_tuizhang_fubing_off", "quanjiao_dian_xunbi", "quanjiao_dian_xunbi_off", "quanjiao_dian_ningqi", "quanjiao_dian_ningqi_off", "quanjiao_dian_shanbei", "quanjiao_dian_shanbei_off", "quanjiao_dian_kouding", "quanjiao_dian_kouding_off", "quanjiao_zhua_banzhua", "quanjiao_zhua_banzhua_off", "quanjiao_zhua_guadi", "quanjiao_zhua_guadi_off", "quanjiao_dian_chuxiu", "quanjiao_dian_chuxiu_off")),
    # 长兵器左键送远（枪、棍、长柄斧，只给玩家播）；要排在 combat 和 BASE 前面。
    ("long_reach", ("spear_lunge", "attack_staff", "attack_longaxe")),
    # 棍族（第 37–40 部）。
    ("staff", ("gun_",)),
    ("long_weapon", ("changbing_",)),
    ("taiji", ("taiji_",)),
    ("undead", ("undead_",)),
    ("golem", ("golem_",)),
    ("piglin_gold", ("swallow_gold", "gold_cast")),
    ("yunxi", ("yunxi_",)),
    ("piglin_sword", ("piglin_sword_",)),
    # 往上练第一轮：被动让身、铲过坎、单手挂、看香头，坑边来的人、宿敌、宝物有主的手势；要排在 passer、move、npc_poses 前面。
    ("progress_a", ("slip_", "move_slide_hop", "move_ledge_hang_one", "idle_incense_gaze", "gesture_passer_seeker_", "gesture_passer_nemesis_",
                    "player_filch_", "gesture_treasure_")),
    # 走镖（0.1.2）：逐个列名；要排在 passer（劫匪两段名字带 passer）、baiwei、npc_gestures、npc_poses 前面，gesture_steward_、gesture_escort_、idle_ 那几组还有别人的。
    ("escort", ("idle_client_hug_crate", "gesture_steward_assign_crate", "gesture_keeper_check_seal",
                "gesture_client_entrust", "gesture_client_refused", "player_present_crate",
                "player_set_down_crate", "gesture_passer_robber_seize_crate", "gesture_steward_no_work",
                "gesture_steward_take_payment", "gesture_steward_name_price", "gesture_steward_know_token",
                "gesture_steward_enrol", "gesture_steward_strike_name", "gesture_keeper_pay_carrier",
                "gesture_passer_robber_eye_cargo", "gesture_escort_cold_look", "player_sign_roll")),
    # 0.1.2 路过的江湖人（收旧货的、带伤赶路的、劫道的、逃的追的）的活计和手势；要排在 npc_poses 前面，不然 idle_passer_ 归到那一组。
    ("passer", ("idle_passer_", "gesture_passer_")),
    # 名声访客三位（挑战者、赏金客、慕名行商）的活计和手势；要排在 npc_poses 前面，不然 idle_fame_ 归到那一组。
    ("fame_visitors", ("idle_fame_", "gesture_fame_")),
    # 镇场之宝（0.1.2）：玩家拔惊蛰，守霜信的人；要排在 npc_poses 前面，不然 idle_frost_keeper_ 归到那一组。
    ("relic", ("player_thunder_", "idle_frost_keeper_", "gesture_frost_keeper_")),
    # 弩和猎弓（0.1.2）：手弩、十矢连弩、猎弓，主手和 _off。
    ("crossbow", ("hand_crossbow_", "repeating_crossbow_", "hunting_bow_")),
    # 出身支线前半十五位的活计和手势；逐人列名，要排在 npc_poses、npc_gestures 和泛用的 branch 组前面。
    ("branch_a1", ("idle_branch_bell_headman", "gesture_branch_bell_headman", "idle_branch_feast_cook", "gesture_branch_feast_cook",
                  "idle_branch_porter_head", "gesture_branch_porter_head", "idle_branch_mule_driver", "gesture_branch_mule_driver",
                  "idle_branch_bacon_boy", "gesture_branch_bacon_boy", "idle_branch_joiner", "gesture_branch_joiner",
                  "idle_branch_tofu_girl", "gesture_branch_tofu_girl", "idle_branch_coffin_debtor", "gesture_branch_coffin_debtor")),
    ("branch_a2", ("idle_branch_pork_creditor", "gesture_branch_pork_creditor", "idle_branch_manual_sister", "gesture_branch_manual_sister",
                  "idle_branch_manual_brother", "gesture_branch_manual_brother", "idle_branch_survey_clerk", "gesture_branch_survey_clerk",
                  "idle_branch_rope_boy", "gesture_branch_rope_boy", "idle_branch_wine_keeper", "gesture_branch_wine_keeper",
                  "idle_branch_star_seeker", "gesture_branch_star_seeker")),
    # 白苇馆拜师（0.1.2）：关泊声、执事的手势和看练剑，玩家递帖行礼。要排在 npc_poses、npc_gestures 前面；
    # 渡口线的 gesture_guan_bosheng_ 仍归 npc_gestures，所以关泊声这几段逐个列名。
    ("baiwei", ("idle_guan_watch", "gesture_guan_accept_card", "gesture_guan_decline_card", "gesture_guan_approve",
                "gesture_guan_correct_", "gesture_guan_receive_blade", "gesture_guan_slow_palm", "gesture_guan_give_copy",
                "gesture_guan_hang_plate", "gesture_guan_farewell_pupil", "gesture_steward_", "pupil_")),
    # 出身支线后半（0.1.2，孤星 L2–L6、重生 R2–R5）各人的活计和手势；要排在 npc_poses、npc_gestures 前面。
    *((f"branch_b{number}", tuple(f"{kind}_branch_{who}" for who in people for kind in ("idle", "gesture"))) for number, people in enumerate((
        ("roof_thief", "escort_mother", "mill_owner"), ("sick_child_mother", "false_star", "mule_captain"),
        ("caravan_cook", "mule_boy", "caravan_timekeeper"), ("cliff_guide", "young_escort", "lame_healer"),
        ("unsworn_brother", "tip_buyer", "inn_clerk"), ("village_spokesman", "boat_sister", "thin_boxer")), 1)),
    # 比武围观：圈外看热闹的街坊（玩家版和 _robed）；要排在 npc_poses 前面，不然 idle_onlook_ 归到那一组。
    ("onlook", ("idle_onlook_", "gesture_onlook_")),
    # 陈恪（守墓人线的剑客）的专属手势和抱剑等人；要排在 npc_poses 前面，不然 idle_chenke_ 归到那一组。
    ("chenke", ("idle_chenke_", "gesture_chenke_")),
    # 昧妄（贡献者 NPC）的专属手势跟他的火边坐放一起；只认自己的前缀，别抢 npc_gestures 的。
    # 剧情 NPC 和路人挨打的反应（惊慌、求饶、护物求饶、拔兵器、空手还手；0.1.2 G 线）。
    ("npc_react", ("gesture_react_",)),
    # 江湖往来（搭话）：没名没姓的 NPC 公共「交谈」手势，和玩家自己的打招呼、告辞（0.1.2）。
    ("social", ("gesture_social_", "social_")),
    # 日常公用：放下、拾取、递、接，谁都能播（玩家版和 _robed）。
    ("common", ("gesture_common_",)),
    # 求签：神龛前上香、摇签筒（0.1.2，玩家专用）。
    ("lots", ("lots_",)),
    # 移动（0.1.2 一档）：滑铲贴地、攀沿扒沿，位移由程序给。
    ("move", ("move_",)),
    # 剧情人物的活计（0.1.2）：失主、山贼、走火的修士、寻仇少年、传功弟子、黑店店家、柴房旅人、角落的客人；要排在 npc_poses 前面。
    ("folk", ("idle_cartowner_", "idle_bandit_", "idle_frantic_", "idle_avenger_",
              "idle_disciple_", "idle_innkeeper_", "idle_traveler_", "idle_guest_")),
    # 江湖榜五位席主和渡口账房的活计（0.1.2）；要排在 npc_poses 前面。
    ("masters", ("idle_he_", "idle_ye_", "idle_guan_palm_post", "idle_jiang_", "idle_fei_", "idle_clerk_")),
    # 车船器械（0.1.2 一档）：竹筏、渔船、床弩，人位由车船附属给。
    ("vehicle", ("vehicle_",)),
    # 铁匠磨刀、回炉的活计和手势；要排在 npc_poses 前面，不然 idle_smith_ 归到那一组。
    ("smith", ("idle_smith_", "gesture_smith_")),
    # 揭榜：逃犯和差人的手势、活计，玩家揭榜文、比对、交信物；要排在 npc_poses 前面，不然 idle_fugitive_ 归到那一组。
    ("bounty", ("idle_fugitive_", "gesture_fugitive_", "gesture_runner_", "player_take_notice", "player_compare_notice",
                "player_present_proof",
                "idle_outlaw_", "gesture_outlaw_", "idle_grave_robber_", "gesture_grave_robber_")),  # 末四个是揭榜第二步：大头目、盗墓贼
    # 神兵三个人物：山寨大头目四式和应战、认输，费听潮解剑、交剑，寒玉洞练功的人三掌；要排在 npc_gestures 前面，
    # 费听潮赠卷的 gesture_fei_tingchao_scroll 仍归那一组，所以他这两段写全名。
    ("divine_npc", ("ember_chop", "ember_sweep", "ember_spin", "ember_upcut", "ice_sit_", "gesture_fort_chief_",
                    "gesture_fei_tingchao_lay_sword", "gesture_fei_tingchao_yield_sword")),
    # 往上练第一轮：水宫、饿匣和冷蜡函、养气葫芦、踏江残页、铁匠后堂、埋匣；idle_river_ 要排在 npc_poses 前面。
    ("treasure", ("river_", "idle_river_", "player_hungry_box_", "player_wax_case_", "player_qi_", "player_casket_", "player_sluice_", "player_wade_", "player_pack_",
                  "player_cache_", "gesture_backroom_", "gesture_cache_")),
    # 埋人立碑：玩家动土（起手、循环、收手）、收遗物、立牌；亲友作揖道谢、接过遗物、质问。
    ("burial", ("player_burial_", "gesture_burial_")),
    ("npc_poses", ("campfire_", "idle_", "gesture_meiwang_", "gesture_seer_",
                   # 子夜鬼市四个摊主的手势，跟各自的活计放一起。
                   "gesture_sleeve_pinch", "gesture_spine_tap", "gesture_sigh_count", "gesture_condition")),
    # 生人平和待机（垂手站、五种站姿、抬拳放拳）和剧情生人的手势；手势按人物、场景前缀列，别的窗口的手势各进各的组。
    ("npc_calm", ("calm_",)),
    ("npc_gestures", ("gesture_talk_", "gesture_rumor_", "gesture_peddler_", "gesture_grave_friend_",
                      "gesture_fate_teller_", "gesture_escort_", "gesture_ring_patron_", "gesture_bequest_",
                      "gesture_frantic_fellow_", "gesture_guan_bosheng_", "gesture_jiang_zhaoyan_",
                      "gesture_ye_tingjiang_", "gesture_fei_tingchao_")),
    # 剧情路上的拦路头目（灾厄村民，播 _robed）和 Villager-Fist 拳师的专属手势。
    ("npc_story", ("gesture_road_scout_", "gesture_baleful_stray_", "gesture_fist_master_")),
    # 路人窃窃私语：说、听、偷看、散开（玩家版和 _robed）。
    ("whispers", ("gesture_whisper_",)),
    ("villager", ("villager_",)),
    ("quanjiao", ("quanjiao_",)),
    ("witch", ("witch_",)),
    ("herb_knife", ("herb_knife_",)),
    ("medical", ("medical_", "medicine_", "eat_robed", "drink_robed")),
    ("evoker", ("evoker_",)),
    ("weijian", ("wj_",)),
    ("inner", ("inner_",)),
    ("heavy", ("chui_",)),
    ("blade", ("dao_",)),
    ("xunxi", ("xunxi_",)),
    ("wayfarer", ("wayfarer_",)),
    ("door_breaker", ("door_breaker_",)),
    ("qinggong", ("qinggong_",)),
    ("peddler", ("peddler_",)),
    ("restraint", ("restraint_",)),
    ("scabbard", ("grave_scabbard_", "whetstone_")),
    ("accessory_draw", ("draw_",)),
    # 暗器：袖箭、梅花镖、铁莲子、飞蝗石（玩家由武器附属按 ID 直接播）。
    ("hidden_weapon", ("sleeve_arrow_", "plum_dart_", "iron_lotus_", "locust_stone_")),
    # 复用普查修复：唤魔者、幻术师施法与卫道士举斧，陈恪守架三段，商人递货（各自一组）。
    ("illager", ("illager_",)),
    # 骷髅、流浪者自己的拉弓（只作上身层，PA-Mobs 自动层播）。
    ("skeleton", ("skeleton_",)),
    ("rival", ("rival_",)),
    ("merchant", ("merchant_",)),
    # 练身卷两门（举石锁、铁砂掌）的起势循环和收势。
    ("training", ("stone_lock_", "sand_palm_", "water_bucket_", "frog_jump", "step_up", "high_knee_breath")),
    # 溯息诀起式（运功开关），不进 combat 的 technique_ 前缀组。
    ("suxi", ("suxi_",)),
    # 真炁功法：一套几式连成一条剪辑（苇间五剑、重脊四刀），整套转身动 root。
    ("zhenqi", ("weijian_zhenqi_", "saber_zhenqi_", "ferry_zhenqi_", "gate_zhenqi_", "through_zhenqi_",
                "hammer_zhenqi_", "seal_zhenqi_", "venom_zhenqi_", "legwork_zhenqi_")),
    # 神兵待机（0.1.2）：把玩、有灵、练功。
    ("weaponidle", ("weaponidle_",)),
    # 鞘（0.1.2）：四只鞘各自的拔、收，腰上共用的系鞘、解鞘。
    ("sheath", ("iron_hoop_sheath_", "falling_star_sheath_", "baleful_star_sheath_", "tide_bone_sheath_", "hip_sheath_",
                "flowing_ember_yi_sheath_", "frost_letter_sheath_", "waking_thunder_sheath_", "spring_mirror_sheath_", "cold_halberd_sheath_", "heat_halberd_sheath_")),
    # 藤牌（0.1.2）：举起、举稳、挡一下、放下。长牌另立一组，不进这里。
    ("shield", ("rattan_shield_",)),
    # 炼丹工序（掀盖、投药、掐诀控火、封炉、开炉取丹、出丹渣），玩家站在火盆上的一阶丹炉前。
    ("alchemy", ("alchemy_",)),
    # 战斗架势变体（各种徒手架子、各类兵器和杂物的站姿）；要排在 combat 前面，不然 stance_ 归到那一组。
    ("stance_unarmed", ("stance_unarmed_",)),
    ("stance_blade", ("stance_sword_", "stance_saber_", "stance_heavy_", "stance_dual_", "stance_dagger_", "stance_shield_")),
    ("stance_long", ("stance_spear_", "stance_staff_", "stance_bow_", "stance_crossbow_")),
    ("stance_misc", ("stance_fan_", "stance_whip_", "stance_dart_", "stance_prop_")),
    ("combat", ("stance_", "dodge_", "block_one_hand", "block_two_hand", "guard_arms", "guard_weapon",
                "technique_", "status_")),
)
BASE = "base"
ORDER = (BASE,) + tuple(name for name, _ in GROUPS)
# GitHub 拒收超过 100 MB 的文件；到 90 MB 就报，留出加动画的余地。
MAX_BYTES = 90_000_000


def group_of(animation_name: str) -> str:
    """动画（完整键）归哪一组。"""
    if not animation_name.startswith(PREFIX):
        raise ValueError(f"动画名不是 {PREFIX}<id>：{animation_name}")
    identifier = animation_name[len(PREFIX):]
    for group, prefixes in GROUPS:
        if identifier.startswith(prefixes):
            return group
    return BASE


def group_path(directory: Path, group: str) -> Path:
    return directory / f"{group}.bbmodel"


def dumps(document: Any) -> str:
    """本仓的 .bbmodel 写法。"""
    return "".join(_write(document, 0, None)) + "\n"


def _write(value: Any, depth: int, key: str | None) -> Iterator[str]:
    # 和 json.dumps(indent=2, ensure_ascii=False) 一样展开，只有 keyframes 数组里的每一帧压成一行。
    inner = "  " * (depth + 1)
    outer = "  " * depth
    if isinstance(value, dict) and value:
        yield "{\n"
        last = len(value) - 1
        for position, (name, item) in enumerate(value.items()):
            yield f"{inner}{json.dumps(name, ensure_ascii=False)}: "
            yield from _write(item, depth + 1, name)
            yield "\n" if position == last else ",\n"
        yield outer + "}"
    elif isinstance(value, list) and value:
        yield "[\n"
        last = len(value) - 1
        for position, item in enumerate(value):
            yield inner
            if key == "keyframes":
                yield json.dumps(item, ensure_ascii=False, separators=(",", ":"))
            else:
                yield from _write(item, depth + 1, None)
            yield "\n" if position == last else ",\n"
        yield outer + "]"
    else:
        yield json.dumps(value, ensure_ascii=False)


def static_of(document: dict[str, Any]) -> dict[str, Any]:
    """动画以外的部分：骨架、几何、贴图。各组必须一样。"""
    return {key: value for key, value in document.items() if key != "animations"}


def load_model(source: Path) -> dict[str, Any]:
    """读成一整份模型文档。source 是分组目录时把各组的动画接起来；是单个 .bbmodel 时原样读。"""
    if not source.is_dir():
        return json.loads(source.read_text(encoding="utf-8"))
    files = _group_files(source)
    static: dict[str, Any] | None = None
    animations: list[dict[str, Any]] = []
    seen: dict[str, str] = {}
    for group, path in files:
        document = json.loads(path.read_text(encoding="utf-8"))
        if static is None:
            static = static_of(document)
        elif static_of(document) != static:
            raise ValueError(f"{path} 的骨架、几何或贴图和 {files[0][1]} 不一样")
        for animation in document.get("animations", []):
            name = animation.get("name")
            if not isinstance(name, str):
                raise ValueError(f"{path} 里有动画缺少 name")
            if name in seen:
                raise ValueError(f"动画 {name} 同时在 {seen[name]} 和 {group} 两组里")
            if group_of(name) != group:
                raise ValueError(f"动画 {name} 按名字该在 {group_of(name)} 组，现在在 {path}")
            seen[name] = group
            animations.append(animation)
    return {**static, "animations": animations}


def _group_files(directory: Path) -> list[tuple[str, Path]]:
    # 按 ORDER 的次序列出存在的分组文件；目录里不认识的 .bbmodel 报错，免得动画放错地方没人读。
    known = [(group, group_path(directory, group)) for group in ORDER]
    unknown = sorted(set(directory.glob("*.bbmodel")) - {path for _, path in known})
    if unknown:
        raise ValueError(f"{directory} 里有不认识的分组文件：{', '.join(path.name for path in unknown)}")
    files = [(group, path) for group, path in known if path.exists()]
    if not files:
        raise ValueError(f"{directory} 里没有分组文件")
    return files


def save_model(directory: Path, document: dict[str, Any]) -> list[Path]:
    """把一整份模型文档按名字分回各组，只重写内容变了的文件。返回重写了的文件。"""
    static = static_of(document)
    grouped: dict[str, list[dict[str, Any]]] = {group: [] for group in ORDER}
    names: set[str] = set()
    for animation in document.get("animations", []):
        name = animation["name"]
        if name in names:
            raise ValueError(f"重复动画名: {name}")
        names.add(name)
        grouped[group_of(name)].append(animation)
    directory.mkdir(parents=True, exist_ok=True)
    written = []
    for group in ORDER:
        path = group_path(directory, group)
        if not grouped[group]:
            if path.exists():
                raise ValueError(f"{group} 组的动画全没了；要删这个分组请手动删 {path}")
            continue
        text = dumps({**static, "animations": grouped[group]})
        if not path.exists() or path.read_text(encoding="utf-8") != text:
            path.write_text(text, encoding="utf-8")
            written.append(path)
    return written


def upsert(directory: Path, animations: list[dict[str, Any]]) -> list[Path]:
    """同名的替换、没有的追加到它那一组的末尾。"""
    document = load_model(directory)
    positions = {animation["name"]: index for index, animation in enumerate(document["animations"])}
    for animation in animations:
        name = animation["name"]
        if name in positions:
            document["animations"][positions[name]] = animation
        else:
            positions[name] = len(document["animations"])
            document["animations"].append(animation)
    return save_model(directory, document)


def check(directory: Path) -> list[str]:
    """分组文件的毛病：写法不是本仓写法、太大。骨架不一致、放错组、重名由 load_model 直接报错。"""
    load_model(directory)
    errors = []
    for _, path in _group_files(directory):
        text = path.read_text(encoding="utf-8")
        if dumps(json.loads(text)) != text:
            errors.append(f"{path} 不是本仓写法，跑 scripts/bbmodel_store.py normalize")
        size = path.stat().st_size
        if size > MAX_BYTES:
            errors.append(f"{path} 有 {size / 1e6:.1f} MB，超过 {MAX_BYTES / 1e6:.0f} MB；把里面的动画再分一组（GROUPS）")
    return errors


def adopt(directory: Path, source: Path) -> list[Path]:
    """把一个单独的 .bbmodel 里的动画收进分组：骨架、几何必须和分组里的一样；分组目录还空着时以它为准。"""
    document = json.loads(source.read_text(encoding="utf-8"))
    if not directory.is_dir() or not any(directory.glob("*.bbmodel")):
        return save_model(directory, document)
    if static_of(document) != static_of(load_model(directory)):
        raise ValueError(f"{source} 的骨架、几何或贴图和分组里的不一样")
    return upsert(directory, document.get("animations", []))


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--directory", type=Path, default=CLASSIC)
    commands = parser.add_subparsers(dest="command", required=True)
    commands.add_parser("list", help="列出各组的文件大小和动画数")
    commands.add_parser("check", help="检查写法和大小")
    commands.add_parser("normalize", help="把各组改回本仓写法（Blockbench 存过以后用）")
    adopting = commands.add_parser("adopt", help="把一个单独的 .bbmodel 里的动画按名字收进各组")
    adopting.add_argument("source", type=Path)
    args = parser.parse_args()
    if args.command == "list":
        for group, path in _group_files(args.directory):
            count = len(json.loads(path.read_text(encoding="utf-8")).get("animations", []))
            print(f"{group:14s} {path.stat().st_size / 1e6:7.2f} MB  {count:3d} 段  {path}")
        return 0
    if args.command == "check":
        errors = check(args.directory)
        for error in errors:
            print(f"- {error}")
        if not errors:
            print(f"分组文件检查通过: {len(_group_files(args.directory))} 个")
        return 1 if errors else 0
    if args.command == "normalize":
        written = save_model(args.directory, load_model(args.directory))
    else:
        written = adopt(args.directory, args.source)
    for path in written:
        print(f"写入 {path}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
