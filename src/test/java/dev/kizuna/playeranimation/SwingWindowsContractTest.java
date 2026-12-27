package dev.kizuna.playeranimation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.kizuna.playeranimation.animation.AnimationEntry;
import dev.kizuna.playeranimation.animation.AnimationPlayer;
import dev.kizuna.playeranimation.animation.SwingWindow;
import dev.kizuna.playeranimation.model.Skeleton;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 索引里的 swings 必须和从剪辑里量出来的一致：哪个部位、从几秒到几秒、轻还是重。
 * 量法：部位速度不低于 4 格每秒的连续一段算一次挥动（隔不到 0.08 秒的并成一段），最快处到 6 格每秒、
 * 持续 0.05 秒以上才记；最快处到 12 格每秒算重。
 * 普攻（attack_main、attack_off）另量 trail：最快处两边速度不低于它八分之一的那一截，只在这一截画风痕。
 * 流金剑按索引 phases 取发力段，剔除淡入。量法见资产契约的 swings 字段。
 * 每次运行都把量出来的结果写到 build/swing-windows.json，改了动作以后照它更新索引。
 */
class SwingWindowsContractTest {
    /** A 批（batchA，第 21–50 部 A 批七部书）各式的剪辑：主手 ID → 量的部位。 */
    private static final java.util.Map<String, List<String>> BATCH_A_PARTS = new java.util.LinkedHashMap<>();
    private static final java.util.Map<String, List<String>> BATCH_A_OFF_PARTS = new java.util.LinkedHashMap<>();
    private static final List<String> BATCH_A = new java.util.ArrayList<>();
    static {
        BATCH_A.add("gun_pi_tuishao");
        BATCH_A_PARTS.put("gun_pi_tuishao", List.of("main"));
        BATCH_A_OFF_PARTS.put("gun_pi_tuishao", List.of("off"));
        BATCH_A.add("gun_sao_zhuankua");
        BATCH_A_PARTS.put("gun_sao_zhuankua", List.of("main"));
        BATCH_A_OFF_PARTS.put("gun_sao_zhuankua", List.of("off"));
        BATCH_A.add("gun_chuo_chouba");
        BATCH_A_PARTS.put("gun_chuo_chouba", List.of("main"));
        BATCH_A_OFF_PARTS.put("gun_chuo_chouba", List.of("off"));
        BATCH_A.add("gun_wuhua_suibu");
        BATCH_A_PARTS.put("gun_wuhua_suibu", List.of("main"));
        BATCH_A_OFF_PARTS.put("gun_wuhua_suibu", List.of("off"));
        BATCH_A.add("gun_cheng_chenggao");
        BATCH_A_PARTS.put("gun_cheng_chenggao", List.of("main"));
        BATCH_A_OFF_PARTS.put("gun_cheng_chenggao", List.of("off"));
        BATCH_A.add("gun_wuhua_celun");
        BATCH_A_PARTS.put("gun_wuhua_celun", List.of("main"));
        BATCH_A_OFF_PARTS.put("gun_wuhua_celun", List.of("off"));
        BATCH_A.add("gun_wuhua_xuanding");
        BATCH_A_PARTS.put("gun_wuhua_xuanding", List.of("main"));
        BATCH_A_OFF_PARTS.put("gun_wuhua_xuanding", List.of("off"));
        BATCH_A.add("gun_liao_fenshui");
        BATCH_A_PARTS.put("gun_liao_fenshui", List.of("main"));
        BATCH_A_OFF_PARTS.put("gun_liao_fenshui", List.of("off"));
        BATCH_A.add("gun_xuan_dutou");
        BATCH_A_PARTS.put("gun_xuan_dutou", List.of("main"));
        BATCH_A_OFF_PARTS.put("gun_xuan_dutou", List.of("off"));
        BATCH_A.add("gun_tui_dengbu");
        BATCH_A_PARTS.put("gun_tui_dengbu", List.of("main"));
        BATCH_A_OFF_PARTS.put("gun_tui_dengbu", List.of("off"));
        BATCH_A.add("gun_bo_lizhu");
        BATCH_A_PARTS.put("gun_bo_lizhu", List.of("main"));
        BATCH_A_OFF_PARTS.put("gun_bo_lizhu", List.of("off"));
        BATCH_A.add("gun_chu_chenxi");
        BATCH_A_PARTS.put("gun_chu_chenxi", List.of("main"));
        BATCH_A_OFF_PARTS.put("gun_chu_chenxi", List.of("off"));
        BATCH_A.add("gun_pi_fengpai");
        BATCH_A_PARTS.put("gun_pi_fengpai", List.of("main"));
        BATCH_A_OFF_PARTS.put("gun_pi_fengpai", List.of("off"));
        BATCH_A.add("gun_chuo_tuibu");
        BATCH_A_PARTS.put("gun_chuo_tuibu", List.of("main"));
        BATCH_A_OFF_PARTS.put("gun_chuo_tuibu", List.of("off"));
        BATCH_A.add("gun_chuo_dianxi");
        BATCH_A_PARTS.put("gun_chuo_dianxi", List.of("main"));
        BATCH_A_OFF_PARTS.put("gun_chuo_dianxi", List.of("off"));
        BATCH_A.add("gun_liao_dianjian");
        BATCH_A_PARTS.put("gun_liao_dianjian", List.of("main"));
        BATCH_A_OFF_PARTS.put("gun_liao_dianjian", List.of("off"));
        BATCH_A.add("gun_chuo_daoba");
        BATCH_A_PARTS.put("gun_chuo_daoba", List.of("main"));
        BATCH_A_OFF_PARTS.put("gun_chuo_daoba", List.of("off"));
        BATCH_A.add("quanjiao_zhua_banzhua");
        BATCH_A_PARTS.put("quanjiao_zhua_banzhua", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_zhua_banzhua", List.of("l_hand"));
        BATCH_A.add("quanjiao_zhua_guadi");
        BATCH_A_PARTS.put("quanjiao_zhua_guadi", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_zhua_guadi", List.of("l_hand"));
        BATCH_A.add("quanjiao_dian_chuxiu");
        BATCH_A_PARTS.put("quanjiao_dian_chuxiu", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_dian_chuxiu", List.of("l_hand"));
        BATCH_A.add("quanjiao_zhua_fumian");
        BATCH_A_PARTS.put("quanjiao_zhua_fumian", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_zhua_fumian", List.of("l_hand"));
        BATCH_A.add("quanjiao_zhua_yangshou");
        BATCH_A_PARTS.put("quanjiao_zhua_yangshou", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_zhua_yangshou", List.of("l_hand"));
        BATCH_A.add("quanjiao_zhua_hekou");
        BATCH_A_PARTS.put("quanjiao_zhua_hekou", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_zhua_hekou", List.of("l_hand"));
        BATCH_A.add("quanjiao_zhua_raowan");
        BATCH_A_PARTS.put("quanjiao_zhua_raowan", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_zhua_raowan", List.of("l_hand"));
        BATCH_A.add("quanjiao_baiquan_luannao");
        BATCH_A_PARTS.put("quanjiao_baiquan_luannao", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_baiquan_luannao", List.of("l_hand"));
        BATCH_A.add("quanjiao_zhua_chenjian");
        BATCH_A_PARTS.put("quanjiao_zhua_chenjian", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_zhua_chenjian", List.of("l_hand"));
        BATCH_A.add("quanjiao_zhua_ningwan");
        BATCH_A_PARTS.put("quanjiao_zhua_ningwan", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_zhua_ningwan", List.of("l_hand"));
        BATCH_A.add("quanjiao_zhua_jiuling");
        BATCH_A_PARTS.put("quanjiao_zhua_jiuling", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_zhua_jiuling", List.of("l_hand"));
        BATCH_A.add("quanjiao_dian_ningzhi");
        BATCH_A_PARTS.put("quanjiao_dian_ningzhi", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_dian_ningzhi", List.of("l_hand"));
        BATCH_A.add("quanjiao_dian_tanzhi");
        BATCH_A_PARTS.put("quanjiao_dian_tanzhi", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_dian_tanzhi", List.of("l_hand"));
        BATCH_A.add("quanjiao_tuizhang_fubing");
        BATCH_A_PARTS.put("quanjiao_tuizhang_fubing", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_tuizhang_fubing", List.of("l_hand"));
        BATCH_A.add("quanjiao_dian_xunbi");
        BATCH_A_PARTS.put("quanjiao_dian_xunbi", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_dian_xunbi", List.of("l_hand"));
        BATCH_A.add("quanjiao_dian_ningqi");
        BATCH_A_PARTS.put("quanjiao_dian_ningqi", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_dian_ningqi", List.of("l_hand"));
        BATCH_A.add("quanjiao_dian_shanbei");
        BATCH_A_PARTS.put("quanjiao_dian_shanbei", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_dian_shanbei", List.of("l_hand"));
        BATCH_A.add("quanjiao_dian_kouding");
        BATCH_A_PARTS.put("quanjiao_dian_kouding", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_dian_kouding", List.of("l_hand"));
        BATCH_A.add("quanjiao_dian_dianjian");
        BATCH_A_PARTS.put("quanjiao_dian_dianjian", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_dian_dianjian", List.of("l_hand"));
        BATCH_A.add("quanjiao_dian_chuoxi");
        BATCH_A_PARTS.put("quanjiao_dian_chuoxi", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_dian_chuoxi", List.of("l_hand"));
        BATCH_A.add("quanjiao_dian_shuanglian");
        BATCH_A_PARTS.put("quanjiao_dian_shuanglian", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_dian_shuanglian", List.of("l_hand"));
        BATCH_A.add("quanjiao_dian_jiebei");
        BATCH_A_PARTS.put("quanjiao_dian_jiebei", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_dian_jiebei", List.of("l_hand"));
        BATCH_A.add("quanjiao_dian_yuesuo");
        BATCH_A_PARTS.put("quanjiao_dian_yuesuo", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_dian_yuesuo", List.of("l_hand"));
        BATCH_A.add("quanjiao_tuizhang_tiexiong");
        BATCH_A_PARTS.put("quanjiao_tuizhang_tiexiong", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_tuizhang_tiexiong", List.of("l_hand"));
        BATCH_A.add("quanjiao_tuizhang_shuangan");
        BATCH_A_PARTS.put("quanjiao_tuizhang_shuangan", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_tuizhang_shuangan", List.of("l_hand"));
        BATCH_A.add("quanjiao_pizhang_pailei");
        BATCH_A_PARTS.put("quanjiao_pizhang_pailei", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_pizhang_pailei", List.of("l_hand"));
        BATCH_A.add("quanjiao_tuizhang_fanan");
        BATCH_A_PARTS.put("quanjiao_tuizhang_fanan", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_tuizhang_fanan", List.of("l_hand"));
        BATCH_A.add("quanjiao_tuizhang_hezhang");
        BATCH_A_PARTS.put("quanjiao_tuizhang_hezhang", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_tuizhang_hezhang", List.of("l_hand"));
        BATCH_A.add("quanjiao_baiquan_sanzhuang");
        BATCH_A_PARTS.put("quanjiao_baiquan_sanzhuang", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_baiquan_sanzhuang", List.of("l_hand"));
        BATCH_A.add("dao_houliao_dicao");
        BATCH_A_PARTS.put("dao_houliao_dicao", List.of("main"));
        BATCH_A_OFF_PARTS.put("dao_houliao_dicao", List.of("off"));
        BATCH_A.add("dao_pumo_fanmo");
        BATCH_A_PARTS.put("dao_pumo_fanmo", List.of("main"));
        BATCH_A_OFF_PARTS.put("dao_pumo_fanmo", List.of("off"));
        BATCH_A.add("dao_puliao_tiaohou");
        BATCH_A_PARTS.put("dao_puliao_tiaohou", List.of("main"));
        BATCH_A_OFF_PARTS.put("dao_puliao_tiaohou", List.of("off"));
        BATCH_A.add("quanjiao_dian_zuanye");
        BATCH_A_PARTS.put("quanjiao_dian_zuanye", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_dian_zuanye", List.of("l_hand"));
        BATCH_A.add("quanjiao_zhiquan_daofu");
        BATCH_A_PARTS.put("quanjiao_zhiquan_daofu", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_zhiquan_daofu", List.of("l_hand"));
        BATCH_A.add("quanjiao_zhiquan_chonghe");
        BATCH_A_PARTS.put("quanjiao_zhiquan_chonghe", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_zhiquan_chonghe", List.of("l_hand"));
        BATCH_A.add("quanjiao_baiquan_hengbai");
        BATCH_A_PARTS.put("quanjiao_baiquan_hengbai", List.of("r_hand"));
        BATCH_A_OFF_PARTS.put("quanjiao_baiquan_hengbai", List.of("l_hand"));
        BATCH_A.add("dao_pumo_beipai");
        BATCH_A_PARTS.put("dao_pumo_beipai", List.of("main"));
        BATCH_A_OFF_PARTS.put("dao_pumo_beipai", List.of("off"));
        BATCH_A.add("dao_xiepi_yaza");
        BATCH_A_PARTS.put("dao_xiepi_yaza", List.of("main"));
        BATCH_A_OFF_PARTS.put("dao_xiepi_yaza", List.of("off"));
        BATCH_A.add("dao_tiedi_huansao");
        BATCH_A_PARTS.put("dao_tiedi_huansao", List.of("main"));
        BATCH_A_OFF_PARTS.put("dao_tiedi_huansao", List.of("off"));
        BATCH_A.add("dao_cebai_jiehou");
        BATCH_A_PARTS.put("dao_cebai_jiehou", List.of("main"));
        BATCH_A_OFF_PARTS.put("dao_cebai_jiehou", List.of("off"));
        BATCH_A.add("dao_puliao_kangzhuang");
        BATCH_A_PARTS.put("dao_puliao_kangzhuang", List.of("main"));
        BATCH_A_OFF_PARTS.put("dao_puliao_kangzhuang", List.of("off"));
        BATCH_A.add("dao_dinghuan");
        BATCH_A_PARTS.put("dao_dinghuan", List.of("main"));
        BATCH_A_OFF_PARTS.put("dao_dinghuan", List.of("off"));
        BATCH_A.add("changbing_chuo_dianxi");
        BATCH_A_PARTS.put("changbing_chuo_dianxi", List.of("main"));
        BATCH_A_OFF_PARTS.put("changbing_chuo_dianxi", List.of("off"));
        BATCH_A.add("changbing_tiao_shudun");
        BATCH_A_PARTS.put("changbing_tiao_shudun", List.of("main"));
        BATCH_A_OFF_PARTS.put("changbing_tiao_shudun", List.of("off"));
        BATCH_A.add("changbing_chuo_suohou");
        BATCH_A_PARTS.put("changbing_chuo_suohou", List.of("main"));
        BATCH_A_OFF_PARTS.put("changbing_chuo_suohou", List.of("off"));
        BATCH_A.add("changbing_huishen_chema");
        BATCH_A_PARTS.put("changbing_huishen_chema", List.of("main"));
        BATCH_A_OFF_PARTS.put("changbing_huishen_chema", List.of("off"));
        BATCH_A.add("changbing_sao_tiedi");
        BATCH_A_PARTS.put("changbing_sao_tiedi", List.of("main"));
        BATCH_A_OFF_PARTS.put("changbing_sao_tiedi", List.of("off"));
        BATCH_A.add("changbing_lun");
        BATCH_A_PARTS.put("changbing_lun", List.of("main"));
        BATCH_A_OFF_PARTS.put("changbing_lun", List.of("off"));
        BATCH_A.add("changbing_chuo_huagan");
        BATCH_A_PARTS.put("changbing_chuo_huagan", List.of("main"));
        BATCH_A_OFF_PARTS.put("changbing_chuo_huagan", List.of("off"));
        BATCH_A.add("changbing_chuo_tabu");
        BATCH_A_PARTS.put("changbing_chuo_tabu", List.of("main"));
        BATCH_A_OFF_PARTS.put("changbing_chuo_tabu", List.of("off"));
        BATCH_A.add("changbing_chuo_huidian");
        BATCH_A_PARTS.put("changbing_chuo_huidian", List.of("main"));
        BATCH_A_OFF_PARTS.put("changbing_chuo_huidian", List.of("off"));
        // 真炁功法两条连招（苇间五剑、重脊四刀）：一条剪辑里多击，按 phases 各量一段。
        for (String id : List.of("weijian_zhenqi_chain", "saber_zhenqi_chain", "ferry_zhenqi_chain", "gate_zhenqi_chain",
                "hammer_zhenqi_chain")) {
            BATCH_A.add(id);
            BATCH_A_PARTS.put(id, List.of("main"));
            BATCH_A_OFF_PARTS.put(id, List.of("off"));
        }
    }
    private static final List<String> EMBER_FORMS = List.of("ember_chop", "ember_sweep", "ember_spin", "ember_upcut");
    private static final double EXTENT_SPEED = 4;
    private static final double QUALIFY_SPEED = 6;
    private static final double HEAVY_SPEED = 12;
    private static final double STRIKE_SHARE = 1.0 / 8;
    /** 剪辑开头从站姿摆进架势的那一下也很快，但不是挥击；一秒以上的剪辑不记从头开始的那一段。 */
    private static final double ENTRY_SECONDS = 0.02;
    private static final double LONG_CLIP_SECONDS = 1;
    /** 一晃而过、不到三个取样步的不记：画不出风痕，也不该有破风声。 */
    private static final double MIN_SECONDS = 0.05;
    /** 刚好三个取样步（如 20/60 − 17/60）在浮点里会比 0.05 小一点点，也算够长。 */
    private static final double ROUNDING = 1e-6;
    /** 索引里的秒数写到百分位，和量出来的差一个取样步以内都算一致。 */
    private static final double TOLERANCE = 0.02;
    private static final List<String> DOOR_MOVES =
            List.of("knock", "cleave", "ram", "hook", "sweep", "close", "chain", "finale");
    private static final List<String> KICKS = List.of("snap_kick", "push_kick", "roundhouse", "triple_kick",
            "mule_kick", "flying_kick", "axe_kick", "whirlwind");

    private static final List<String> FIST_MOVES = List.of("crushing_fist", "golem_lift", "shoulder_throw");
    private static final List<String> SWORD_MOVES =
            List.of("wind_around", "quiver", "spring_back", "coil", "molten", "gold_splash");
    private static final String SWORD_PREFIX = "piglin_sword_";
    private static final int SAMPLES_PER_TICK = 3;
    private static final int GUARD_RECOVERY_TICKS = 6;
    /** 成架、持守中、最后可守刻，以及跨过循环接缝后的离线取样。 */
    private static final List<Integer> GUARD_EXIT_TICKS = List.of(8, 10, 13, 17);

    /** trail 是只画风痕的那一截，null 表示整段都画。 */
    private record Measured(double start, double end, String part, String weight, SwingProbe.Window trail) { }

    @Test
    void indexSwingsMatchTheMeasuredMotion() throws Exception {
        Skeleton skeleton = DeliveredRigTest.skeleton(false /* slim */);
        Map<String, List<Measured>> measured = new LinkedHashMap<>();
        for (var clip : clips().entrySet()) {
            measured.put(clip.getKey(), measure(clip.getKey(), skeleton, clip.getValue()));
        }
        Files.createDirectories(Path.of("build"));
        Files.writeString(Path.of("build/swing-windows.json"), json(measured));
        for (var clip : measured.entrySet()) {
            List<SwingWindow> declared = SwingProbe.entry(clip.getKey()).swings();
            List<Measured> expected = clip.getValue();
            assertEquals(expected.size(), declared.size(), clip.getKey() + " 的 swings 段数和量出来的不一样：" + expected);
            for (int index = 0; index < expected.size(); index++) {
                Measured want = expected.get(index);
                SwingWindow got = declared.get(index);
                String where = clip.getKey() + " 第 " + (index + 1) + " 段，量出来是 " + want;
                assertEquals(want.part(), got.part().name().toLowerCase(Locale.ROOT), where);
                assertEquals(want.weight(), got.weight().name().toLowerCase(Locale.ROOT), where);
                assertTrue(Math.abs(want.start() - got.start()) <= TOLERANCE
                        && Math.abs(want.end() - got.end()) <= TOLERANCE, where);
                double from = want.trail() == null ? want.start() : want.trail().start();
                double to = want.trail() == null ? want.end() : want.trail().end();
                assertTrue(Math.abs(from - got.trailStart()) <= TOLERANCE
                        && Math.abs(to - got.trailEnd()) <= TOLERANCE, where);
            }
        }
    }

    @Test
    void trailIsOptionalAndStaysInsideItsSwing() {
        var plain = swing("");
        assertTrue(plain.trails(0.1f) && plain.trails(0.5f), "不写 trail 就整段都画");
        var narrow = swing(", \"trail\": [0.2, 0.3]");
        assertTrue(narrow.contains(0.1f) && !narrow.trails(0.1f), "起手照样算挥击，但不画风痕");
        assertTrue(narrow.trails(0.25f) && !narrow.trails(0.4f));
        for (String bad : List.of("[0.05, 0.3]", "[0.2, 0.6]", "[0.3, 0.2]", "[0.2]", "0.2")) {
            assertThrows(IllegalArgumentException.class, () -> swing(", \"trail\": " + bad), bad);
        }
    }

    private static SwingWindow swing(String extra) {
        String raw = "[{\"start\": 0.1, \"end\": 0.5, \"part\": \"main\", \"weight\": \"light\"" + extra + "}]";
        return SwingWindow.parse(com.google.gson.JsonParser.parseString(raw), 0.5f /* duration */).getFirst();
    }

    @Test
    void moltenHasNoSwingFromStance() throws Exception {
        // 施法没有发力段，测整条曲线才能发现抬剑、收剑的假挥击。
        var hands = Map.of("piglin_sword_molten", "main", "piglin_sword_molten_off", "off");
        var rigs = List.of(DeliveredRigTest.skeleton(false /* slim */), DeliveredRigTest.skeleton(true /* slim */));
        for (Skeleton skeleton : rigs) {
            for (var hand : hands.entrySet()) {
                AnimationEntry entry = SwingProbe.entry(hand.getKey());
                double[] speeds = SwingProbe.speedsFromStance(entry, skeleton, hand.getValue());
                for (var window : SwingProbe.windows(speeds, EXTENT_SPEED)) {
                    assertTrue(window.peak() < QUALIFY_SPEED || window.end() - window.start() < MIN_SECONDS - ROUNDING,
                            () -> entry.id() + " 从架势起播出现挥击 " + window);
                }
            }
        }
    }

    @Test
    void yunxiGuardSequenceHasNoSwing() throws Exception {
        var rigs = List.of(DeliveredRigTest.skeleton(false /* slim */), DeliveredRigTest.skeleton(true /* slim */));
        for (Skeleton rig : rigs) {
            for (String suffix : List.of("", "_off")) {
                for (String exit : List.of("_hit", "_lower")) {
                    for (int exitTick : GUARD_EXIT_TICKS) {
                        assertGuardSpeeds(rig, suffix, exit, exitTick * SAMPLES_PER_TICK);
                    }
                }
            }
        }
    }

    private static void assertGuardSpeeds(Skeleton rig, String suffix, String exit, int exitFrame) throws Exception {
        // 出口先叠在持守上，淡入满一刻后释放底层，避免交叉降权时露出站姿。
        double exitTime = exitFrame * SwingProbe.STEP;
        var guard = SwingProbe.entry("yunxi_flash_parry" + suffix);
        var recovery = SwingProbe.entry("yunxi_flash_parry" + exit + suffix);
        String part = suffix.isEmpty() ? "main" : "off";
        var player = new AnimationPlayer();
        player.play(SwingProbe.entry("stance_idle"), -1, false /* leftHanded */);
        player.play(guard, 0, false /* leftHanded */);
        var previous = SwingProbe.point(player, rig, part, 0);
        int fadeFrames = (int) Math.ceil(recovery.blendOut() / SwingProbe.STEP);
        double[] speeds = new double[exitFrame + GUARD_RECOVERY_TICKS * SAMPLES_PER_TICK + fadeFrames];
        for (int frame = 1; frame <= speeds.length; frame++) {
            double time = frame * SwingProbe.STEP;
            if (frame == exitFrame) {
                player.play(recovery, exitTime, false /* leftHanded */);
            }
            if (frame == exitFrame + SAMPLES_PER_TICK) {
                player.stop(guard.id(), time);
            }
            var next = SwingProbe.point(player, rig, part, time);
            speeds[frame - 1] = next.distance(previous) / SwingProbe.STEP;
            previous = next;
        }
        for (var window : SwingProbe.windows(speeds, EXTENT_SPEED)) {
            assertTrue(window.peak() < QUALIFY_SPEED || window.end() - window.start() < MIN_SECONDS - ROUNDING,
                    () -> recovery.id() + " 连续格剑出现挥击 " + window);
        }
    }

    private static Map<String, List<String>> clips() {
        // 要标挥击段的剪辑和各自要量的部位：兵器的式量兵器尖，腿法量两只脚，原版挥手兵器和空手各量一遍。
        Map<String, List<String>> clips = new LinkedHashMap<>();
        clips.put("attack_main", List.of("main", "r_hand"));
        clips.put("attack_off", List.of("off", "l_hand"));
        for (String move : DOOR_MOVES) {
            clips.put("door_breaker_" + move, List.of("main"));
            clips.put("door_breaker_" + move + "_off", List.of("off"));
        }
        clips.put("wayfarer_bow_strike", List.of("main"));
        clips.put("wayfarer_bow_strike_off", List.of("off"));
        // A 批（batchA）：每部书自己的剪辑，只在发力段量
        for (String id : BATCH_A) {
            clips.put(id, BATCH_A_PARTS.get(id));
            clips.put(id + "_off", BATCH_A_OFF_PARTS.get(id));
        }
        for (String kick : KICKS) {
            clips.put("peddler_" + kick, List.of("r_foot", "l_foot"));
        }
        // 袖手拳是空手的：量两只手。
        for (String move : FIST_MOVES) {
            clips.put("villager_" + move, List.of("r_hand", "l_hand"));
        }
        // 山寨大头目流火四式、寒玉洞练功的人三掌：只在打击窗里量（phases 是错峰用的窗，甩火那段不在刀到的时刻）。
        for (String id : EMBER_FORMS) {
            clips.put(id, List.of("main"));
            clips.put(id + "_off", List.of("off"));
        }
        clips.put("ice_sit_push", List.of("r_hand"));
        clips.put("ice_sit_press", List.of("r_hand"));
        clips.put("ice_sit_backhand", List.of("l_hand"));
        // 透腑四掌：一条剪辑六记，左右手都有，没有 _off；同样只在发力段量。
        clips.put("through_zhenqi_chain", List.of("r_hand", "l_hand"));
        // 截脉指、藏鸩爪的真炁连招同上；千里腿的量两只脚。
        clips.put("seal_zhenqi_chain", List.of("r_hand", "l_hand"));
        clips.put("venom_zhenqi_chain", List.of("r_hand", "l_hand"));
        clips.put("legwork_zhenqi_chain", List.of("r_foot", "l_foot"));
        clips.put("quanjiao_zhiquan", List.of("r_hand"));
        clips.put("quanjiao_zhiquan_off", List.of("l_hand"));
        clips.put("quanjiao_baiquan", List.of("r_hand"));
        clips.put("quanjiao_baiquan_off", List.of("l_hand"));
        clips.put("quanjiao_shanggou", List.of("r_hand"));
        clips.put("quanjiao_shanggou_off", List.of("l_hand"));
        clips.put("quanjiao_tuizhang", List.of("r_hand"));
        clips.put("quanjiao_tuizhang_off", List.of("l_hand"));
        clips.put("quanjiao_pizhang", List.of("r_hand"));
        clips.put("quanjiao_pizhang_off", List.of("l_hand"));
        clips.put("quanjiao_zhouji", List.of("r_hand"));
        clips.put("quanjiao_zhouji_off", List.of("l_hand"));
        clips.put("quanjiao_zhua", List.of("r_hand"));
        clips.put("quanjiao_zhua_off", List.of("l_hand"));
        clips.put("quanjiao_dian", List.of("r_hand"));
        clips.put("quanjiao_dian_off", List.of("l_hand"));
        clips.put("quanjiao_xizhuang", List.of("r_foot"));
        clips.put("quanjiao_xizhuang_off", List.of("l_foot"));
        clips.put("quanjiao_qiandeng", List.of("r_foot"));
        clips.put("quanjiao_qiandeng_off", List.of("l_foot"));
        clips.put("quanjiao_cechuai", List.of("r_foot"));
        clips.put("quanjiao_cechuai_off", List.of("l_foot"));
        clips.put("quanjiao_saotui", List.of("r_foot"));
        clips.put("quanjiao_saotui_off", List.of("l_foot"));
        for (String move : SWORD_MOVES) {
            clips.put("piglin_sword_" + move, List.of("main"));
            clips.put("piglin_sword_" + move + "_off", List.of("off"));
        }
        for (String move : List.of("chuanwei", "yuebo", "dianshui", "tanwei",
                "cigen", "pengjian", "fenwei", "juanye",
                "tieshui", "huifeng", "baiwei", "chuansuo",
                "hengzhou", "jiaolang", "chougao", "huishen",
                "raozhuang")) {
            clips.put("wj_" + move, List.of("main"));
            clips.put("wj_" + move + "_off", List.of("off"));
        }
        for (String move : List.of("duanchui", "gouyan", "bengdi", "hengzhuang",
                "puzhuang", "xuanzhen")) {
            clips.put("chui_" + move, List.of("main"));
            clips.put("chui_" + move + "_off", List.of("off"));
        }
        for (String move : List.of("xiepi", "houliao", "yexia", "dingpi",
                "tiedi", "chantou", "pumo", "cebai",
                "tuodao", "puliao", "fenliao", "xuansao",
                "titiao", "fanpi", "beiliao")) {
            clips.put("dao_" + move, List.of("main"));
            clips.put("dao_" + move + "_off", List.of("off"));
        }
        for (String move : List.of("held_thrust", "back_lift")) {
            clips.put("xunxi_" + move, List.of("main"));
            clips.put("xunxi_" + move + "_off", List.of("off"));
        }
        for (String move : List.of("wind_thrust", "moon_lift", "cloud_cleaver", "flash_parry",
                "flash_parry_lower", "flash_parry_hit", "shadow_return", "twin_pearls")) {
            clips.put("yunxi_" + move, List.of("main"));
            clips.put("yunxi_" + move + "_off", List.of("off"));
        }
        for (String move : List.of("chuo", "sao", "tiao", "huishen")) {
            clips.put("changbing_" + move, List.of("main"));
            clips.put("changbing_" + move + "_off", List.of("off"));
        }
        for (String move : List.of("yanzi_chaoshui", "huangfeng_rudong", "lingmao_bushu", "qingting_dianshui",
                "yanzi_ruchao", "fenghuang_zhanchi", "zuoyou_xuanfeng", "wulong_baiwei",
                "fengjuan_heye", "qinglong_tanzhao", "sheyan", "baiyuan_xianguo",
                "yunv_chuansuo", "baihu_jiaowei", "yutiao_longmen", "wulong_jiaozhu",
                "fengsao_meihua")) {
            clips.put("taiji_" + move, List.of("main"));
            clips.put("taiji_" + move + "_off", List.of("off"));
        }
        return clips;
    }

    private static List<Measured> measure(String id, Skeleton skeleton, List<String> parts) throws Exception {
        AnimationEntry entry = SwingProbe.entry(id);
        List<Measured> found = new ArrayList<>();
        for (String part : parts) {
            var speeds = SwingProbe.speeds(entry, skeleton, part);
            boolean batchA = BATCH_A.contains(id.endsWith("_off") ? id.substring(0, id.length() - 4) : id);
            if (batchA || id.startsWith(SWORD_PREFIX) || id.startsWith("yunxi_") || id.startsWith("changbing_") || id.startsWith("taiji_") || id.startsWith("through_")) {
                keepStrikePhases(speeds, strikePhases(id), entry.blendIn());
            }
            if (id.startsWith("ice_sit_") || EMBER_FORMS.contains(id.replace("_off", ""))) {
                var impact = SwingProbe.raw(id).getAsJsonArray("impact_window");
                keepStrikePhases(speeds, List.of(new double[] {impact.get(0).getAsDouble(), impact.get(1).getAsDouble()}), entry.blendIn());
            }
            if (id.startsWith("dao_")) {
                keepStrikePhases(speeds, strikePhases(id), entry.blendIn());
            }
            if (id.startsWith("chui_")) {
                keepStrikePhases(speeds, strikePhases(id), entry.blendIn());
            }
            if (id.startsWith("wj_")) {
                keepStrikePhases(speeds, strikePhases(id), entry.blendIn());
            }
            if (id.startsWith("quanjiao_")) {
                keepStrikePhases(speeds, strikePhases(id), entry.blendIn());
            }
            if (id.startsWith("xunxi_")) {
                keepStrikePhases(speeds, strikePhases(id), entry.blendIn());
            }
            for (SwingProbe.Window window : SwingProbe.windows(speeds, EXTENT_SPEED)) {
                if (!recorded(entry, window)) {
                    continue;
                }
                // 原版挥手很短但极快，按速度会全判成重；它只是普通一击，一律算轻。
                boolean heavy = window.peak() >= HEAVY_SPEED && !entry.id().startsWith("attack_");
                // 普攻从抬手到归位一直很快，整段都算挥击；风痕只画劈下去的那一截。
                boolean plain = entry.id().startsWith("attack_") && (part.equals("main") || part.equals("off"));
                found.add(new Measured(round(window.start()), round(Math.min(window.end(), entry.clip().duration())),
                        part, heavy ? "heavy" : "light",
                        plain ? strike(SwingProbe.speedsFromStance(entry, skeleton, part)) : null));
            }
        }
        found.sort(Comparator.comparingDouble(Measured::start));
        return found;
    }

    /** 从最快的那一刻往两边走，慢到最快处的 STRIKE_SHARE 以下为止：抬手到顶、劈到底各有这么一顿。
     * 从架势起量，和游戏里一样；从零姿势起量，头几帧要先甩回架势，抬手到顶那一顿就看不出来。 */
    private static SwingProbe.Window strike(double[] speeds) {
        int peak = 0;
        for (int step = 1; step < speeds.length; step++) {
            peak = speeds[step] > speeds[peak] ? step : peak;
        }
        double slow = speeds[peak] * STRIKE_SHARE;
        int start = peak;
        while (start > 0 && speeds[start - 1] >= slow) {
            start--;
        }
        int end = peak + 1;
        while (end < speeds.length && speeds[end] >= slow) {
            end++;
        }
        return new SwingProbe.Window(round(start * SwingProbe.STEP), round(end * SwingProbe.STEP), speeds[peak]);
    }

    private static boolean recorded(AnimationEntry entry, SwingProbe.Window window) {
        // 太慢或一晃而过的不记；一秒以上的剪辑不记从头开始的那一段（从站姿摆进架势）。
        if (window.peak() < QUALIFY_SPEED || window.end() - window.start() < MIN_SECONDS - ROUNDING) {
            return false;
        }
        boolean longClip = entry.clip().duration() > LONG_CLIP_SECONDS;
        return !longClip || window.start() >= ENTRY_SECONDS;
    }

    /**
     * 流金剑只在发力段量挥击，避免立剑、收势及物品握法复位触发破风声。
     * 发力段之外的速度记为零。量的时候从零姿势淡入，游戏里从架势起手没有那一下，淡入期间也记为零。
     */
    private static void keepStrikePhases(double[] speeds, List<double[]> phases, float blendIn) {
        for (int step = 0; step < speeds.length; step++) {
            double time = step * SwingProbe.STEP;
            boolean striking = false;
            for (double[] phase : phases) {
                striking |= phase[0] <= time && time < phase[1];
            }
            if (!striking || time < blendIn) {
                speeds[step] = 0;
            }
        }
    }

    /** 索引 phases 的各段 [开始秒, 结束秒]：数组元素写成 [开始, 结束] 或 {"start", "end", ...}。 */
    private static List<double[]> strikePhases(String id) throws Exception {
        List<double[]> phases = new ArrayList<>();
        for (JsonElement element : SwingProbe.raw(id).getAsJsonArray("phases")) {
            if (element.isJsonArray()) {
                JsonArray pair = element.getAsJsonArray();
                phases.add(new double[] {pair.get(0).getAsDouble(), pair.get(1).getAsDouble()});
            } else {
                JsonObject phase = element.getAsJsonObject();
                phases.add(new double[] {phase.get("start").getAsDouble(), phase.get("end").getAsDouble()});
            }
        }
        return phases;
    }

    private static double round(double seconds) {
        return Math.round(seconds * 100) / 100.0;
    }

    private static String json(Map<String, List<Measured>> measured) {
        StringBuilder out = new StringBuilder("{\n");
        var clips = new ArrayList<>(measured.entrySet());
        for (int index = 0; index < clips.size(); index++) {
            out.append("  \"").append(clips.get(index).getKey()).append("\": [");
            List<Measured> windows = clips.get(index).getValue();
            for (int window = 0; window < windows.size(); window++) {
                Measured one = windows.get(window);
                out.append(String.format(Locale.ROOT,
                        "%s{\"start\": %s, \"end\": %s, \"part\": \"%s\", \"weight\": \"%s\"%s}",
                        window == 0 ? "" : ", ", one.start(), one.end(), one.part(), one.weight(),
                        one.trail() == null ? "" : ", \"trail\": [" + one.trail().start() + ", "
                                + one.trail().end() + "]"));
            }
            out.append(index + 1 < clips.size() ? "],\n" : "]\n");
        }
        return out.append("}\n").toString();
    }
}
