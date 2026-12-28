package dev.kizuna.playeranimation.animation;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * 战斗架势按手里东西分的类，每类有几种变体，第一种是缺省。变体名去掉了剪辑名开头的 {@code stance_}，
 * 每种都有 {@code _enter}、{@code _idle}、{@code _exit} 三段。
 */
public final class StanceCatalog {
    public enum StanceClass {
        UNARMED("santi", "ball", "tiger", "crane", "snake", "drunk", "boxer", "longfist", "elbow", "bridge",
                "beckon", "folded", "beast", "horse", "grapple", "wounded", "brawler", "slant", "palm", "hidden"),
        SWORD("level", "high", "back", "low"),
        SABER("high", "drag", "cross"),
        HEAVY("shoulder", "planted", "overhead"),
        DUAL("stagger", "cross", "wide"),
        DAGGER("forward", "reverse"),
        SHIELD("front", "open"),
        SPEAR("level", "low", "back"),
        STAFF("brow", "shoulders", "armpit"),
        BOW("low", "half"),
        CROSSBOW("aim", "low"),
        FAN("veil", "point"),
        WHIP("swing", "wrap"),
        DART("sleeve", "fingers"),
        PROP("lantern", "gourd", "hoe", "bench");

        private final String key = name().toLowerCase(Locale.ROOT);
        private final List<String> variants;

        StanceClass(String... names) {
            variants = List.of(names).stream().map(name -> key + "_" + name).toList();
        }

        public String key() {
            return key;
        }

        /** 这一类的全部变体名，例如 {@code sword_level}。 */
        public List<String> variants() {
            return variants;
        }

        /** 玩家能不能自己挑；杂物手里拿的是什么就怎么拿，不给挑。 */
        public boolean selectable() {
            return this != PROP;
        }

        public String fallback() {
            return variants.getFirst();
        }

        public static Optional<StanceClass> find(String key) {
            for (StanceClass value : values()) {
                if (value.key.equals(key)) {
                    return Optional.of(value);
                }
            }
            return Optional.empty();
        }
    }

    /** 自己带走、跑两段的变体，不叠通用步子。 */
    private static final String OWN_GAIT = "unarmed_beast";
    /** 拄地按锤子的长度摆，锤头支在地上，走起来会悬空：一迈步就扛上肩。 */
    public static final String PLANTED = "heavy_planted";
    public static final String SHOULDERED = "heavy_shoulder";

    private StanceCatalog() { }

    public static boolean ownGait(String variant) {
        return OWN_GAIT.equals(variant);
    }

    public static boolean known(String variant) {
        for (StanceClass value : StanceClass.values()) {
            if (value.variants.contains(variant)) {
                return true;
            }
        }
        return false;
    }

    public static String clip(String variant, String part) {
        return "stance_" + variant + "_" + part;
    }

    /** 选用时会播到的全部变体剪辑，契约测试拿它核对索引。 */
    public static List<String> clips() {
        List<String> ids = new ArrayList<>();
        for (StanceClass value : StanceClass.values()) {
            for (String variant : value.variants) {
                for (String part : List.of("enter", "idle", "exit")) {
                    ids.add(clip(variant, part));
                }
                if (ownGait(variant)) {
                    ids.add(clip(variant, "walk"));
                    ids.add(clip(variant, "run"));
                }
            }
        }
        return List.copyOf(ids);
    }
}
