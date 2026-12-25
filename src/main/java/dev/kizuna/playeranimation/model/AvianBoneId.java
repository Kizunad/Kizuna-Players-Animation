package dev.kizuna.playeranimation.model;

import java.util.Locale;

/**
 * 飞禽骨架：静止姿势是平飞展翼。翼三节（臂、前臂、掌）带四根羽骨，收翼时羽毛才能折回体侧；颈三节、尾两节给鹤、锦鸡用。
 * 各种鸟共用一张表，没有的部位留空骨。以后加骨只加在末尾，不改名。
 */
public enum AvianBoneId implements Joint {
    ROOT(null, "body"), BODY(ROOT, "body"),
    NECK(BODY, "head"), NECK_B(NECK, "head"), NECK_C(NECK_B, "head"), HEAD(NECK_C, "head"), JAW(HEAD, "head"),
    TAIL(BODY, "tail"), TAIL_B(TAIL, "tail"),
    L_WING_ARM(BODY, "l_wing"), L_WING_TER(L_WING_ARM, "l_wing"), L_WING_FORE(L_WING_ARM, "l_wing"), L_WING_SEC(L_WING_FORE, "l_wing"),
    L_WING_HAND(L_WING_FORE, "l_wing"), L_WING_PRIM_IN(L_WING_HAND, "l_wing"), L_WING_PRIM_OUT(L_WING_HAND, "l_wing"),
    R_WING_ARM(BODY, "r_wing"), R_WING_TER(R_WING_ARM, "r_wing"), R_WING_FORE(R_WING_ARM, "r_wing"), R_WING_SEC(R_WING_FORE, "r_wing"),
    R_WING_HAND(R_WING_FORE, "r_wing"), R_WING_PRIM_IN(R_WING_HAND, "r_wing"), R_WING_PRIM_OUT(R_WING_HAND, "r_wing"),
    L_LEG_UPPER(BODY, "l_leg"), L_LEG_LOWER(L_LEG_UPPER, "l_leg"), L_LEG_FOOT(L_LEG_LOWER, "l_leg"),
    R_LEG_UPPER(BODY, "r_leg"), R_LEG_LOWER(R_LEG_UPPER, "r_leg"), R_LEG_FOOT(R_LEG_LOWER, "r_leg"),
    L_WING_PLUME(L_WING_ARM, "l_wing"), R_WING_PLUME(R_WING_ARM, "r_wing");

    public static final AvianBoneId[] ALL = values();
    public final AvianBoneId parent;
    public final String key;
    private final String skinPart;
    private AvianBoneId mirrored;

    static {
        for (AvianBoneId bone : ALL) {
            bone.mirrored = bone;
            if (bone.key.startsWith("r_")) {
                bone.mirrored = named("l_" + bone.key.substring(2));
            } else if (bone.key.startsWith("l_")) {
                bone.mirrored = named("r_" + bone.key.substring(2));
            }
        }
    }

    AvianBoneId(AvianBoneId parent, String skinPart) {
        this.parent = parent;
        this.key = name().toLowerCase(Locale.ROOT);
        this.skinPart = skinPart;
    }

    public static AvianBoneId named(String name) {
        for (AvianBoneId bone : ALL) {
            if (bone.key.equals(name)) {
                return bone;
            }
        }
        throw new IllegalArgumentException("未知骨名: " + name);
    }

    @Override public int index() { return ordinal(); }
    @Override public Joint parentJoint() { return parent; }
    @Override public String key() { return key; }
    @Override public AvianBoneId mirrored() { return mirrored; }
    @Override public String skinPart() { return skinPart; }
    @Override public boolean socket() { return false; }
    @Override public RigLayout layout() { return RigLayout.AVIAN; }
}
