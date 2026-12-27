package dev.kizuna.playeranimation.animation;

/**
 * 已交付的玩家动作目录。原版状态由运行时观察器选择；没有原版触发语义的动作仍通过该目录提供显式接口。
 */
public enum PlayerAnimationAction {
    /** 潜行静止操作时的支撑姿态；结束操作或移动时显式停止。 */
    CROUCH_WORK("crouch_work"),
    /** 静止潜行的低重心呼吸循环；与潜行行走、潜行操作支撑三选一，状态结束时显式停止。 */
    SNEAK("sneak"),
    /** 潜行行走循环；停步、松开潜行或离地时显式停止。 */
    SNEAK_WALK("sneak_walk"),
    /** 骑乘、睡眠、鞘翅滑翔是原版状态循环，状态结束时显式停止。 */
    RIDE("ride"),
    SLEEP("sleep"),
    ELYTRA("elytra"),
    /** 攀爬按累计竖直位移 scrub 循环资源，离开可攀爬方块或着地时停止。 */
    CLIMB("climb"),
    /** 游泳按原版肢体速度累计相位 scrub 循环资源，离开水中泳姿时停止。 */
    SWIM("swim"),
    /** 跳跃是一段 0.90 秒剪辑，调度通过竖直速度 scrub。 */
    JUMP("jump", 18),
    ATTACK_MAIN("attack_main", 10),
    ATTACK_OFF("attack_off", 10),
    MINE_MAIN("mine_main", 10),
    MINE_OFF("mine_off", 10),
    SPYGLASS("spyglass", 47),
    SPYGLASS_OFF("spyglass_off", 47),
    TOOT_HORN("toot_horn", 52),
    TOOT_HORN_OFF("toot_horn_off", 52),
    CROSSBOW_CHARGE("crossbow_charge", 25),
    CROSSBOW_CHARGE_OFF("crossbow_charge_off", 25),
    CROSSBOW_HOLD("crossbow_hold", 8),
    CROSSBOW_HOLD_OFF("crossbow_hold_off", 8),
    BRUSH("brush", 19),
    BRUSH_OFF("brush_off", 19),
    /** 进食与饮用按已使用 tick 取样，使用结束时由调度停止。 */
    EAT("eat"),
    EAT_OFF("eat_off"),
    DRINK("drink"),
    DRINK_OFF("drink_off"),
    /** 持盾格挡按已使用 tick 取样，0.25 秒（5 tick）举盾到位，松手时由调度停止。 */
    BLOCK_SHIELD("block_shield"),
    BLOCK_SHIELD_OFF("block_shield_off"),
    /** 拉弓按原版拉弓进度取样，松手发射后由调度推进撒放尾段再停止。 */
    BOW_DRAW("bow_draw"),
    BOW_DRAW_OFF("bow_draw_off"),
    /** 三叉戟蓄力 10 tick 后引到位，投掷后由调度推进跟随段再停止。 */
    TRIDENT_CHARGE("trident_charge"),
    TRIDENT_CHARGE_OFF("trident_charge_off"),
    /** 矛持握与冲刺蓄力由客户端本帧使用状态取样，左右手各自覆盖持物臂。 */
    SPEAR_CHARGE("spear_charge"),
    SPEAR_CHARGE_OFF("spear_charge_off"),
    /** 戳刺整段对应原版挥手进度，第一人称仍使用原版双手。 */
    SPEAR_STAB("spear_stab", 23),
    SPEAR_STAB_OFF("spear_stab_off", 23),
    /** 长兵器左键送远：枪矛戟、棍杖、长柄斧，只给玩家播；_near 是贴身时的近版，和远版同长、同一套时刻。 */
    SPEAR_LUNGE("spear_lunge", 23),
    SPEAR_LUNGE_OFF("spear_lunge_off", 23),
    SPEAR_LUNGE_NEAR("spear_lunge_near", 23),
    SPEAR_LUNGE_NEAR_OFF("spear_lunge_near_off", 23),
    ATTACK_STAFF("attack_staff", 10),
    ATTACK_STAFF_OFF("attack_staff_off", 10),
    ATTACK_STAFF_NEAR("attack_staff_near", 10),
    ATTACK_STAFF_NEAR_OFF("attack_staff_near_off", 10),
    ATTACK_LONGAXE("attack_longaxe", 10),
    ATTACK_LONGAXE_OFF("attack_longaxe_off", 10),
    ATTACK_LONGAXE_NEAR("attack_longaxe_near", 10),
    ATTACK_LONGAXE_NEAR_OFF("attack_longaxe_near_off", 10),
    // 完：长兵器左键送远
    USE_ITEM("use_item", 8),
    USE_ITEM_OFF("use_item_off", 8),
    PLACE_BLOCK("place_block", 10),
    PLACE_BLOCK_OFF("place_block_off", 10),
    EQUIP_HELMET("equip_helmet", 26),
    EQUIP_HELMET_OFF("equip_helmet_off", 26),
    EQUIP_CHESTPLATE("equip_chestplate", 30),
    EQUIP_CHESTPLATE_OFF("equip_chestplate_off", 30),
    EQUIP_LEGGINGS("equip_leggings", 50),
    EQUIP_LEGGINGS_OFF("equip_leggings_off", 50),
    EQUIP_BOOTS("equip_boots", 51),
    EQUIP_BOOTS_OFF("equip_boots_off", 51),
    /**
     * 战斗架势（docs/animation-specs/PROGRESS-combat-stance.md）。本仓库只交付资源和显式接口：
     * 架势状态、闪避、格挡、受击与功法的触发由战斗 UI / 宿主决定，原版调度不会请求这些动作。
     * 底层循环与进出过渡由调用方显式停止。
     */
    STANCE_IDLE("stance_idle"),
    STANCE_ENTER("stance_enter"),
    STANCE_EXIT("stance_exit"),
    STANCE_WALK_FORWARD("stance_walk_forward"),
    STANCE_WALK_BACK("stance_walk_back"),
    STANCE_WALK_LEFT("stance_walk_left"),
    STANCE_WALK_RIGHT("stance_walk_right"),
    STANCE_RUN("stance_run"),
    DODGE_FORWARD("dodge_forward", 16),
    DODGE_BACK("dodge_back", 16),
    DODGE_LEFT("dodge_left", 16),
    DODGE_RIGHT("dodge_right", 16),
    /** 轻步是贴地冲刺短跑（没有腾空段），按真实时间播完 1.15 秒剪辑：起手、两步冲刺、制动、撤回架势。 */
    TECHNIQUE_DASH_FORWARD("technique_dash_forward", 23),
    TECHNIQUE_DASH_BACK("technique_dash_back", 23),
    TECHNIQUE_DASH_LEFT("technique_dash_left", 23),
    TECHNIQUE_DASH_RIGHT("technique_dash_right", 23),
    /** 格挡是保持动作，调用方结束格挡时停止；受击后坐叠在保持段之上，0.30 秒播完。 */
    BLOCK_ONE_HAND("block_one_hand"),
    BLOCK_ONE_HAND_HIT("block_one_hand_hit", 6),
    BLOCK_TWO_HAND("block_two_hand"),
    BLOCK_TWO_HAND_HIT("block_two_hand_hit", 6),
    GUARD_ARMS("guard_arms"),
    GUARD_ARMS_LOWER("guard_arms_lower", 6),
    GUARD_ARMS_HIT("guard_arms_hit", 5),
    GUARD_WEAPON("guard_weapon"),
    GUARD_WEAPON_LOWER("guard_weapon_lower", 6),
    GUARD_WEAPON_HIT("guard_weapon_hit", 5),
    TECHNIQUE_BREATH("technique_breath", 40),
    TECHNIQUE_CHARGE("technique_charge", 40),
    /**
     * 轻身跃步（docs/animation-specs/technique_leap.md）：0.40 s 蹬地前冲、收腿前伸后保持到落地，
     * 宿主在落地或中断时停止；落地缓冲由下层 {@code jump} 承担。
     */
    TECHNIQUE_LEAP("technique_leap"),
    /**
     * 轻功蹬墙一跳（docs/animation-specs/qinggong_wall_kick.md）：0.50 s 全身，贴墙蓄力、双脚蹬出、收腿前摆，
     * 一次性；落地缓冲由下层 {@code jump} 承担。轻功爬墙是 {@code qinggong_wall_climb}。
     */
    QINGGONG_WALL_KICK("qinggong_wall_kick"),
    /** 轻功攀墙（docs/animation-specs/qinggong_wall_climb.md）：1.00 s 循环，由攀爬高度推进相位。 */
    QINGGONG_WALL_CLIMB("qinggong_wall_climb"),
    /** 轻功快爬（docs/animation-specs/qinggong_wall_climb_fast.md）：0.40 s 循环，攀爬覆盖口给出，相位按攀爬高度推进。 */
    QINGGONG_WALL_CLIMB_FAST("qinggong_wall_climb_fast"),
    /** 轻功踏空二段跳（docs/animation-specs/qinggong_air_step.md）：0.50 s 一次性，下落交还原版。 */
    QINGGONG_AIR_STEP("qinggong_air_step", 10),
    /** 水上漂（docs/animation-specs/qinggong_water_run.md）：0.60 s 原地循环碎步，宿主在离水或落水时停止。 */
    QINGGONG_WATER_RUN("qinggong_water_run"),
    /** 水上漂力竭落水（docs/animation-specs/qinggong_water_sink.md）：0.40 s 一次性，之后接原版游泳。 */
    QINGGONG_WATER_SINK("qinggong_water_sink", 8),
    /** 飞檐走壁·左侧墙（docs/animation-specs/qinggong_wall_run_left.md）：0.50 s 循环，宿主离墙时停止。 */
    QINGGONG_WALL_RUN_LEFT("qinggong_wall_run_left"),
    /** 飞檐走壁·右侧墙（docs/animation-specs/qinggong_wall_run_right.md）：0.50 s 循环，宿主离墙时停止。 */
    QINGGONG_WALL_RUN_RIGHT("qinggong_wall_run_right"),
    /** 滑翔展身（docs/animation-specs/qinggong_glide.md）：0.40 s 后停在末帧，由宿主接滑翔循环。 */
    QINGGONG_GLIDE_OPEN("qinggong_glide_open"),
    /** 滑翔循环（docs/animation-specs/qinggong_glide.md）：1.20 s，宿主落地或收势时停止。 */
    QINGGONG_GLIDE("qinggong_glide"),
    /** 滑翔落地卸力（docs/animation-specs/qinggong_glide.md）：0.50 s 一次性。 */
    QINGGONG_GLIDE_LAND("qinggong_glide_land", 10),
    /**
     * 破门斩（docs/animation-specs/door_breaker_knock.md）。宿主起手时按真实时间播放，承接时用 start_tick
     * 前推到承接入口；整段全身，优先级高于服务端每次打击另调的原版挥手。
     */
    DOOR_BREAKER_KNOCK("door_breaker_knock", 51),
    DOOR_BREAKER_KNOCK_OFF("door_breaker_knock_off", 51),
    /** 破门（docs/animation-specs/door_breaker_cleave.md）：双手右拧斜劈、嵌门晃撬，4.4 秒；1.60 秒击中。 */
    DOOR_BREAKER_CLEAVE("door_breaker_cleave", 88),
    DOOR_BREAKER_CLEAVE_OFF("door_breaker_cleave_off", 88),
    /** 撞门（docs/animation-specs/door_breaker_ram.md）：低身冲两步、肩撞、回身横撩，4.25 秒；1.65 秒击中；冲刺段原地迈步，位移由冲量负责。 */
    DOOR_BREAKER_RAM("door_breaker_ram", 85),
    DOOR_BREAKER_RAM_OFF("door_breaker_ram_off", 85),
    /** 破盾（docs/animation-specs/door_breaker_hook.md）：单手越沿一钩、撤步后坐拽回，3.5 秒；1.05 秒击中。 */
    DOOR_BREAKER_HOOK("door_breaker_hook", 70),
    DOOR_BREAKER_HOOK_OFF("door_breaker_hook_off", 70),
    /** 横扫（docs/animation-specs/door_breaker_sweep.md）：单手抡斧、绕前脚原地旋身一整圈，4.35 秒；2.05 秒末击，root 1.35–2.60 秒转 360°。 */
    DOOR_BREAKER_SWEEP("door_breaker_sweep", 87),
    DOOR_BREAKER_SWEEP_OFF("door_breaker_sweep_off", 87),
    /** 掩门（docs/animation-specs/door_breaker_close.md）：推掌撤两步、深蹲后坐、翻斧向前上顶撩、横斧落闩，4.7 秒；2.30 秒击中。 */
    DOOR_BREAKER_CLOSE("door_breaker_close", 94),
    DOOR_BREAKER_CLOSE_OFF("door_breaker_close_off", 94),
    /** 连门（docs/animation-specs/door_breaker_chain.md）：双手叠握连斩三刀、左右来回拧，前两刀垫步、第三刀弓步横斩，7.25 秒；4.25 秒末击。 */
    DOOR_BREAKER_CHAIN("door_breaker_chain", 145),
    DOOR_BREAKER_CHAIN_OFF("door_breaker_chain_off", 145),
    /** 万门一斩（docs/animation-specs/door_breaker_finale.md）：双手叠握荡斧、竖斧蹲蓄、起跳、落地竖劈、折身喘气，7.05 秒；1.20 秒前荡轻击、2.90 秒落地竖劈击中。 */
    DOOR_BREAKER_FINALE("door_breaker_finale", 141),
    DOOR_BREAKER_FINALE_OFF("door_breaker_finale_off", 141),
    CHANGBING_CHUO("changbing_chuo", 15),
    CHANGBING_CHUO_OFF("changbing_chuo_off", 15),
    CHANGBING_SAO("changbing_sao", 19),
    CHANGBING_SAO_OFF("changbing_sao_off", 19),
    CHANGBING_TIAO("changbing_tiao", 14),
    CHANGBING_TIAO_OFF("changbing_tiao_off", 14),
    CHANGBING_HUISHEN("changbing_huishen", 18),
    CHANGBING_HUISHEN_OFF("changbing_huishen_off", 18),
    // 千里腿九式与蹲马步（docs/animation-specs/PROGRESS-peddler.md）：宿主起手时按真实时间播放，承接时用 start_tick
    // 前推到承接入口；整段全身，不分主副手（左主手由运行时整段镜像）。
    /** 弹腿：后坐提膝、小腿弹出又收回，3.0 秒；1.05 秒击中。 */
    PEDDLER_SNAP_KICK("peddler_snap_kick", 60),
    /** 正蹬：提膝过胸、送胯蹬出，5.0 秒；1.95 秒击中。 */
    PEDDLER_PUSH_KICK("peddler_push_kick", 100),
    /** 扫堂：仆步贴地、绕后脚旋扫一整圈，6.0 秒；1.85、2.35 秒击中，root 1.60–2.80 秒转 360°。 */
    PEDDLER_GROUND_SWEEP("peddler_ground_sweep", 120),
    /** 鞭腿：碾脚翻胯、后腿横抽到头高，5.0 秒；2.00 秒击中。 */
    PEDDLER_ROUNDHOUSE("peddler_roundhouse", 100),
    /** 连环：单腿站、前腿低中高连踢三下，6.0 秒；1.55、2.15、2.85 秒击中。 */
    PEDDLER_TRIPLE_KICK("peddler_triple_kick", 120),
    /** 尥蹶：俯身两拳撑地、双腿向后上蹬，5.0 秒；1.45 秒击中；整段不叠视线层。 */
    PEDDLER_MULE_KICK("peddler_mule_kick", 100),
    /** 飞踹：原地小跑两步、单脚起跳、空中侧踹，6.0 秒；1.75 秒击中，位移由冲量负责。 */
    PEDDLER_FLYING_KICK("peddler_flying_kick", 120),
    /** 下劈：直腿高举、脚跟劈下，6.0 秒；2.45 秒击中。 */
    PEDDLER_AXE_KICK("peddler_axe_kick", 120),
    /** 不留行：摆臂起跳、空中转一整圈击响、落地扶膝喘气，9.0 秒；3.05、3.25 秒击中，root 2.85–3.43 秒转 360°。 */
    PEDDLER_WHIRLWIND("peddler_whirlwind", 180),
    /** 蹲马步（训练）：进桩、站桩 30 秒、收桩，32.0 秒。 */
    PEDDLER_HORSE_STANCE("peddler_horse_stance", 640),
    /**
     * 持物手覆盖层（docs/animation-specs/door_breaker_guard.md）：破门、连门、万门一斩起手时另一只手非空，
     * 与该式同起，只接管持物那条手臂（主手版 l_arm、副手版 r_arm），0.40 秒收到体侧后保持；
     * 承接时不重播，宿主在该式淡完后显式停止。
     */
    DOOR_BREAKER_GUARD("door_breaker_guard"),
    DOOR_BREAKER_GUARD_OFF("door_breaker_guard_off"),
    /**
     * 行矢弓弩九式与拉空弓（docs/animation-specs/PROGRESS-wayfarer.md）。宿主起手时按真实时间播放，承接、换兵时用 start_tick
     * 前推到承接入口；整段全身，{@code _OFF} 为武器在副手。弓弦、箭的物品状态写在索引 item_states（运行时接线待 26.2）。
     * <p>满月（docs/animation-specs/wayfarer_full_draw.md）：射位换步、举弓过顶、分开落到满弓、撒放后左臂打开成「一」字残心，6.0 秒；3.60 秒撒放。
     */
    WAYFARER_FULL_DRAW("wayfarer_full_draw", 120),
    WAYFARER_FULL_DRAW_OFF("wayfarer_full_draw_off", 120),
    /** 连珠（docs/animation-specs/wayfarer_pearls.md）：攥箭三连射，弦手绕小圈搭下一支，5.0 秒；2.00、2.55、3.10 秒撒放。 */
    WAYFARER_PEARLS("wayfarer_pearls", 100),
    WAYFARER_PEARLS_OFF("wayfarer_pearls_off", 100),
    /** 弓梢（docs/animation-specs/wayfarer_bow_strike.md）：双手横弓上步戳击、蹬地后撤、回射一箭，5.0 秒；1.40 秒击中、2.70 秒撒放。 */
    WAYFARER_BOW_STRIKE("wayfarer_bow_strike", 100),
    WAYFARER_BOW_STRIKE_OFF("wayfarer_bow_strike_off", 100),
    /** 连弩（docs/animation-specs/wayfarer_repeater.md）：抵颊瞄准、五次推拉上弦连射，5.0 秒；1.60–3.20 秒每 0.40 秒撒放。 */
    WAYFARER_REPEATER("wayfarer_repeater", 100),
    WAYFARER_REPEATER_OFF("wayfarer_repeater_off", 100),
    /** 横风（docs/animation-specs/wayfarer_gale.md）：弩抵腰宽站、六发由右向左扇扫（副手版镜像），6.0 秒；2.20–3.95 秒每 0.35 秒撒放。 */
    WAYFARER_GALE("wayfarer_gale", 120),
    WAYFARER_GALE_OFF("wayfarer_gale_off", 120),
    /** 跪射（docs/animation-specs/wayfarer_kneeling.md）：右脚后撤单膝跪、膝上装填、三发，7.0 秒；2.60、3.70、4.80 秒撒放。 */
    WAYFARER_KNEELING("wayfarer_kneeling", 140),
    WAYFARER_KNEELING_OFF("wayfarer_kneeling_off", 140),
    /** 回马（docs/animation-specs/wayfarer_parthian.md）：向左转身背跑、起跳空中右转回身射，5.0 秒；2.05 秒撒放；位移由冲量负责。 */
    WAYFARER_PARTHIAN("wayfarer_parthian", 100),
    WAYFARER_PARTHIAN_OFF("wayfarer_parthian_off", 100),
    /** 箭雨（docs/animation-specs/wayfarer_arrow_rain.md）：宽站仰身 50° 五连射、每发双膝一送，7.0 秒；2.80–4.40 秒每 0.40 秒撒放。 */
    WAYFARER_ARROW_RAIN("wayfarer_arrow_rain", 140),
    WAYFARER_ARROW_RAIN_OFF("wayfarer_arrow_rain_off", 140),
    /** 天地同至（docs/animation-specs/wayfarer_convergence.md）：先仰射三发、再深弓步平射一发、弓垂到地，9.0 秒；只承接满月、箭雨施放。 */
    WAYFARER_CONVERGENCE("wayfarer_convergence", 180),
    WAYFARER_CONVERGENCE_OFF("wayfarer_convergence_off", 180),
    /** 拉空弓（docs/animation-specs/wayfarer_dry_draw.md）：训练，射位上不搭箭五次慢拉慢放，32.0 秒。 */
    WAYFARER_DRY_DRAW("wayfarer_dry_draw", 640),
    WAYFARER_DRY_DRAW_OFF("wayfarer_dry_draw_off", 640),
    /**
     * 五脏诀（docs/animation-specs/PROGRESS-evoker.md）。十五段整段全身、不分主副手，左主手由运行时镜像；
     * 宿主起手时按真实时间播放，时间线 cast 是效果开始帧，只作客户端通知。
     * 强身五式：金臂、厚土、心火、归水、舒筋。
     */
    EVOKER_METAL_ARMS("evoker_metal_arms", 100),
    EVOKER_EARTH_LEGS("evoker_earth_legs", 120),
    EVOKER_FIRE_HEART("evoker_fire_heart", 80),
    EVOKER_WATER_RETURN("evoker_water_return", 100),
    EVOKER_WOOD_SINEW("evoker_wood_sinew", 100),
    /** 附伤五式：锐金、震土、灼火、寒水、惊雷，共用 0.70 秒「唤」起手，3.5 秒。 */
    EVOKER_METAL_EDGE("evoker_metal_edge", 70),
    EVOKER_EARTH_QUAKE("evoker_earth_quake", 70),
    EVOKER_FIRE_BURN("evoker_fire_burn", 70),
    EVOKER_WATER_FROST("evoker_water_frost", 70),
    EVOKER_WOOD_THUNDER("evoker_wood_thunder", 70),
    /** 炼元五式：开立后同一呼吸周期练六遍，32.0 秒一次性。 */
    EVOKER_REFINE_LUNG("evoker_refine_lung", 640),
    EVOKER_REFINE_SPLEEN("evoker_refine_spleen", 640),
    EVOKER_REFINE_HEART("evoker_refine_heart", 640),
    EVOKER_REFINE_KIDNEY("evoker_refine_kidney", 640),
    EVOKER_REFINE_LIVER("evoker_refine_liver", 640),
    /**
     * 握持覆盖层（docs/animation-specs/evoker_grip.md）：手里有东西时与该式同起，只接管拿东西那只手的拇指和两组手指，
     * 整段保持架势握拳；宿主随主剪辑一起显式停止。
     */
    EVOKER_GRIP("evoker_grip"),
    EVOKER_GRIP_OFF("evoker_grip_off"),
    WJ_CHUANWEI("wj_chuanwei", 23),
    WJ_CHUANWEI_OFF("wj_chuanwei_off", 23),
    WJ_YUEBO("wj_yuebo", 23),
    WJ_YUEBO_OFF("wj_yuebo_off", 23),
    WJ_DIANSHUI("wj_dianshui", 26),
    WJ_DIANSHUI_OFF("wj_dianshui_off", 26),
    WJ_TANWEI("wj_tanwei", 25),
    WJ_TANWEI_OFF("wj_tanwei_off", 25),
    WJ_CIGEN("wj_cigen", 27),
    WJ_CIGEN_OFF("wj_cigen_off", 27),
    WJ_PENGJIAN("wj_pengjian", 23),
    WJ_PENGJIAN_OFF("wj_pengjian_off", 23),
    WJ_FENWEI("wj_fenwei", 26),
    WJ_FENWEI_OFF("wj_fenwei_off", 26),
    WJ_JUANYE("wj_juanye", 22),
    WJ_JUANYE_OFF("wj_juanye_off", 22),
    WJ_TIESHUI("wj_tieshui", 23),
    WJ_TIESHUI_OFF("wj_tieshui_off", 23),
    WJ_HUIFENG("wj_huifeng", 24),
    WJ_HUIFENG_OFF("wj_huifeng_off", 24),
    WJ_BAIWEI("wj_baiwei", 20),
    WJ_BAIWEI_OFF("wj_baiwei_off", 20),
    WJ_CHUANSUO("wj_chuansuo", 25),
    WJ_CHUANSUO_OFF("wj_chuansuo_off", 25),
    WJ_HENGZHOU("wj_hengzhou", 20),
    WJ_HENGZHOU_OFF("wj_hengzhou_off", 20),
    WJ_JIAOLANG("wj_jiaolang", 17),
    WJ_JIAOLANG_OFF("wj_jiaolang_off", 17),
    WJ_CHOUGAO("wj_chougao", 20),
    WJ_CHOUGAO_OFF("wj_chougao_off", 20),
    WJ_HUISHEN("wj_huishen", 24),
    WJ_HUISHEN_OFF("wj_huishen_off", 24),
    WJ_RAOZHUANG("wj_raozhuang", 28),
    WJ_RAOZHUANG_OFF("wj_raozhuang_off", 28),
    INNER_LVXI("inner_lvxi", 86),
    INNER_SHOUWAN("inner_shouwan", 87),
    INNER_ANXIONG("inner_anxiong", 91),
    INNER_QUXI("inner_quxi", 117),
    INNER_CHUIBI("inner_chuibi", 111),
    INNER_XIEDAN("inner_xiedan", 114),
    CHUI_DUANCHUI("chui_duanchui", 22),
    CHUI_DUANCHUI_OFF("chui_duanchui_off", 22),
    CHUI_GOUYAN("chui_gouyan", 23),
    CHUI_GOUYAN_OFF("chui_gouyan_off", 23),
    CHUI_BENGDI("chui_bengdi", 26),
    CHUI_BENGDI_OFF("chui_bengdi_off", 26),
    CHUI_HENGZHUANG("chui_hengzhuang", 23),
    CHUI_HENGZHUANG_OFF("chui_hengzhuang_off", 23),
    CHUI_PUZHUANG("chui_puzhuang", 24),
    CHUI_PUZHUANG_OFF("chui_puzhuang_off", 24),
    CHUI_XUANZHEN("chui_xuanzhen", 26),
    CHUI_XUANZHEN_OFF("chui_xuanzhen_off", 26),
    DAO_XIEPI("dao_xiepi", 15),
    DAO_XIEPI_OFF("dao_xiepi_off", 15),
    DAO_HOULIAO("dao_houliao", 14),
    DAO_HOULIAO_OFF("dao_houliao_off", 14),
    DAO_YEXIA("dao_yexia", 16),
    DAO_YEXIA_OFF("dao_yexia_off", 16),
    DAO_DINGPI("dao_dingpi", 19),
    DAO_DINGPI_OFF("dao_dingpi_off", 19),
    DAO_TIEDI("dao_tiedi", 17),
    DAO_TIEDI_OFF("dao_tiedi_off", 17),
    DAO_CHANTOU("dao_chantou", 20),
    DAO_CHANTOU_OFF("dao_chantou_off", 20),
    DAO_PUMO("dao_pumo", 16),
    DAO_PUMO_OFF("dao_pumo_off", 16),
    DAO_CEBAI("dao_cebai", 14),
    DAO_CEBAI_OFF("dao_cebai_off", 14),
    DAO_TUODAO("dao_tuodao", 16),
    DAO_TUODAO_OFF("dao_tuodao_off", 16),
    DAO_PULIAO("dao_puliao", 16),
    DAO_PULIAO_OFF("dao_puliao_off", 16),
    DAO_FENLIAO("dao_fenliao", 15),
    DAO_FENLIAO_OFF("dao_fenliao_off", 15),
    DAO_XUANSAO("dao_xuansao", 18),
    DAO_XUANSAO_OFF("dao_xuansao_off", 18),
    DAO_TITIAO("dao_titiao", 16),
    DAO_TITIAO_OFF("dao_titiao_off", 16),
    DAO_FANPI("dao_fanpi", 18),
    DAO_FANPI_OFF("dao_fanpi_off", 18),
    DAO_BEILIAO("dao_beiliao", 17),
    DAO_BEILIAO_OFF("dao_beiliao_off", 17),
    XUNXI_HELD_THRUST("xunxi_held_thrust", 19),
    XUNXI_HELD_THRUST_OFF("xunxi_held_thrust_off", 19),
    XUNXI_BACK_LIFT("xunxi_back_lift", 17),
    XUNXI_BACK_LIFT_OFF("xunxi_back_lift_off", 17),
    /**
     * 行药诀（docs/animation-specs/PROGRESS-witch.md）：上卷服药、敷两臂、敷两腿，中卷掷引、泼引、噀催。
     * 都是整段全身、不分主副手，左主手由运行时镜像；宿主起手时播放，迟滞可按倍率放慢，时间线事件只作客户端通知。
     */
    WITCH_IMBIBE("witch_imbibe", 100),
    WITCH_ANOINT_ARMS("witch_anoint_arms", 80),
    WITCH_ANOINT_LEGS("witch_anoint_legs", 80),
    WITCH_LOB_SEED("witch_lob_seed", 44),
    WITCH_FLING_SEED("witch_fling_seed", 36),
    WITCH_SPRAY_TRIGGER("witch_spray_trigger", 52),
    /** 炼药熬药（docs/animation-specs/witch_brew.md）：开立持棍搅釜、扇气、闻药，5 秒一遍练六遍，32.0 秒一次性。 */
    WITCH_BREW("witch_brew", 640),
    /** 熬药副手下料覆盖层：只接管左臂，0.6 秒，播完淡回熬药当前时刻的左臂。 */
    WITCH_BREW_FEED_OFF("witch_brew_feed_off", 12),
    /** 熬药副手倒水覆盖层（水桶、水瓶添水或浇火）：左臂抬到釜口上翻腕倒下、晃两下，0.9 秒。 */
    WITCH_BREW_POUR_OFF("witch_brew_pour_off", 18),
    /** 熬药副手加炭覆盖层：左臂后扬再往前下一甩把炭丢进釜下的火，0.7 秒。 */
    WITCH_BREW_STOKE_OFF("witch_brew_stoke_off", 14),
    /** 熬药副手拨灰覆盖层：左手压锹探到火口往回刮两下，0.9 秒。 */
    WITCH_BREW_RAKE_OFF("witch_brew_rake_off", 18),
    /** 溯息诀起式（运功开关）：坐胯沉身、两掌叠到小腹前一提一沉，1.5 秒播完回站姿。 */
    SUXI_ENTER("suxi_enter", 30),
    /** 寻隙·错步避锋：前脚横迈一步、侧身让剑，0.65 秒；左右各一段，副手版整段镜像。 */
    XUNXI_SIDE_STEP_LEFT("xunxi_side_step_left", 13),
    XUNXI_SIDE_STEP_LEFT_OFF("xunxi_side_step_left_off", 13),
    XUNXI_SIDE_STEP_RIGHT("xunxi_side_step_right", 13),
    XUNXI_SIDE_STEP_RIGHT_OFF("xunxi_side_step_right_off", 13),
    /** 僵直（docs/animation-specs/status_stagger.md）：0.8 秒到位后保持，宿主显式停止；移动底层上只取上身。 */
    STATUS_STAGGER("status_stagger"),
    /**
     * 药刀（docs/animation-specs/PROGRESS-herb-knife.md）：甩腕开刃在主手换成药刀时播一次，刀刃 0.20 → 0.26 s 由合到开；
     * 切药是主手药刀、副手药材按住右键一秒一刀，连切同 ID 重播。都是全身一次性动作，移动底层上只取上身。
     */
    HERB_KNIFE_DRAW("herb_knife_draw", 12),
    HERB_KNIFE_CUT("herb_knife_cut", 20),
    GUN_PI_TUISHAO("gun_pi_tuishao", 26),
    GUN_PI_TUISHAO_OFF("gun_pi_tuishao_off", 26),
    GUN_SAO_ZHUANKUA("gun_sao_zhuankua", 24),
    GUN_SAO_ZHUANKUA_OFF("gun_sao_zhuankua_off", 24),
    GUN_CHUO_CHOUBA("gun_chuo_chouba", 22),
    GUN_CHUO_CHOUBA_OFF("gun_chuo_chouba_off", 22),
    GUN_WUHUA_SUIBU("gun_wuhua_suibu", 34),
    GUN_WUHUA_SUIBU_OFF("gun_wuhua_suibu_off", 34),
    GUN_CHENG_CHENGGAO("gun_cheng_chenggao", 27),
    GUN_CHENG_CHENGGAO_OFF("gun_cheng_chenggao_off", 27),
    GUN_WUHUA_CELUN("gun_wuhua_celun", 29),
    GUN_WUHUA_CELUN_OFF("gun_wuhua_celun_off", 29),
    GUN_WUHUA_XUANDING("gun_wuhua_xuanding", 36),
    GUN_WUHUA_XUANDING_OFF("gun_wuhua_xuanding_off", 36),
    GUN_LIAO_FENSHUI("gun_liao_fenshui", 28),
    GUN_LIAO_FENSHUI_OFF("gun_liao_fenshui_off", 28),
    GUN_XUAN_DUTOU("gun_xuan_dutou", 35),
    GUN_XUAN_DUTOU_OFF("gun_xuan_dutou_off", 35),
    GUN_TUI_DENGBU("gun_tui_dengbu", 23),
    GUN_TUI_DENGBU_OFF("gun_tui_dengbu_off", 23),
    GUN_BO_LIZHU("gun_bo_lizhu", 22),
    GUN_BO_LIZHU_OFF("gun_bo_lizhu_off", 22),
    GUN_CHU_CHENXI("gun_chu_chenxi", 28),
    GUN_CHU_CHENXI_OFF("gun_chu_chenxi_off", 28),
    GUN_PI_FENGPAI("gun_pi_fengpai", 29),
    GUN_PI_FENGPAI_OFF("gun_pi_fengpai_off", 29),
    GUN_CHUO_TUIBU("gun_chuo_tuibu", 19),
    GUN_CHUO_TUIBU_OFF("gun_chuo_tuibu_off", 19),
    GUN_CHUO_DIANXI("gun_chuo_dianxi", 20),
    GUN_CHUO_DIANXI_OFF("gun_chuo_dianxi_off", 20),
    GUN_LIAO_DIANJIAN("gun_liao_dianjian", 21),
    GUN_LIAO_DIANJIAN_OFF("gun_liao_dianjian_off", 21),
    GUN_CHUO_DAOBA("gun_chuo_daoba", 19),
    GUN_CHUO_DAOBA_OFF("gun_chuo_daoba_off", 19),
    QUANJIAO_ZHUA_BANZHUA("quanjiao_zhua_banzhua", 29),
    QUANJIAO_ZHUA_BANZHUA_OFF("quanjiao_zhua_banzhua_off", 29),
    QUANJIAO_ZHUA_GUADI("quanjiao_zhua_guadi", 32),
    QUANJIAO_ZHUA_GUADI_OFF("quanjiao_zhua_guadi_off", 32),
    QUANJIAO_DIAN_CHUXIU("quanjiao_dian_chuxiu", 31),
    QUANJIAO_DIAN_CHUXIU_OFF("quanjiao_dian_chuxiu_off", 31),
    QUANJIAO_ZHUA_FUMIAN("quanjiao_zhua_fumian", 26),
    QUANJIAO_ZHUA_FUMIAN_OFF("quanjiao_zhua_fumian_off", 26),
    QUANJIAO_ZHUA_YANGSHOU("quanjiao_zhua_yangshou", 26),
    QUANJIAO_ZHUA_YANGSHOU_OFF("quanjiao_zhua_yangshou_off", 26),
    QUANJIAO_ZHUA_HEKOU("quanjiao_zhua_hekou", 30),
    QUANJIAO_ZHUA_HEKOU_OFF("quanjiao_zhua_hekou_off", 30),
    QUANJIAO_ZHUA_RAOWAN("quanjiao_zhua_raowan", 26),
    QUANJIAO_ZHUA_RAOWAN_OFF("quanjiao_zhua_raowan_off", 26),
    QUANJIAO_BAIQUAN_LUANNAO("quanjiao_baiquan_luannao", 34),
    QUANJIAO_BAIQUAN_LUANNAO_OFF("quanjiao_baiquan_luannao_off", 34),
    QUANJIAO_ZHUA_CHENJIAN("quanjiao_zhua_chenjian", 29),
    QUANJIAO_ZHUA_CHENJIAN_OFF("quanjiao_zhua_chenjian_off", 29),
    QUANJIAO_ZHUA_NINGWAN("quanjiao_zhua_ningwan", 27),
    QUANJIAO_ZHUA_NINGWAN_OFF("quanjiao_zhua_ningwan_off", 27),
    QUANJIAO_ZHUA_JIULING("quanjiao_zhua_jiuling", 29),
    QUANJIAO_ZHUA_JIULING_OFF("quanjiao_zhua_jiuling_off", 29),
    QUANJIAO_DIAN_NINGZHI("quanjiao_dian_ningzhi", 24),
    QUANJIAO_DIAN_NINGZHI_OFF("quanjiao_dian_ningzhi_off", 24),
    QUANJIAO_DIAN_TANZHI("quanjiao_dian_tanzhi", 20),
    QUANJIAO_DIAN_TANZHI_OFF("quanjiao_dian_tanzhi_off", 20),
    QUANJIAO_TUIZHANG_FUBING("quanjiao_tuizhang_fubing", 28),
    QUANJIAO_TUIZHANG_FUBING_OFF("quanjiao_tuizhang_fubing_off", 28),
    QUANJIAO_DIAN_XUNBI("quanjiao_dian_xunbi", 23),
    QUANJIAO_DIAN_XUNBI_OFF("quanjiao_dian_xunbi_off", 23),
    QUANJIAO_DIAN_NINGQI("quanjiao_dian_ningqi", 23),
    QUANJIAO_DIAN_NINGQI_OFF("quanjiao_dian_ningqi_off", 23),
    QUANJIAO_DIAN_SHANBEI("quanjiao_dian_shanbei", 29),
    QUANJIAO_DIAN_SHANBEI_OFF("quanjiao_dian_shanbei_off", 29),
    QUANJIAO_DIAN_KOUDING("quanjiao_dian_kouding", 27),
    QUANJIAO_DIAN_KOUDING_OFF("quanjiao_dian_kouding_off", 27),
    QUANJIAO_DIAN_DIANJIAN("quanjiao_dian_dianjian", 21),
    QUANJIAO_DIAN_DIANJIAN_OFF("quanjiao_dian_dianjian_off", 21),
    QUANJIAO_DIAN_CHUOXI("quanjiao_dian_chuoxi", 26),
    QUANJIAO_DIAN_CHUOXI_OFF("quanjiao_dian_chuoxi_off", 26),
    QUANJIAO_DIAN_SHUANGLIAN("quanjiao_dian_shuanglian", 23),
    QUANJIAO_DIAN_SHUANGLIAN_OFF("quanjiao_dian_shuanglian_off", 23),
    QUANJIAO_DIAN_JIEBEI("quanjiao_dian_jiebei", 35),
    QUANJIAO_DIAN_JIEBEI_OFF("quanjiao_dian_jiebei_off", 35),
    QUANJIAO_DIAN_YUESUO("quanjiao_dian_yuesuo", 29),
    QUANJIAO_DIAN_YUESUO_OFF("quanjiao_dian_yuesuo_off", 29),
    QUANJIAO_TUIZHANG_TIEXIONG("quanjiao_tuizhang_tiexiong", 22),
    QUANJIAO_TUIZHANG_TIEXIONG_OFF("quanjiao_tuizhang_tiexiong_off", 22),
    QUANJIAO_TUIZHANG_SHUANGAN("quanjiao_tuizhang_shuangan", 25),
    QUANJIAO_TUIZHANG_SHUANGAN_OFF("quanjiao_tuizhang_shuangan_off", 25),
    QUANJIAO_PIZHANG_PAILEI("quanjiao_pizhang_pailei", 19),
    QUANJIAO_PIZHANG_PAILEI_OFF("quanjiao_pizhang_pailei_off", 19),
    QUANJIAO_TUIZHANG_FANAN("quanjiao_tuizhang_fanan", 26),
    QUANJIAO_TUIZHANG_FANAN_OFF("quanjiao_tuizhang_fanan_off", 26),
    QUANJIAO_TUIZHANG_HEZHANG("quanjiao_tuizhang_hezhang", 30),
    QUANJIAO_TUIZHANG_HEZHANG_OFF("quanjiao_tuizhang_hezhang_off", 30),
    QUANJIAO_BAIQUAN_SANZHUANG("quanjiao_baiquan_sanzhuang", 32),
    QUANJIAO_BAIQUAN_SANZHUANG_OFF("quanjiao_baiquan_sanzhuang_off", 32),
    DAO_HOULIAO_DICAO("dao_houliao_dicao", 23),
    DAO_HOULIAO_DICAO_OFF("dao_houliao_dicao_off", 23),
    DAO_PUMO_FANMO("dao_pumo_fanmo", 19),
    DAO_PUMO_FANMO_OFF("dao_pumo_fanmo_off", 19),
    DAO_PULIAO_TIAOHOU("dao_puliao_tiaohou", 19),
    DAO_PULIAO_TIAOHOU_OFF("dao_puliao_tiaohou_off", 19),
    INNER_JISHI("inner_jishi", 76),
    INNER_TAHUI("inner_tahui", 84),
    INNER_BENGYAN("inner_bengyan", 77),
    QUANJIAO_DIAN_ZUANYE("quanjiao_dian_zuanye", 18),
    QUANJIAO_DIAN_ZUANYE_OFF("quanjiao_dian_zuanye_off", 18),
    INNER_TUIMO("inner_tuimo", 136),
    INNER_DANGANG("inner_dangang", 129),
    INNER_CHENZHUANG("inner_chenzhuang", 133),
    QUANJIAO_ZHIQUAN_DAOFU("quanjiao_zhiquan_daofu", 15),
    QUANJIAO_ZHIQUAN_DAOFU_OFF("quanjiao_zhiquan_daofu_off", 15),
    QUANJIAO_ZHIQUAN_CHONGHE("quanjiao_zhiquan_chonghe", 17),
    QUANJIAO_ZHIQUAN_CHONGHE_OFF("quanjiao_zhiquan_chonghe_off", 17),
    QUANJIAO_BAIQUAN_HENGBAI("quanjiao_baiquan_hengbai", 22),
    QUANJIAO_BAIQUAN_HENGBAI_OFF("quanjiao_baiquan_hengbai_off", 22),
    DAO_PUMO_BEIPAI("dao_pumo_beipai", 13),
    DAO_PUMO_BEIPAI_OFF("dao_pumo_beipai_off", 13),
    DAO_XIEPI_YAZA("dao_xiepi_yaza", 15),
    DAO_XIEPI_YAZA_OFF("dao_xiepi_yaza_off", 15),
    DAO_TIEDI_HUANSAO("dao_tiedi_huansao", 19),
    DAO_TIEDI_HUANSAO_OFF("dao_tiedi_huansao_off", 19),
    DAO_CEBAI_JIEHOU("dao_cebai_jiehou", 19),
    DAO_CEBAI_JIEHOU_OFF("dao_cebai_jiehou_off", 19),
    DAO_PULIAO_KANGZHUANG("dao_puliao_kangzhuang", 16),
    DAO_PULIAO_KANGZHUANG_OFF("dao_puliao_kangzhuang_off", 16),
    DAO_DINGHUAN("dao_dinghuan", 26),
    DAO_DINGHUAN_OFF("dao_dinghuan_off", 26),
    CHANGBING_CHUO_DIANXI("changbing_chuo_dianxi", 14),
    CHANGBING_CHUO_DIANXI_OFF("changbing_chuo_dianxi_off", 14),
    CHANGBING_TIAO_SHUDUN("changbing_tiao_shudun", 16),
    CHANGBING_TIAO_SHUDUN_OFF("changbing_tiao_shudun_off", 16),
    CHANGBING_CHUO_SUOHOU("changbing_chuo_suohou", 15),
    CHANGBING_CHUO_SUOHOU_OFF("changbing_chuo_suohou_off", 15),
    CHANGBING_HUISHEN_CHEMA("changbing_huishen_chema", 20),
    CHANGBING_HUISHEN_CHEMA_OFF("changbing_huishen_chema_off", 20),
    CHANGBING_SAO_TIEDI("changbing_sao_tiedi", 19),
    CHANGBING_SAO_TIEDI_OFF("changbing_sao_tiedi_off", 19),
    CHANGBING_LUN("changbing_lun", 26),
    CHANGBING_LUN_OFF("changbing_lun_off", 26),
    CHANGBING_CHUO_HUAGAN("changbing_chuo_huagan", 19),
    CHANGBING_CHUO_HUAGAN_OFF("changbing_chuo_huagan_off", 19),
    CHANGBING_CHUO_TABU("changbing_chuo_tabu", 17),
    CHANGBING_CHUO_TABU_OFF("changbing_chuo_tabu_off", 17),
    CHANGBING_CHUO_HUIDIAN("changbing_chuo_huidian", 13),
    CHANGBING_CHUO_HUIDIAN_OFF("changbing_chuo_huidian_off", 13),
    /**
     * 袖手拳（docs/animation-specs/PROGRESS-villager.md）：崩拳、撩天、背摔三式和打木桩。都是整段全身、不分主副手，
     * 左主手由运行时镜像；宿主起手时播放。时间线事件只作客户端通知：打击 hit，背摔抓实 grab、松手 release。
     */
    VILLAGER_CRUSHING_FIST("villager_crushing_fist", 60),
    VILLAGER_GOLEM_LIFT("villager_golem_lift", 100),
    VILLAGER_SHOULDER_THROW("villager_shoulder_throw", 120),
    /** 打木桩：两脚钉住，拍、拦、打一组 1.5 秒，练二十组，32.0 秒一次性。 */
    VILLAGER_DUMMY_DRILL("villager_dummy_drill", 640),
    /** 袖手拳中卷：寸劲（拳贴着对方，全身一抖，hit 1.45）、缠腕（刁腕 grab 0.90，两拧 hit 1.40、2.10，松手 release 2.50）。 */
    VILLAGER_INCH_POWER("villager_inch_power", 80),
    VILLAGER_WRIST_LOCK("villager_wrist_lock", 100),
    QUANJIAO_ZHIQUAN("quanjiao_zhiquan", 14),
    QUANJIAO_ZHIQUAN_OFF("quanjiao_zhiquan_off", 14),
    QUANJIAO_BAIQUAN("quanjiao_baiquan", 14),
    QUANJIAO_BAIQUAN_OFF("quanjiao_baiquan_off", 14),
    QUANJIAO_SHANGGOU("quanjiao_shanggou", 14),
    QUANJIAO_SHANGGOU_OFF("quanjiao_shanggou_off", 14),
    QUANJIAO_TUIZHANG("quanjiao_tuizhang", 19),
    QUANJIAO_TUIZHANG_OFF("quanjiao_tuizhang_off", 19),
    QUANJIAO_PIZHANG("quanjiao_pizhang", 18),
    QUANJIAO_PIZHANG_OFF("quanjiao_pizhang_off", 18),
    QUANJIAO_ZHOUJI("quanjiao_zhouji", 12),
    QUANJIAO_ZHOUJI_OFF("quanjiao_zhouji_off", 12),
    QUANJIAO_ZHUA("quanjiao_zhua", 14),
    QUANJIAO_ZHUA_OFF("quanjiao_zhua_off", 14),
    QUANJIAO_DIAN("quanjiao_dian", 14),
    QUANJIAO_DIAN_OFF("quanjiao_dian_off", 14),
    QUANJIAO_XIZHUANG("quanjiao_xizhuang", 24),
    QUANJIAO_XIZHUANG_OFF("quanjiao_xizhuang_off", 24),
    QUANJIAO_QIANDENG("quanjiao_qiandeng", 23),
    QUANJIAO_QIANDENG_OFF("quanjiao_qiandeng_off", 23),
    QUANJIAO_CECHUAI("quanjiao_cechuai", 25),
    QUANJIAO_CECHUAI_OFF("quanjiao_cechuai_off", 25),
    QUANJIAO_SAOTUI("quanjiao_saotui", 31),
    QUANJIAO_SAOTUI_OFF("quanjiao_saotui_off", 31),
    /**
     * 流金剑上卷（docs/animation-specs/piglin_sword_*.md）：绕（拧身绕剑一刺，hit 0.35）、抖（三点头、躯干、腿，hit 0.30、0.40、0.50）、
     * 弹（只接被挡：剑被弹回、翻腕、反手横斩向前，hit 0.25）。剑在主手播主手版，在副手播 _off 版；静止架势上整段全身，
     * 走动、潜行、闪避底层上只取上身。宿主收到流金剑目录表现的 START 时播放。
     */
    PIGLIN_SWORD_WIND_AROUND("piglin_sword_wind_around", 20),
    PIGLIN_SWORD_WIND_AROUND_OFF("piglin_sword_wind_around_off", 20),
    PIGLIN_SWORD_QUIVER("piglin_sword_quiver", 17),
    PIGLIN_SWORD_QUIVER_OFF("piglin_sword_quiver_off", 17),
    PIGLIN_SWORD_SPRING_BACK("piglin_sword_spring_back", 12),
    PIGLIN_SWORD_SPRING_BACK_OFF("piglin_sword_spring_back_off", 12),
    /** 缠一次播完持段，第 60 tick 抽剑。流金在第 16 tick 垂尖。 */
    PIGLIN_SWORD_COIL("piglin_sword_coil", 67),
    PIGLIN_SWORD_COIL_OFF("piglin_sword_coil_off", 67),
    PIGLIN_SWORD_MOLTEN("piglin_sword_molten", 23),
    PIGLIN_SWORD_MOLTEN_OFF("piglin_sword_molten_off", 23),
    /** 泼金在第 12 tick 放手，第 19 tick 收势。 */
    PIGLIN_SWORD_GOLD_SPLASH("piglin_sword_gold_splash", 19),
    PIGLIN_SWORD_GOLD_SPLASH_OFF("piglin_sword_gold_splash_off", 19),
    /** 云溪三击按剪辑末帧自然结束；横格等宿主停止，回震与退架各六刻。直刺 2026-11-27 加爆发后整招 9 刻，第 4 刻命中。 */
    YUNXI_WIND_THRUST("yunxi_wind_thrust", 9),
    YUNXI_WIND_THRUST_OFF("yunxi_wind_thrust_off", 9),
    YUNXI_MOON_LIFT("yunxi_moon_lift", 12),
    YUNXI_MOON_LIFT_OFF("yunxi_moon_lift_off", 12),
    YUNXI_CLOUD_CLEAVER("yunxi_cloud_cleaver", 18),
    YUNXI_CLOUD_CLEAVER_OFF("yunxi_cloud_cleaver_off", 18),
    TAIJI_QISHI("taiji_qishi", 24),
    TAIJI_QISHI_OFF("taiji_qishi_off", 24),
    TAIJI_SHANGBU_HEJIAN("taiji_shangbu_hejian", 18),
    TAIJI_SHANGBU_HEJIAN_OFF("taiji_shangbu_hejian_off", 18),
    TAIJI_XIANREN_ZHILU("taiji_xianren_zhilu", 20),
    TAIJI_XIANREN_ZHILU_OFF("taiji_xianren_zhilu_off", 20),
    TAIJI_DA_KUIXING("taiji_da_kuixing", 26),
    TAIJI_DA_KUIXING_OFF("taiji_da_kuixing_off", 26),
    TAIJI_YANZI_CHAOSHUI_YOU("taiji_yanzi_chaoshui_you", 20),
    TAIJI_YANZI_CHAOSHUI_YOU_OFF("taiji_yanzi_chaoshui_you_off", 20),
    TAIJI_XIAO_KUIXING("taiji_xiao_kuixing", 19),
    TAIJI_XIAO_KUIXING_OFF("taiji_xiao_kuixing_off", 19),
    TAIJI_SONGFENG_RULIN("taiji_songfeng_rulin", 23),
    TAIJI_SONGFENG_RULIN_OFF("taiji_songfeng_rulin_off", 23),
    TAIJI_SHEYAN_CHOU("taiji_sheyan_chou", 15),
    TAIJI_SHEYAN_CHOU_OFF("taiji_sheyan_chou_off", 15),
    TAIJI_BAIHE_ZHANCHI("taiji_baihe_zhanchi", 17),
    TAIJI_BAIHE_ZHANCHI_OFF("taiji_baihe_zhanchi_off", 17),
    TAIJI_ZUOYOU_KUALAN("taiji_zuoyou_kualan", 17),
    TAIJI_ZUOYOU_KUALAN_OFF("taiji_zuoyou_kualan_off", 17),
    TAIJI_XIANREN_TUOJIA("taiji_xianren_tuojia", 20),
    TAIJI_XIANREN_TUOJIA_OFF("taiji_xianren_tuojia_off", 20),
    TAIJI_SHOUPENG_YAHU("taiji_shoupeng_yahu", 20),
    TAIJI_SHOUPENG_YAHU_OFF("taiji_shoupeng_yahu_off", 20),
    TAIJI_BAOJIAN_GUIYUAN("taiji_baojian_guiyuan", 18),
    TAIJI_BAOJIAN_GUIYUAN_OFF("taiji_baojian_guiyuan_off", 18),
    YUNXI_SHADOW_RETURN("yunxi_shadow_return", 15),
    YUNXI_SHADOW_RETURN_OFF("yunxi_shadow_return_off", 15),
    YUNXI_TWIN_PEARLS("yunxi_twin_pearls", 24),
    YUNXI_TWIN_PEARLS_OFF("yunxi_twin_pearls_off", 24),
    TAIJI_YANZI_CHAOSHUI("taiji_yanzi_chaoshui", 23),
    TAIJI_YANZI_CHAOSHUI_OFF("taiji_yanzi_chaoshui_off", 23),
    TAIJI_HUANGFENG_RUDONG("taiji_huangfeng_rudong", 18),
    TAIJI_HUANGFENG_RUDONG_OFF("taiji_huangfeng_rudong_off", 18),
    TAIJI_LINGMAO_BUSHU("taiji_lingmao_bushu", 25),
    TAIJI_LINGMAO_BUSHU_OFF("taiji_lingmao_bushu_off", 25),
    TAIJI_QINGTING_DIANSHUI("taiji_qingting_dianshui", 26),
    TAIJI_QINGTING_DIANSHUI_OFF("taiji_qingting_dianshui_off", 26),
    TAIJI_YANZI_RUCHAO("taiji_yanzi_ruchao", 20),
    TAIJI_YANZI_RUCHAO_OFF("taiji_yanzi_ruchao_off", 20),
    TAIJI_FENGHUANG_ZHANCHI("taiji_fenghuang_zhanchi", 23),
    TAIJI_FENGHUANG_ZHANCHI_OFF("taiji_fenghuang_zhanchi_off", 23),
    TAIJI_ZUOYOU_XUANFENG("taiji_zuoyou_xuanfeng", 24),
    TAIJI_ZUOYOU_XUANFENG_OFF("taiji_zuoyou_xuanfeng_off", 24),
    TAIJI_WULONG_BAIWEI("taiji_wulong_baiwei", 20),
    TAIJI_WULONG_BAIWEI_OFF("taiji_wulong_baiwei_off", 20),
    TAIJI_FENGJUAN_HEYE("taiji_fengjuan_heye", 22),
    TAIJI_FENGJUAN_HEYE_OFF("taiji_fengjuan_heye_off", 22),
    TAIJI_QINGLONG_TANZHAO("taiji_qinglong_tanzhao", 25),
    TAIJI_QINGLONG_TANZHAO_OFF("taiji_qinglong_tanzhao_off", 25),
    TAIJI_SHEYAN("taiji_sheyan", 17),
    TAIJI_SHEYAN_OFF("taiji_sheyan_off", 17),
    TAIJI_BAIYUAN_XIANGUO("taiji_baiyuan_xianguo", 23),
    TAIJI_BAIYUAN_XIANGUO_OFF("taiji_baiyuan_xianguo_off", 23),
    TAIJI_YUNV_CHUANSUO("taiji_yunv_chuansuo", 22),
    TAIJI_YUNV_CHUANSUO_OFF("taiji_yunv_chuansuo_off", 22),
    TAIJI_BAIHU_JIAOWEI("taiji_baihu_jiaowei", 17),
    TAIJI_BAIHU_JIAOWEI_OFF("taiji_baihu_jiaowei_off", 17),
    TAIJI_YUTIAO_LONGMEN("taiji_yutiao_longmen", 18),
    TAIJI_YUTIAO_LONGMEN_OFF("taiji_yutiao_longmen_off", 18),
    TAIJI_WULONG_JIAOZHU("taiji_wulong_jiaozhu", 24),
    TAIJI_WULONG_JIAOZHU_OFF("taiji_wulong_jiaozhu_off", 24),
    TAIJI_FENGSAO_MEIHUA("taiji_fengsao_meihua", 27),
    TAIJI_FENGSAO_MEIHUA_OFF("taiji_fengsao_meihua_off", 27),
    YUNXI_FLASH_PARRY("yunxi_flash_parry"),
    YUNXI_FLASH_PARRY_OFF("yunxi_flash_parry_off"),
    YUNXI_FLASH_PARRY_HIT("yunxi_flash_parry_hit", 6),
    YUNXI_FLASH_PARRY_HIT_OFF("yunxi_flash_parry_hit_off", 6),
    YUNXI_FLASH_PARRY_LOWER("yunxi_flash_parry_lower", 6),
    YUNXI_FLASH_PARRY_LOWER_OFF("yunxi_flash_parry_lower_off", 6),
    /** 尸修拜月诀（僵尸借玩家骨架播）。纵、铜皮、吸、尸毒按剪辑末帧自然结束；铜皮停在挺直的架子上，由时长或宿主收。 */
    UNDEAD_LEAP("undead_leap", 24),
    UNDEAD_BRONZE_HIDE("undead_bronze_hide", 16),
    /** 拜月、掐的起手播完停在保持循环的首帧，宿主接 _hold；保持循环由宿主停止。 */
    UNDEAD_MOON_BOW("undead_moon_bow", 40),
    UNDEAD_MOON_BOW_HOLD("undead_moon_bow_hold"),
    UNDEAD_THROTTLE("undead_throttle", 14),
    UNDEAD_THROTTLE_HOLD("undead_throttle_hold"),
    UNDEAD_INHALE("undead_inhale", 28),
    UNDEAD_CORPSE_VENOM("undead_corpse_venom", 24),
    /**
     * 囚禁（docs/animation-specs/PROGRESS-restraint.md）：玩家给生物上铐，从架势俯身、两手往前下方一递、右手一合（grab 0.72），
     * 收回架势，1.3 秒一次性，左主手整段镜像。生物身上的被铐、被拴、挣扎几段只给 PA-Mobs 按 id 播，不进本目录。
     */
    RESTRAINT_APPLY_CUFFS("restraint_apply_cuffs", 26),
    /** 练身卷：举石锁、铁砂掌。保持动作（起势后在 loop_region 里循环，宿主练到恢复结束停）；收势各 10 刻，宿主停循环时接放。 */
    STONE_LOCK_LIFT("stone_lock_lift"),
    STONE_LOCK_LIFT_EXIT("stone_lock_lift_exit", 10),
    SAND_PALM_STRIKE("sand_palm_strike"),
    SAND_PALM_STRIKE_EXIT("sand_palm_strike_exit", 12),
    /** 练身卷第二批：平举水桶、蛙跳。同举石锁的接法：起势后在 loop_region 里循环，宿主停循环时接放收势（平举水桶 12 刻、蛙跳 10 刻）。 */
    WATER_BUCKET_HOLD("water_bucket_hold"),
    WATER_BUCKET_HOLD_EXIT("water_bucket_hold_exit", 12),
    FROG_JUMP("frog_jump"),
    FROG_JUMP_EXIT("frog_jump_exit", 10),
    /** 练身卷第三门：踏阶（半格台阶）。起势后在 loop_region 里循环，宿主停循环时接放收势 6 刻。 */
    STEP_UP("step_up"),
    STEP_UP_EXIT("step_up_exit", 6),
    /** 练身卷：急踏调息。起势后在 loop_region 里循环（一圈 = 急踏 12 步 + 调息提按两遍），宿主停循环时接放收势 8 刻。 */
    HIGH_KNEE_BREATH("high_knee_breath"),
    HIGH_KNEE_BREATH_EXIT("high_knee_breath_exit", 8),
    /**
     * 真炁功法（Story）：一套几式连成一条剪辑，中间不回架势。苇间五剑 3.9 秒（刺 0.6、劈 1.35、撩 1.95、扫 2.65、
     * 截 3.3，扫完转身、截在身后，root 左转满一圈回正）；重脊四刀 3.45 秒（斜斩 0.5、举刀过顶停住后竖劈 1.35、
     * 伏步刈胫 2.0、抱刀周斩 2.85，root 右转满一圈）。左手持兵器播 _off。
     */
    WEIJIAN_ZHENQI_CHAIN("weijian_zhenqi_chain", 78),
    WEIJIAN_ZHENQI_CHAIN_OFF("weijian_zhenqi_chain_off", 78),
    SABER_ZHENQI_CHAIN("saber_zhenqi_chain", 69),
    SABER_ZHENQI_CHAIN_OFF("saber_zhenqi_chain_off", 69),
    /**
     * 渡舷枪诀「真炁篇」渡舷五枪 4.3 秒，双手持矛（矛挂主手，前手贴杆）：低身点膝 0.45、挑盾起锋 1.15、拔身锁喉 1.85、
     * 拧胯回刺 2.55（前手松开，后手单手从腋下往身后戳）、竖杆绕劈 3.5（root 左转满一圈后落在身前），收势点地提回。左手持矛播 _off。
     */
    FERRY_ZHENQI_CHAIN("ferry_zhenqi_chain", 86),
    FERRY_ZHENQI_CHAIN_OFF("ferry_zhenqi_chain_off", 86),
    /**
     * 镇门守院棍「真炁篇」守院四棍 3.95 秒，双手持棍（棍挂主手，左手贴杆）：蹬步横推 0.55、立棍旁拨 1.25（一定往身体右侧）、
     * 沉膝重杵 2.1（棍在手里先送上去再滑下来，item_offset）、过顶封拍 3.25。左手持棍播 _off：前三下同一套身子，封拍由左手从左后抡起。
     */
    GATE_ZHENQI_CHAIN("gate_zhenqi_chain", 79),
    GATE_ZHENQI_CHAIN_OFF("gate_zhenqi_chain_off", 79),
    /**
     * 透腑掌「真炁篇」透腑四掌 3.85 秒，空手，起止是拳脚族的拳架：贴胸暗吐 0.5（右掌）、让步拍肋 1.15（左掌）、落膝双按 1.95、
     * 三桩连拍 2.6（左掌）2.85（右掌）3.25（右臂横抡）。按前手、后手算，没有 _off。
     */
    THROUGH_ZHENQI_CHAIN("through_zhenqi_chain", 77),
    /**
     * 崩岳锤「真炁篇」崩岳四锤 4.4 秒，双手持重锤（锤挂主手，左手握柄尾）：端锤点胸 0.6、钩沿磕盾 1.45（左手先松开再接回）、
     * 过顶崩地 2.45、旋锤震野 3.7（转身一圈，动 root）。左手持锤播 _off：左右镜像，同族 chui_ 的副手版也是这样。
     */
    HAMMER_ZHENQI_CHAIN("hammer_zhenqi_chain", 88),
    HAMMER_ZHENQI_CHAIN_OFF("hammer_zhenqi_chain_off", 88),
    /** 截脉指「真炁篇」3.9 秒，空手，前后手不分副手版。0.5、1.15、1.8、2.05 四下向前，2.95 转身点向身后。 */
    SEAL_ZHENQI_CHAIN("seal_zhenqi_chain", 78),
    /** 藏鸩爪「真炁篇」3.8 秒，空手，六下。 */
    VENOM_ZHENQI_CHAIN("venom_zhenqi_chain", 76),
    /** 千里腿「真炁篇」4.3 秒，六下，每一腿都是单脚撑。 */
    LEGWORK_ZHENQI_CHAIN("legwork_zhenqi_chain", 86),
    /** 行矢「真炁篇」5.2 秒，持弓：连珠 0.9、1.4、1.9，回马 2.9（动 root），满月 4.35。左手持弓播 _off（左右镜像）。 */
    WAYFARER_ZHENQI_CHAIN("wayfarer_zhenqi_chain", 104),
    WAYFARER_ZHENQI_CHAIN_OFF("wayfarer_zhenqi_chain_off", 104),
    /**
     * 山寨大头目流火雁翎刀四式（NPC 用，单手刀，左手持刀播 _off，左右镜像）：劈柴第 11 刻到位、燎草第 9 刻（半跪扫腿）、
     * 甩火第 13 刻（转身一圈，动 root）、挑炭第 10 刻。首尾都是战斗架势。
     */
    EMBER_CHOP("ember_chop", 26),
    EMBER_CHOP_OFF("ember_chop_off", 26),
    EMBER_SWEEP("ember_sweep", 24),
    EMBER_SWEEP_OFF("ember_sweep_off", 24),
    EMBER_SPIN("ember_spin", 30),
    EMBER_SPIN_OFF("ember_spin_off", 30),
    EMBER_UPCUT("ember_upcut", 25),
    EMBER_UPCUT_OFF("ember_upcut_off", 25),
    /** 寒玉洞练功的人三掌（NPC 用，空手，没有 _off）：推冰第 12 刻双掌到底，压雪第 14 刻右掌按下，拂霜第 8 刻左手背横甩。 */
    ICE_SIT_PUSH("ice_sit_push", 28),
    ICE_SIT_PRESS("ice_sit_press", 30),
    ICE_SIT_BACKHAND("ice_sit_backhand", 24),
    /**
     * 炼丹工序（Brewing 一阶丹炉，人站在火盆前 0.8 格）：掀炉盖 30 刻（第 17 刻盖离炉口）、投药 24 刻（第 14 刻药落炉，
     * 首尾站姿，连投接自己）、掐诀控火文火/武火各 40 刻（火档切换时播一次；推到点：文火第 27 刻、武火第 21 刻）、
     * 封炉 30 刻（第 20 刻按盖封印）、开炉取丹 36 刻（第 10 刻掀盖、第 17 刻拈起丹）、出丹渣 30 刻（第 10 刻被烟呛到）。
     */
    ALCHEMY_LID_OPEN("alchemy_lid_open", 30),
    ALCHEMY_FEED("alchemy_feed", 24),
    ALCHEMY_FIRE_SEAL_WEN("alchemy_fire_seal_wen", 40),
    ALCHEMY_FIRE_SEAL_WU("alchemy_fire_seal_wu", 40),
    ALCHEMY_LID_CLOSE("alchemy_lid_close", 30),
    ALCHEMY_PILL_TAKE("alchemy_pill_take", 36),
    ALCHEMY_FAIL("alchemy_fail", 30),
    // 二、三阶丹炉的盖在头顶上，隔空托引：掀盖、封炉、开盖取丹、掀盖出渣。
    ALCHEMY_LID_RAISE("alchemy_lid_raise", 30),
    ALCHEMY_LID_LOWER("alchemy_lid_lower", 30),
    ALCHEMY_DING_TAKE("alchemy_ding_take", 36),
    ALCHEMY_DING_FAIL("alchemy_ding_fail", 30),
    /**
     * 江湖往来（搭话）里玩家自己的两个动作：右键搭话成功时抬手打招呼 20 刻，点「告辞」关窗时抱拳告辞 24 刻。
     * _held 是做动作的那只手拿着东西（腕不翻、拳不松），_off 是换左手做（右臂伤了）。
     */
    SOCIAL_HAIL("social_hail", 20),
    SOCIAL_HAIL_OFF("social_hail_off", 20),
    SOCIAL_HAIL_HELD("social_hail_held", 20),
    SOCIAL_HAIL_HELD_OFF("social_hail_held_off", 20),
    SOCIAL_PART("social_part", 24),
    SOCIAL_PART_OFF("social_part_off", 24),
    SOCIAL_PART_HELD("social_part_held", 24),
    SOCIAL_PART_HELD_OFF("social_part_held_off", 24),
    /** 求签：土地庙神龛前上香（两手举香、躬身一拜、右手插香、退半步）；摇签筒（两手捧筒前后摇三下、探出一支签、低头看住）。 */
    LOTS_SHRINE_INCENSE("lots_shrine_incense", 50),
    LOTS_TUBE_SHAKE("lots_tube_shake", 40),
    /** 白苇馆拜师：双手递拜帖（第 27 刻松手），单膝跪地行拜师礼；给传功老人上香（第 74 刻插稳松手）。 */
    PUPIL_PRESENT_CARD("pupil_present_card", 40),
    PUPIL_BOW_MASTER("pupil_bow_master", 70),
    PUPIL_OFFER_INCENSE("pupil_offer_incense", 100),
    // 揭榜（第一步）：揭榜文、举榜比对、交信物。
    PLAYER_TAKE_NOTICE("player_take_notice", 40),
    PLAYER_COMPARE_NOTICE("player_compare_notice", 45),
    PLAYER_PRESENT_PROOF("player_present_proof", 35);

    private final String id;
    private final int naturalDurationTicks;

    PlayerAnimationAction(String id) {
        this(id, 0);
    }

    PlayerAnimationAction(String id, int naturalDurationTicks) {
        this.id = id;
        this.naturalDurationTicks = naturalDurationTicks;
    }

    public String id() {
        return id;
    }

    /**
     * 一次性动作的资源时长，按服务端世界时钟取整到足以覆盖末帧的 tick 数。
     * 返回 0 表示动作必须由状态结束或玩法显式停止。
     */
    public int naturalDurationTicks() {
        return naturalDurationTicks;
    }

    public boolean naturallyEnds() {
        return naturalDurationTicks > 0;
    }

    /**
     * 动作资源是否已按验收规则交付并随 JAR 打包。未交付的动作保留目录项与显式接口，
     * 但原版调度不会请求它们，对应状态继续使用原版姿态。资源交付后从 PENDING 移除。
     */
    public boolean delivered() {
        return !PENDING.contains(this);
    }

    private static final java.util.Set<PlayerAnimationAction> PENDING = java.util.EnumSet.noneOf(PlayerAnimationAction.class);

    public static PlayerAnimationAction find(String id) {
        for (PlayerAnimationAction action : values()) {
            if (action.id.equals(id)) {
                return action;
            }
        }
        return null;
    }
}
