package dev.kizuna.playeranimation.model;

import java.util.Locale;

/**
 * 走兽骨架：四足 22 根（见 {@link QuadBoneId}）加上颈上半节、长尾、蹄、鬃、角、驼峰。各种走兽共用一张表，
 * 没有的部位留空骨。和 {@link QuadBoneId} 不同的只有一处：头挂在颈上半节。以后加骨只加在末尾，不改名。
 */
public enum BeastBoneId implements Joint {
    ROOT(null, "body"), HIPS(ROOT, "body"), CHEST(HIPS, "body"),
    NECK(CHEST, "head"), NECK_B(NECK, "head"), HEAD(NECK_B, "head"), JAW(HEAD, "head"),
    L_EAR(HEAD, "head"), R_EAR(HEAD, "head"),
    TAIL_A(HIPS, "tail"), TAIL_B(TAIL_A, "tail"), TAIL_C(TAIL_B, "tail"), TAIL_D(TAIL_C, "tail"),
    L_FORE_UPPER(CHEST, "l_fore"), L_FORE_LOWER(L_FORE_UPPER, "l_fore"), L_FORE_FOOT(L_FORE_LOWER, "l_fore"),
    L_FORE_HOOF(L_FORE_FOOT, "l_fore"),
    R_FORE_UPPER(CHEST, "r_fore"), R_FORE_LOWER(R_FORE_UPPER, "r_fore"), R_FORE_FOOT(R_FORE_LOWER, "r_fore"),
    R_FORE_HOOF(R_FORE_FOOT, "r_fore"),
    L_HIND_UPPER(HIPS, "l_hind"), L_HIND_LOWER(L_HIND_UPPER, "l_hind"), L_HIND_FOOT(L_HIND_LOWER, "l_hind"),
    L_HIND_HOOF(L_HIND_FOOT, "l_hind"),
    R_HIND_UPPER(HIPS, "r_hind"), R_HIND_LOWER(R_HIND_UPPER, "r_hind"), R_HIND_FOOT(R_HIND_LOWER, "r_hind"),
    R_HIND_HOOF(R_HIND_FOOT, "r_hind"),
    MANE_A(NECK, "mane"), MANE_B(NECK_B, "mane"), FORELOCK(HEAD, "mane"),
    L_ANTLER(HEAD, "l_antler"), R_ANTLER(HEAD, "r_antler"),
    HUMP_A(CHEST, "hump_a"), HUMP_B(HIPS, "hump_b");

    public static final BeastBoneId[] ALL = values();
    public final BeastBoneId parent;
    public final String key;
    private final String skinPart;
    private BeastBoneId mirrored;

    static {
        for (BeastBoneId bone : ALL) {
            bone.mirrored = bone;
            if (bone.key.startsWith("r_")) {
                bone.mirrored = named("l_" + bone.key.substring(2));
            } else if (bone.key.startsWith("l_")) {
                bone.mirrored = named("r_" + bone.key.substring(2));
            }
        }
    }

    BeastBoneId(BeastBoneId parent, String skinPart) {
        this.parent = parent;
        this.key = name().toLowerCase(Locale.ROOT);
        this.skinPart = skinPart;
    }

    public static BeastBoneId named(String name) {
        for (BeastBoneId bone : ALL) {
            if (bone.key.equals(name)) {
                return bone;
            }
        }
        throw new IllegalArgumentException("未知骨名: " + name);
    }

    @Override public int index() { return ordinal(); }
    @Override public Joint parentJoint() { return parent; }
    @Override public String key() { return key; }
    @Override public BeastBoneId mirrored() { return mirrored; }
    @Override public String skinPart() { return skinPart; }
    @Override public boolean socket() { return false; }
    @Override public RigLayout layout() { return RigLayout.BEAST; }
}
