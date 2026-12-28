package dev.kizuna.playeranimation.animation;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.kizuna.playeranimation.model.BoneId;
import dev.kizuna.playeranimation.model.Joint;
import dev.kizuna.playeranimation.model.RigLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public record AnimationEntry(String id, String file, Mask mask, int priority, float blendIn,
                             float blendOut, Hand hand, boolean firstPerson, boolean firstPersonTorso,
                             AnimationClip clip, List<Window> impactWindows,
                             Float loopRegionStart, Float loopRegionEnd, boolean lookLayer,
                             ItemStates itemStates, ItemRotation itemRotation, List<AimWindow> aimWindows,
                             List<SwingWindow> swings, RegionClock regionClock, boolean upperWhileMoving,
                             ItemRotation itemOffset, FirstPersonOffset firstPersonOffset) {
    public enum RegionClock { SCRUB_ONLY, FREE_AND_SCRUB }

    public AnimationEntry(String id, String file, Mask mask, int priority, float blendIn,
                          float blendOut, Hand hand, boolean firstPerson, boolean firstPersonTorso,
                          AnimationClip clip, List<Window> impactWindows,
                          Float loopRegionStart, Float loopRegionEnd, boolean lookLayer,
                          ItemStates itemStates, ItemRotation itemRotation, List<AimWindow> aimWindows,
                          List<SwingWindow> swings, RegionClock regionClock, boolean upperWhileMoving) {
        this(id, file, mask, priority, blendIn, blendOut, hand, firstPerson, firstPersonTorso, clip,
                impactWindows, loopRegionStart, loopRegionEnd, lookLayer, itemStates, itemRotation,
                aimWindows, swings, regionClock, upperWhileMoving, null /* itemOffset */, null /* firstPersonOffset */);
    }

    public AnimationEntry(String id, String file, Mask mask, int priority, float blendIn,
                          float blendOut, Hand hand, boolean firstPerson, boolean firstPersonTorso,
                          AnimationClip clip, List<Window> impactWindows,
                          Float loopRegionStart, Float loopRegionEnd, boolean lookLayer,
                          ItemStates itemStates, ItemRotation itemRotation, List<AimWindow> aimWindows,
                          List<SwingWindow> swings) {
        this(id, file, mask, priority, blendIn, blendOut, hand, firstPerson, firstPersonTorso, clip,
                impactWindows, loopRegionStart, loopRegionEnd, lookLayer, itemStates, itemRotation,
                aimWindows, swings, RegionClock.SCRUB_ONLY, false /* upperWhileMoving */);
    }
    public AnimationEntry(String id, String file, Mask mask, int priority, float blendIn,
                          float blendOut, Hand hand, boolean firstPerson, AnimationClip clip) {
        this(id, file, mask, priority, blendIn, blendOut, hand, firstPerson, true, clip,
                List.of(), null, null, false, null, null, List.of(), List.of());
    }

    /** 人形专用的索引字段：持物、瞄准、第一人称、挥砍窗、看向层；非人形骨架的剪辑不准写。 */
    private static final Set<String> HUMANOID_ONLY_FIELDS = Set.of("aim_windows", "fpv_offset", "fpv_torso", "item_offset",
            "item_rotation", "item_states", "layer", "swings", "upper_while_moving");

    /** 这段剪辑用哪套骨架。 */
    public RigLayout rig() {
        return clip.rig();
    }

    /** 索引条目的骨架：可选字段 rig，不写就是人形。要在读剪辑之前知道，好按这套骨架认骨名。 */
    public static RigLayout rigOf(JsonObject raw) {
        if (!raw.has("rig")) {
            return RigLayout.HUMANOID;
        }
        String name = JsonInput.string(raw, "rig");
        if (name.isEmpty()) {
            throw new IllegalArgumentException("rig 不能为空串，人形不写这个字段");
        }
        return RigLayout.of(name);
    }

    private static void validateRig(JsonObject raw, String id, AnimationClip clip, Mask mask, Hand hand) {
        RigLayout rig = rigOf(raw);
        if (rig != clip.rig()) {
            throw new IllegalArgumentException("索引骨架 " + rig + " 与剪辑骨架 " + clip.rig() + " 不符: " + id);
        }
        if (rig == RigLayout.HUMANOID) {
            return;
        }
        // 四足等第一版只有全身动作：不分层、不持物、不进第一人称。
        if (mask != Mask.FULL || hand != Hand.NONE || JsonInput.bool(raw, "fpv")) {
            throw new IllegalArgumentException(rig + " 剪辑只能 mask full、hand none、fpv false: " + id);
        }
        for (String field : HUMANOID_ONLY_FIELDS) {
            if (raw.has(field)) {
                throw new IllegalArgumentException(rig + " 剪辑不能写人形字段 " + field + ": " + id);
            }
        }
    }

    /** 剪辑时间里的一段 [start, end]（秒）。 */
    public record Window(float start, float end) { }

    public enum Hand { MAIN, OFF, BOTH, NONE }
    public enum Mask {
        FULL, UPPER, LOWER, R_ARM, L_ARM, R_FINGERS, L_FINGERS;

        public boolean includes(Joint joint) {
            // 掩码按语义列举，避免 pelvis 的子树把上半身一起划入 lower。
            if (joint.socket()) {
                return false;
            }
            if (!(joint instanceof BoneId bone)) {
                // 非人形骨架只有全身遮罩（索引加载时已拒绝别的遮罩）。
                return this == FULL;
            }
            return switch (this) {
                case FULL -> true;
                case UPPER -> bone == BoneId.WAIST || bone == BoneId.CHEST || bone == BoneId.HEAD || bone.arm();
                case LOWER -> bone == BoneId.PELVIS || bone.skinPart().endsWith("leg");
                case R_ARM -> bone.skinPart().equals("r_arm");
                case L_ARM -> bone.skinPart().equals("l_arm");
                // 单手手指只接管拇指和两组手指，手掌与手腕仍听下层。
                case R_FINGERS -> bone == BoneId.R_THUMB || bone == BoneId.R_FINGERS_A || bone == BoneId.R_FINGERS_B;
                case L_FINGERS -> bone == BoneId.L_THUMB || bone == BoneId.L_FINGERS_A || bone == BoneId.L_FINGERS_B;
            };
        }
    }

    public static AnimationEntry parse(JsonObject raw, AnimationClip clip) {
        // 枚举值严格按契约拼写，错误交给加载器带文件路径记录。
        String id = JsonInput.string(raw, "id");
        if (!id.matches("[a-z0-9_./-]+")) {
            throw new IllegalArgumentException("无效动画 id: " + id);
        }
        String file = JsonInput.string(raw, "file");
        if (!file.startsWith("animations/") || !file.endsWith(".animation.json") || file.contains("..")) {
            throw new IllegalArgumentException("动画文件必须位于 animations/ 内: " + file);
        }
        Mask mask = switch (JsonInput.string(raw, "mask")) {
            case "full" -> Mask.FULL;
            case "upper" -> Mask.UPPER;
            case "lower" -> Mask.LOWER;
            case "r_arm" -> Mask.R_ARM;
            case "l_arm" -> Mask.L_ARM;
            case "r_fingers" -> Mask.R_FINGERS;
            case "l_fingers" -> Mask.L_FINGERS;
            default -> throw new IllegalArgumentException("未知 mask: " + raw.get("mask"));
        };
        Hand hand = switch (JsonInput.string(raw, "hand")) {
            case "main" -> Hand.MAIN;
            case "off" -> Hand.OFF;
            case "both" -> Hand.BOTH;
            case "none" -> Hand.NONE;
            default -> throw new IllegalArgumentException("未知 hand: " + raw.get("hand"));
        };
        int priority = JsonInput.integer(raw.get("priority"));
        List<Window> impact = readImpactWindows(raw, clip.duration());
        validateImpactAction(id, impact);
        Float loopStart = null;
        Float loopEnd = null;
        if (raw.has("loop_region")) {
            Window loop = readWindow(raw.get("loop_region"), "loop_region", clip.duration());
            loopStart = loop.start();
            loopEnd = loop.end();
        }
        ItemStates itemStates = readItemStates(raw, hand, clip.duration());
        ItemRotation itemRotation = readItemTrack(raw, hand, clip.duration(), "item_rotation");
        ItemRotation itemOffset = readItemTrack(raw, hand, clip.duration(), "item_offset");
        List<AimWindow> aimWindows = List.of();
        if (raw.has("aim_windows")) {
            aimWindows = AimWindow.parse(raw.get("aim_windows"), clip.duration());
        }
        List<SwingWindow> swings = List.of();
        if (raw.has("swings")) {
            swings = SwingWindow.parse(raw.get("swings"), clip.duration());
        }
        validateRig(raw, id, clip, mask, hand);
        return new AnimationEntry(id, file, mask, priority,
                JsonInput.nonnegative(raw, "blend_in"), JsonInput.nonnegative(raw, "blend_out"),
                hand, JsonInput.bool(raw, "fpv"), readFirstPersonTorso(raw), clip, impact,
                loopStart, loopEnd, readLookLayer(raw), itemStates, itemRotation, aimWindows, swings,
                readRegionClock(raw, clip, loopStart), readUpperWhileMoving(raw, mask), itemOffset,
                readFirstPersonOffset(raw, clip.duration()));
    }

    private static boolean readUpperWhileMoving(JsonObject raw, Mask mask) {
        // 缺省关：已有条目的取骨照旧。打开后按格挡的移动遮罩取骨，只有整段全身的条目有上身可退。
        if (!raw.has("upper_while_moving")) {
            return false;
        }
        boolean enabled = JsonInput.bool(raw, "upper_while_moving");
        if (enabled && mask != Mask.FULL) {
            throw new IllegalArgumentException("upper_while_moving 只能用于 mask 为 full 的动作");
        }
        return enabled;
    }

    private static RegionClock readRegionClock(JsonObject raw, AnimationClip clip, Float start) {
        // 自由播放只有持续保持剪辑能在起手之后无限回绕。
        boolean enabled = raw.has("free_loop_region") && JsonInput.bool(raw, "free_loop_region");
        if (!enabled) {
            return RegionClock.SCRUB_ONLY;
        }
        if (start == null || clip.loop() != AnimationClip.Loop.HOLD) {
            throw new IllegalArgumentException("free_loop_region 需要保持剪辑和 loop_region");
        }
        return RegionClock.FREE_AND_SCRUB;
    }

    private static boolean readFirstPersonTorso(JsonObject raw) {
        // 缺省时全身第一人称照第三人称取躯干；只有写明 false 的剪辑在第一人称里不取胯、腰、胸、头。
        if (!raw.has("fpv_torso")) {
            return true;
        }
        return JsonInput.bool(raw, "fpv_torso");
    }

    private static FirstPersonOffset readFirstPersonOffset(JsonObject raw, float duration) {
        if (!raw.has("fpv_offset")) {
            return null;
        }
        return FirstPersonOffset.parse(raw.get("fpv_offset"), duration);
    }

    private static ItemStates readItemStates(JsonObject raw, Hand hand, float duration) {
        // 物品轨道只能绑定一只已明确的持物手，在资源加载边界校验。
        if (!raw.has("item_states")) {
            return null;
        }
        if (hand != Hand.MAIN && hand != Hand.OFF) {
            throw new IllegalArgumentException("item_states 只能用于 hand 为 main / off 的动作");
        }
        return ItemStates.parse(raw.get("item_states"), duration);
    }

    private static ItemRotation readItemTrack(JsonObject raw, Hand hand, float duration, String field) {
        // 挂点旋转、平移同样只绑定一只已明确的持物手：main 动右手挂点，off 动左手挂点，
        // 左撇子随剪辑镜像。
        if (!raw.has(field)) {
            return null;
        }
        if (hand != Hand.MAIN && hand != Hand.OFF) {
            throw new IllegalArgumentException(field + " 只能用于 hand 为 main / off 的动作");
        }
        return ItemRotation.parse(raw.get(field), duration, field);
    }

    private static List<Window> readImpactWindows(JsonObject raw, float duration) {
        // 单段写 [start,end]，多击的式写 [[start,end], ...]；多段按时间先后、互不重叠。
        if (!raw.has("impact_window")) {
            return List.of();
        }
        var value = raw.get("impact_window");
        if (!value.isJsonArray() || value.getAsJsonArray().isEmpty()) {
            throw new IllegalArgumentException("impact_window 必须为 [start,end] 或 [[start,end], ...]");
        }
        var array = value.getAsJsonArray();
        if (!array.get(0).isJsonArray()) {
            return List.of(readWindow(value, "impact_window", duration));
        }
        List<Window> windows = new ArrayList<>();
        for (var item : array) {
            Window window = readWindow(item, "impact_window", duration);
            if (!windows.isEmpty() && windows.get(windows.size() - 1).end() > window.start()) {
                throw new IllegalArgumentException("impact_window 各段必须按时间先后且互不重叠");
            }
            windows.add(window);
        }
        return List.copyOf(windows);
    }

    private static Window readWindow(JsonElement value, String key, float duration) {
        // 打击段与循环区共用有限数与时长校验。
        if (!value.isJsonArray() || value.getAsJsonArray().size() != 2) {
            throw new IllegalArgumentException(key + " 必须为 [start,end]");
        }
        var endpoints = value.getAsJsonArray();
        float start = endpoints.get(0).getAsFloat();
        float end = endpoints.get(1).getAsFloat();
        if (!Float.isFinite(start) || !Float.isFinite(end) || start < 0 || start >= end || end > duration) {
            throw new IllegalArgumentException(key + " 超出动画时长");
        }
        return new Window(start, end);
    }

    private static void validateImpactAction(String id, List<Window> impact) {
        // 只有已有接触语义的动作允许声明打击窗口，避免其他动画绕过混合规则。
        if (!impact.isEmpty() && !Set.of("attack_main", "attack_off", "mine_main", "mine_off",
                "door_breaker_knock", "door_breaker_knock_off",
                "door_breaker_cleave", "door_breaker_cleave_off",
                "door_breaker_ram", "door_breaker_ram_off",
                "door_breaker_hook", "door_breaker_hook_off",
                "door_breaker_close", "door_breaker_close_off",
                "door_breaker_chain", "door_breaker_chain_off",
                "door_breaker_finale", "door_breaker_finale_off",
                "changbing_chuo", "changbing_chuo_off",
                "changbing_sao", "changbing_sao_off",
                "changbing_tiao", "changbing_tiao_off",
                "changbing_huishen", "changbing_huishen_off",
                "wayfarer_bow_strike", "wayfarer_bow_strike_off",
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
                "peddler_snap_kick", "peddler_push_kick", "peddler_roundhouse", "peddler_triple_kick",
                "peddler_mule_kick", "peddler_flying_kick", "peddler_axe_kick", "peddler_whirlwind",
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
                "yunxi_wind_thrust", "yunxi_wind_thrust_off", "yunxi_moon_lift", "yunxi_moon_lift_off",
                "yunxi_cloud_cleaver", "yunxi_cloud_cleaver_off",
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
                // 长兵器左键送远（long_reach 组）
                "spear_lunge", "spear_lunge_off",
                "spear_lunge_near", "spear_lunge_near_off",
                "attack_staff", "attack_staff_off",
                "attack_staff_near", "attack_staff_near_off",
                "attack_longaxe", "attack_longaxe_off",
                "attack_longaxe_near", "attack_longaxe_near_off",
                // 完：长兵器左键
                "changbing_chuo_huagan", "changbing_chuo_huagan_off",
                "changbing_chuo_tabu", "changbing_chuo_tabu_off",
                "changbing_chuo_huidian", "changbing_chuo_huidian_off",
                "changbing_chuo_dianxi", "changbing_chuo_dianxi_off",
                "changbing_tiao_shudun", "changbing_tiao_shudun_off",
                "changbing_chuo_suohou", "changbing_chuo_suohou_off",
                "changbing_huishen_chema", "changbing_huishen_chema_off",
                "changbing_sao_tiedi", "changbing_sao_tiedi_off",
                "changbing_lun", "changbing_lun_off",
                "dao_pumo_beipai", "dao_pumo_beipai_off",
                "dao_xiepi_yaza", "dao_xiepi_yaza_off",
                "dao_tiedi_huansao", "dao_tiedi_huansao_off",
                "dao_cebai_jiehou", "dao_cebai_jiehou_off",
                "dao_puliao_kangzhuang", "dao_puliao_kangzhuang_off",
                "dao_dinghuan", "dao_dinghuan_off",
                "quanjiao_zhiquan_daofu", "quanjiao_zhiquan_daofu_off",
                "quanjiao_zhiquan_chonghe", "quanjiao_zhiquan_chonghe_off",
                "quanjiao_baiquan_hengbai", "quanjiao_baiquan_hengbai_off",
                "quanjiao_dian_zuanye", "quanjiao_dian_zuanye_off",
                "dao_houliao_dicao", "dao_houliao_dicao_off",
                "dao_pumo_fanmo", "dao_pumo_fanmo_off",
                "dao_puliao_tiaohou", "dao_puliao_tiaohou_off",
                "quanjiao_tuizhang_tiexiong", "quanjiao_tuizhang_tiexiong_off",
                "quanjiao_tuizhang_shuangan", "quanjiao_tuizhang_shuangan_off",
                "quanjiao_pizhang_pailei", "quanjiao_pizhang_pailei_off",
                "quanjiao_tuizhang_fanan", "quanjiao_tuizhang_fanan_off",
                "quanjiao_tuizhang_hezhang", "quanjiao_tuizhang_hezhang_off",
                "quanjiao_baiquan_sanzhuang", "quanjiao_baiquan_sanzhuang_off",
                "quanjiao_dian_dianjian", "quanjiao_dian_dianjian_off",
                "quanjiao_dian_chuoxi", "quanjiao_dian_chuoxi_off",
                "quanjiao_dian_shuanglian", "quanjiao_dian_shuanglian_off",
                "quanjiao_dian_jiebei", "quanjiao_dian_jiebei_off",
                "quanjiao_dian_yuesuo", "quanjiao_dian_yuesuo_off",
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
                "quanjiao_zhua_banzhua", "quanjiao_zhua_banzhua_off",
                "quanjiao_zhua_guadi", "quanjiao_zhua_guadi_off",
                "quanjiao_dian_chuxiu", "quanjiao_dian_chuxiu_off",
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
                "undead_corpse_venom",
                // 山寨大头目流火四式、寒玉洞练功的人三掌：出手段各一窗。
                "ember_chop", "ember_chop_off",
                "ember_sweep", "ember_sweep_off",
                "ember_spin", "ember_spin_off",
                "ember_upcut", "ember_upcut_off",
                "ice_sit_push", "ice_sit_press", "ice_sit_backhand",
                // 真炁功法两条连招（苇间五剑、重脊四刀），每击一段窗口。
                "weijian_zhenqi_chain", "weijian_zhenqi_chain_off",
                "saber_zhenqi_chain", "saber_zhenqi_chain_off",
                // 渡舷五枪：点膝、挑盾、锁喉、回刺、绕劈各一窗。
                "ferry_zhenqi_chain", "ferry_zhenqi_chain_off",
                // 守院四棍：横推、立棍旁拨、沉膝重杵、过顶封拍各一窗。
                "gate_zhenqi_chain", "gate_zhenqi_chain_off",
                // 透腑四掌：暗吐、拍肋、双按、连拍三记各一窗。
                "through_zhenqi_chain",
                // 崩岳四锤：点胸、钩盾、崩地、旋锤各一窗。
                "hammer_zhenqi_chain", "hammer_zhenqi_chain_off",
                // 截脉指、藏鸩爪、千里腿的真炁连招：每一下各一窗。
                "seal_zhenqi_chain", "venom_zhenqi_chain", "legwork_zhenqi_chain",
                // 残页凑绝学：顿足生澜落脚、推浪送舟推到各一窗。
                "river_stomp_ring", "river_push_wave",
                // 练身卷蛙跳：蹬地起跳、落地压下各一窗。
                "frog_jump",
                "sleeve_arrow_fire", "sleeve_arrow_snap", "plum_dart_throw", "plum_dart_toss", "plum_dart_fan",
                "iron_lotus_flick", "locust_stone_hurl", "sleeve_arrow_fire_off", "sleeve_arrow_snap_off",
                "sleeve_arrow_fire_armed", "sleeve_arrow_fire_armed_off",
                // 劫掠兽四式（四足骨架，见 docs/animation-specs/ravager.md）：挑、顶角、蛮冲落地、践踏砸蹄。
                "ravager_toss", "ravager_gore", "ravager_charge", "ravager_trample",
                // 山狼（四足骨架，见 docs/animation-specs/mountain_wolf.md）：扑咬合口、撕扯甩头。
                "mountain_wolf_pounce", "mountain_wolf_rend",
                // 虎（白额虎王也用这套）、豹：扑、挥爪，虎另有掀、扫尾。
                "tiger_pounce", "tiger_swipe", "tiger_heave", "tiger_tail",
                "leopard_pounce", "leopard_swipe",
                // 豺、熊。
                "dhole_pounce", "dhole_rend", "bear_rend", "bear_swipe",
                "bear_slam",
                // 马科后踢。
                "horse_kick", "donkey_kick", "mule_kick",
                // 各匹马自己的后踢起。
                "aijiao_kick", "bailong_kick", "dayuan_kick", "dian_kick",
                "dilu_kick", "jueying_kick", "mongol_kick", "wuzhui_kick",
                "yema_mu_kick", "zhuifeng_kick",
                // 各匹马自己的后踢止。
                // 鹰、金雕（飞禽骨架）：抓、啄。
                "eagle_strike", "eagle_peck", "golden_eagle_strike", "golden_eagle_peck",
                // 蛇（蛇骨架）：扑咬、扫尾。
                "viper_strike", "dark_serpent_strike", "dark_serpent_tail").contains(id)) {
            throw new IllegalArgumentException("此动作不支持 impact_window: " + id);
        }
    }

    private static boolean readLookLayer(JsonObject raw) {
        // layer 只接受 look：视线叠加层由渲染器按视线角度取样并加到姿态上，不经过播放与同步。
        boolean lookLayer = false;
        if (raw.has("layer")) {
            String layer = JsonInput.string(raw, "layer");
            if (!layer.equals("look")) {
                throw new IllegalArgumentException("未知 layer: " + layer);
            }
            lookLayer = true;
        }
        return lookLayer;
    }
}
