package dev.kizuna.playeranimation.model;

import java.util.Locale;

/**
 * 蛇的骨表，22 根。锚是 s07：往前一串 s06…s01 到头，往后一串 s08…s18 到尾尖，昂头、弹咬时后半截不跟着甩。
 * 节数少的蛇，前后不够的节留空骨。骨都在正中，左右镜像还是自己。
 */
public enum SerpentBoneId implements Joint {
    ROOT(null, "body"), S07(ROOT, "body"),
    S06(S07, "body"), S05(S06, "body"), S04(S05, "body"), S03(S04, "body"), S02(S03, "body"), S01(S02, "body"),
    HEAD(S01, "head"), JAW(HEAD, "head"), TONGUE(JAW, "head"),
    S08(S07, "body"), S09(S08, "body"), S10(S09, "body"), S11(S10, "body"), S12(S11, "body"), S13(S12, "body"),
    S14(S13, "body"), S15(S14, "body"), S16(S15, "body"), S17(S16, "body"), S18(S17, "body");

    public static final SerpentBoneId[] ALL = values();
    public final SerpentBoneId parent;
    public final String key;
    private final String skinPart;

    SerpentBoneId(SerpentBoneId parent, String skinPart) {
        this.parent = parent;
        this.key = name().toLowerCase(Locale.ROOT);
        this.skinPart = skinPart;
    }

    public static SerpentBoneId named(String name) {
        for (SerpentBoneId bone : ALL) {
            if (bone.key.equals(name)) {
                return bone;
            }
        }
        throw new IllegalArgumentException("未知骨名: " + name);
    }

    @Override public int index() { return ordinal(); }
    @Override public Joint parentJoint() { return parent; }
    @Override public String key() { return key; }
    @Override public SerpentBoneId mirrored() { return this; }
    @Override public String skinPart() { return skinPart; }
    @Override public boolean socket() { return false; }
    @Override public RigLayout layout() { return RigLayout.SERPENT; }
}
