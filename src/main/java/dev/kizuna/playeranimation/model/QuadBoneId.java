package dev.kizuna.playeranimation.model;

import java.util.Locale;

/**
 * 四足骨架的 22 根骨（设计稿 CREATURE-TECHNIQUES-TASK.md「四足骨架设计稿」第 1 节）。劫掠兽、狼、马、猪共用；
 * 某种动物没有的部位（劫掠兽的耳、尾）留空骨。以后加骨只增不改名，新骨加在末尾。
 */
public enum QuadBoneId implements Joint {
    ROOT(null, "body"), HIPS(ROOT, "body"), CHEST(HIPS, "body"),
    NECK(CHEST, "head"), HEAD(NECK, "head"), JAW(HEAD, "head"),
    L_EAR(HEAD, "head"), R_EAR(HEAD, "head"),
    TAIL_A(HIPS, "tail"), TAIL_B(TAIL_A, "tail"),
    L_FORE_UPPER(CHEST, "l_fore"), L_FORE_LOWER(L_FORE_UPPER, "l_fore"), L_FORE_FOOT(L_FORE_LOWER, "l_fore"),
    R_FORE_UPPER(CHEST, "r_fore"), R_FORE_LOWER(R_FORE_UPPER, "r_fore"), R_FORE_FOOT(R_FORE_LOWER, "r_fore"),
    L_HIND_UPPER(HIPS, "l_hind"), L_HIND_LOWER(L_HIND_UPPER, "l_hind"), L_HIND_FOOT(L_HIND_LOWER, "l_hind"),
    R_HIND_UPPER(HIPS, "r_hind"), R_HIND_LOWER(R_HIND_UPPER, "r_hind"), R_HIND_FOOT(R_HIND_LOWER, "r_hind");

    public static final QuadBoneId[] ALL = values();
    public final QuadBoneId parent;
    public final String key;
    private final String skinPart;
    private QuadBoneId mirrored;

    static {
        for (QuadBoneId bone : ALL) {
            bone.mirrored = bone;
            if (bone.key.startsWith("r_")) {
                bone.mirrored = named("l_" + bone.key.substring(2));
            } else if (bone.key.startsWith("l_")) {
                bone.mirrored = named("r_" + bone.key.substring(2));
            }
        }
    }

    QuadBoneId(QuadBoneId parent, String skinPart) {
        this.parent = parent;
        this.key = name().toLowerCase(Locale.ROOT);
        this.skinPart = skinPart;
    }

    public static QuadBoneId named(String name) {
        for (QuadBoneId bone : ALL) {
            if (bone.key.equals(name)) {
                return bone;
            }
        }
        throw new IllegalArgumentException("未知骨名: " + name);
    }

    @Override public int index() { return ordinal(); }
    @Override public Joint parentJoint() { return parent; }
    @Override public String key() { return key; }
    @Override public QuadBoneId mirrored() { return mirrored; }
    @Override public String skinPart() { return skinPart; }
    @Override public boolean socket() { return false; }
    @Override public RigLayout layout() { return RigLayout.QUADRUPED; }
}
