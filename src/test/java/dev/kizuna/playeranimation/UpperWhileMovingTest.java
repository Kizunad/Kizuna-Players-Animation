package dev.kizuna.playeranimation;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.kizuna.playeranimation.animation.AnimationClip;
import dev.kizuna.playeranimation.animation.AnimationEntry;
import dev.kizuna.playeranimation.animation.AnimationPlayer;
import dev.kizuna.playeranimation.model.BoneId;
import dev.kizuna.playeranimation.model.Pose;
import dev.kizuna.playeranimation.model.Rig;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 索引字段 upper_while_moving（docs/asset-contract.md「索引条目」）：缺省关；打开后静止架势上整段生效，移动底层上只取上身。 */
class UpperWhileMovingTest {
    private static final String KEY = "animation.kizuna_players_animation.player.test";
    private static final String FLAG_ON = ",\"upper_while_moving\":true";
    private static final double SAMPLE_SECONDS = 0.5;
    private static final double ROTATION_TOLERANCE = 0.001;
    private static final int BASE_PRIORITY = 1;
    private static final int TECHNIQUE_PRIORITY = 24;
    /** 底层和式各自的右大腿、右前臂角度（度），取不同值才分得出哪一层接管了这根骨。 */
    private static final int BASE_THIGH = -20;
    private static final int BASE_FOREARM = -10;
    private static final int TECHNIQUE_THIGH = -40;
    private static final int TECHNIQUE_FOREARM = -60;
    private static final Set<String> SCABBARD_IDS = Set.of("grave_scabbard_don", "grave_scabbard_doff",
            "grave_scabbard_draw", "whetstone_grind", "whetstone_slip",
            "iron_hoop_sheath_draw", "iron_hoop_sheath_stow", "falling_star_sheath_draw",
            "falling_star_sheath_stow", "baleful_star_sheath_draw", "baleful_star_sheath_stow",
            "flowing_ember_yi_sheath_draw", "flowing_ember_yi_sheath_stow", "frost_letter_sheath_draw",
            "frost_letter_sheath_stow", "waking_thunder_sheath_draw", "waking_thunder_sheath_stow",
            "spring_mirror_sheath_draw", "spring_mirror_sheath_stow", "cold_halberd_sheath_draw",
            "cold_halberd_sheath_stow", "heat_halberd_sheath_draw", "heat_halberd_sheath_stow",
            "tide_bone_sheath_draw", "tide_bone_sheath_stow", "hip_sheath_don",
            "hip_sheath_doff");
    private static final Set<String> HIDDEN_WEAPON_IDS = Set.of("plum_dart_aim", "plum_dart_cock", "plum_dart_draw", "plum_dart_fan",
            "plum_dart_gather", "plum_dart_lower", "plum_dart_throw", "plum_dart_toss",
            "sleeve_arrow_aim", "sleeve_arrow_ease", "sleeve_arrow_fire", "sleeve_arrow_level",
            "sleeve_arrow_lower", "sleeve_arrow_raise", "sleeve_arrow_ready", "sleeve_arrow_snap",
            "locust_stone_draw", "locust_stone_aim", "locust_stone_hurl", "locust_stone_lower",
            "iron_lotus_draw", "iron_lotus_aim", "iron_lotus_flick", "iron_lotus_lower",
            "sleeve_arrow_raise_off", "sleeve_arrow_ready_off", "sleeve_arrow_level_off", "sleeve_arrow_aim_off",
            "sleeve_arrow_fire_off", "sleeve_arrow_snap_off", "sleeve_arrow_ease_off", "sleeve_arrow_lower_off",
            "sleeve_arrow_level_armed", "sleeve_arrow_aim_armed", "sleeve_arrow_fire_armed", "sleeve_arrow_ease_armed",
            "sleeve_arrow_level_armed_off", "sleeve_arrow_aim_armed_off", "sleeve_arrow_fire_armed_off", "sleeve_arrow_ease_armed_off",
            "draw_dart_pouch");
    private static final Set<String> DIVINE_NPC_IDS = Set.of(
            "ember_chop", "ember_chop_off",
            "ember_sweep", "ember_sweep_off",
            "ember_spin", "ember_spin_off",
            "ember_upcut", "ember_upcut_off",
            "ice_sit_push", "ice_sit_press", "ice_sit_backhand");
    private static final Set<String> RATTAN_SHIELD_IDS = Set.of("rattan_shield_raise", "rattan_shield_hold", "rattan_shield_hit", "rattan_shield_lower",
            "rattan_shield_raise_off", "rattan_shield_hold_off", "rattan_shield_hit_off", "rattan_shield_lower_off");
    private static final Set<String> CROSSBOW_IDS = Set.of(
            "hand_crossbow_hold", "hand_crossbow_hold_off", "hand_crossbow_charge", "hand_crossbow_charge_off",
            "hand_crossbow_fire", "hand_crossbow_fire_off",
            "repeating_crossbow_hold", "repeating_crossbow_hold_off", "repeating_crossbow_load", "repeating_crossbow_load_off",
            "repeating_crossbow_fire", "repeating_crossbow_fire_off",
            "hunting_bow_draw", "hunting_bow_draw_off");
    private static final Set<String> ACCESSORY_DRAW_IDS = Set.of("draw_sword_case", "draw_bow", "draw_crossbow",
            "draw_tool_roll", "draw_food_pouch", "draw_medicine_case", "draw_spear_strap",
            "draw_tool_roll_beside", "draw_food_pouch_beside");
    private static final Set<String> SWORD_IDS = Set.of(
            "piglin_sword_wind_around", "piglin_sword_wind_around_off",
            "piglin_sword_quiver", "piglin_sword_quiver_off",
            "quanjiao_zhiquan", "quanjiao_zhiquan_off",
            "quanjiao_baiquan", "quanjiao_baiquan_off",
            "quanjiao_shanggou", "quanjiao_shanggou_off",
            "quanjiao_tuizhang", "quanjiao_tuizhang_off",
            "quanjiao_pizhang", "quanjiao_pizhang_off",
            "quanjiao_zhouji", "quanjiao_zhouji_off",
            "quanjiao_zhua", "quanjiao_zhua_off",
            "quanjiao_dian", "quanjiao_dian_off",
            "piglin_sword_spring_back", "piglin_sword_spring_back_off",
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
            // 长兵器左键送远（long_reach 组）
            "spear_lunge", "spear_lunge_off",
            "spear_lunge_near", "spear_lunge_near_off",
            // 完：长兵器左键
            "changbing_chuo_huagan", "changbing_chuo_huagan_off",
            "changbing_chuo_tabu", "changbing_chuo_tabu_off",
            "changbing_chuo_huidian", "changbing_chuo_huidian_off",
            "piglin_sword_coil", "piglin_sword_coil_off", "piglin_sword_molten", "piglin_sword_molten_off",
            "wj_chuanwei", "wj_chuanwei_off",
            "wj_dianshui", "wj_dianshui_off",
            "wj_tanwei", "wj_tanwei_off",
            "wj_cigen", "wj_cigen_off",
            "wj_pengjian", "wj_pengjian_off",
            "wj_fenwei", "wj_fenwei_off",
            "wj_juanye", "wj_juanye_off",
            "wj_tieshui", "wj_tieshui_off",
            "wj_huifeng", "wj_huifeng_off",
            "wj_baiwei", "wj_baiwei_off",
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
            "piglin_sword_gold_splash", "piglin_sword_gold_splash_off",
            "changbing_chuo", "changbing_chuo_off",
            "changbing_sao", "changbing_sao_off",
            "changbing_tiao", "changbing_tiao_off",
            "changbing_huishen", "changbing_huishen_off",
            "yunxi_wind_thrust", "yunxi_wind_thrust_off",
            "yunxi_moon_lift", "yunxi_moon_lift_off",
            "yunxi_cloud_cleaver", "yunxi_cloud_cleaver_off",
            "yunxi_flash_parry", "yunxi_flash_parry_off",
            "yunxi_flash_parry_hit", "yunxi_flash_parry_hit_off",
            "yunxi_flash_parry_lower", "yunxi_flash_parry_lower_off",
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
                "taiji_baojian_guiyuan", "taiji_baojian_guiyuan_off");

    private static AnimationClip clip(int thigh, int forearm) {
        JsonObject document = JsonParser.parseString("{\"format_version\":\"1.8.0\",\"animations\":{\"" + KEY
                + "\":{\"animation_length\":1,\"bones\":{\"r_thigh\":{\"rotation\":[" + thigh + ",0,0]},"
                + "\"r_forearm\":{\"rotation\":[" + forearm + ",0,0]}}}}}").getAsJsonObject();
        return AnimationClip.parse(document, KEY, error -> { throw new AssertionError(error); });
    }

    private static JsonObject raw(String id, String mask, int priority, String extra) {
        return JsonParser.parseString("{\"id\":\"" + id + "\",\"file\":\"animations/" + id + ".animation.json\","
                + "\"mask\":\"" + mask + "\",\"priority\":" + priority + ",\"blend_in\":0,\"blend_out\":0,"
                + "\"hand\":\"none\",\"fpv\":false" + extra + "}").getAsJsonObject();
    }

    private static AnimationEntry base(String id) {
        return AnimationEntry.parse(raw(id, "full", BASE_PRIORITY, ""), clip(BASE_THIGH, BASE_FOREARM));
    }

    private static AnimationEntry technique(String extra) {
        return AnimationEntry.parse(raw("piglin_sword_wind_around", "full", TECHNIQUE_PRIORITY, extra),
                clip(TECHNIQUE_THIGH, TECHNIQUE_FOREARM));
    }

    /** 先播底层（可为空）再播式，取同一时刻的姿态。 */
    private static Pose[] sample(AnimationEntry under, AnimationEntry over, boolean crouching) {
        AnimationPlayer player = new AnimationPlayer();
        if (under != null) {
            player.play(under, 0, false /* leftHanded */);
        }
        player.play(over, 0, false /* leftHanded */);
        return player.sample(Rig.zeroPose(), SAMPLE_SECONDS, false /* firstPerson */, crouching);
    }

    private static Pose bone(Pose[] pose, BoneId bone) {
        return pose[bone.ordinal()];
    }

    @Test
    void absentFieldStaysOffAndOnlyABooleanOnAFullMaskIsAccepted() {
        AnimationClip overlay = clip(TECHNIQUE_THIGH, TECHNIQUE_FOREARM);
        assertFalse(AnimationEntry.parse(raw("plain", "full", TECHNIQUE_PRIORITY, ""), overlay).upperWhileMoving());
        assertFalse(AnimationEntry.parse(raw("plain", "full", TECHNIQUE_PRIORITY, ",\"upper_while_moving\":false"),
                overlay).upperWhileMoving());
        assertTrue(AnimationEntry.parse(raw("plain", "full", TECHNIQUE_PRIORITY, FLAG_ON), overlay).upperWhileMoving());
        assertThrows(IllegalArgumentException.class, () -> AnimationEntry.parse(
                raw("plain", "full", TECHNIQUE_PRIORITY, ",\"upper_while_moving\":\"true\""), overlay));
        assertThrows(IllegalArgumentException.class, () -> AnimationEntry.parse(
                raw("plain", "upper", TECHNIQUE_PRIORITY, FLAG_ON), overlay));
    }

    @Test
    void flaggedClipYieldsLegsToMovingBasesAndOwnsThemOnTheStillStance() {
        AnimationEntry flagged = technique(FLAG_ON);
        Pose[] alone = sample(null, flagged, false /* crouching */);
        AnimationEntry walk = base("stance_walk_forward");
        Pose[] walking = sample(null, walk, false /* crouching */);
        // 走路底层上：腿听底层，手臂照式。
        Pose[] onWalk = sample(walk, flagged, false /* crouching */);
        assertEquals(bone(walking, BoneId.R_THIGH), bone(onWalk, BoneId.R_THIGH));
        assertEquals(bone(alone, BoneId.R_FOREARM), bone(onWalk, BoneId.R_FOREARM));
        // 原版移动底层同样只取上身。
        Pose[] onVanillaWalk = sample(base("walk"), flagged, false /* crouching */);
        assertEquals(bone(walking, BoneId.R_THIGH), bone(onVanillaWalk, BoneId.R_THIGH));
        // 潜行时腿留给原版姿态。
        Pose[] crouched = sample(null, flagged, true /* crouching */);
        assertEquals(bone(Rig.zeroPose(), BoneId.R_THIGH), bone(crouched, BoneId.R_THIGH));
        assertEquals(bone(alone, BoneId.R_FOREARM), bone(crouched, BoneId.R_FOREARM));
        // 静止架势上整段生效。
        Pose[] onStance = sample(base("stance_idle"), flagged, false /* crouching */);
        assertEquals(bone(alone, BoneId.R_THIGH), bone(onStance, BoneId.R_THIGH));
        assertEquals(bone(alone, BoneId.R_FOREARM), bone(onStance, BoneId.R_FOREARM));
    }

    @Test
    void withoutTheFieldAFullClipStillOwnsTheLegsOnAMovingBase() {
        AnimationEntry plain = technique("");
        Pose[] alone = sample(null, plain, false /* crouching */);
        Pose[] onWalk = sample(base("stance_walk_forward"), plain, false /* crouching */);
        assertEquals(bone(alone, BoneId.R_THIGH), bone(onWalk, BoneId.R_THIGH));
        assertEquals(bone(alone, BoneId.R_FOREARM), bone(onWalk, BoneId.R_FOREARM));
    }

    @Test
    void lungingReedClipsKeepTheirOwnLegsWhileMoving() throws Exception {
        // 跃波进刺、穿梭平抹冲出去时玩家本来就在移动：跃步和抹冲步就是这两式的动作，腿不能让给走路。
        for (String id : List.of("wj_yuebo", "wj_yuebo_off", "wj_chuansuo", "wj_chuansuo_off")) {
            AnimationEntry entry = SwingProbe.entry(id);
            Pose[] alone = sample(null, entry, false /* crouching */);
            Pose[] onWalk = sample(base("stance_walk_forward"), entry, false /* crouching */);
            assertSameRotation(bone(alone, BoneId.R_THIGH), bone(onWalk, BoneId.R_THIGH), id);
            assertSameRotation(bone(alone, BoneId.L_THIGH), bone(onWalk, BoneId.L_THIGH), id);
        }
    }

    private static void assertSameRotation(Pose expected, Pose actual, String id) {
        // 底层先被整根盖掉再混，浮点末位会差一点；走路的腿差着几十度，这个容差分得开。
        assertEquals(expected.rotation().x(), actual.rotation().x(), ROTATION_TOLERANCE, id);
        assertEquals(expected.rotation().y(), actual.rotation().y(), ROTATION_TOLERANCE, id);
        assertEquals(expected.rotation().z(), actual.rotation().z(), ROTATION_TOLERANCE, id);
    }

    @Test
    void shippedIndexTurnsTheFieldOnOnlyForSwordTechniquesAndScabbardUses() throws Exception {
        JsonObject index = JsonParser.parseString(Files.readString(SwingProbe.INDEX)).getAsJsonObject();
        Set<String> flagged = new TreeSet<>();
        for (var element : index.getAsJsonArray("animations")) {
            JsonObject entry = element.getAsJsonObject();
            if (entry.has("upper_while_moving")) {
                flagged.add(entry.get("id").getAsString());
            }
        }
        // 剑鞘与磨石五段（剑冢守墓人，12-10）：站着整段生效（挪重心、半蹲磨剑），走动中只取上身。
        var expected = new TreeSet<>(SWORD_IDS);
        expected.addAll(SCABBARD_IDS);
        // 挂件取用六段（BS3D 快捷栏）：站着整段生效，走动中只取上身。
        expected.addAll(ACCESSORY_DRAW_IDS);
        // 暗器 33 段（袖箭、梅花镖、铁莲子、飞蝗石、镖囊取镖）：站着整段生效，走动中只取上身。
        expected.addAll(HIDDEN_WEAPON_IDS);
        // 大头目四式、练功的人三掌：站着整段生效，走动中只取上身。
        expected.addAll(DIVINE_NPC_IDS);
        expected.addAll(RATTAN_SHIELD_IDS);
        // 弩和猎弓 14 段（手弩、十矢连弩、猎弓）：站着整段生效，走动中只取上身。
        expected.addAll(CROSSBOW_IDS);
        assertEquals(expected, flagged);
        for (String id : expected) {
            assertTrue(SwingProbe.entry(id).upperWhileMoving(), id);
        }
    }
}
