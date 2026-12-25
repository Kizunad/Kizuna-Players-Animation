package dev.kizuna.playeranimation.model;

import java.util.List;

/** 一套骨架的骨表。人形 {@link #HUMANOID} 就是 {@link BoneId} 的 27 根，四足 {@link #QUADRUPED} 是 {@link QuadBoneId} 的 22 根，走兽
 * {@link #BEAST} 是 {@link BeastBoneId} 的 36 根。 */
public final class RigLayout {
    public static final RigLayout HUMANOID = new RigLayout("humanoid", List.of(BoneId.ALL));
    public static final RigLayout QUADRUPED = new RigLayout("quadruped", List.of(QuadBoneId.ALL));
    public static final RigLayout BEAST = new RigLayout("beast", List.of(BeastBoneId.ALL));
    /** 飞禽，见 {@link AvianBoneId}。 */
    public static final RigLayout AVIAN = new RigLayout("avian", List.of(AvianBoneId.ALL));
    /** 蛇，见 {@link SerpentBoneId}。 */
    public static final RigLayout SERPENT = new RigLayout("serpent", List.of(SerpentBoneId.ALL));
    private static final List<RigLayout> ALL = List.of(HUMANOID, QUADRUPED, BEAST, AVIAN, SERPENT);

    private final String name;
    private final List<Joint> joints;

    private RigLayout(String name, List<? extends Joint> joints) {
        this.name = name;
        this.joints = List.copyOf(joints);
    }

    public String name() {
        return name;
    }

    public List<Joint> joints() {
        return joints;
    }

    public int size() {
        return joints.size();
    }

    public Joint joint(int index) {
        return joints.get(index);
    }

    /** 严格按小写骨名找；不认识的骨名报错，不悄悄接受拼错的模型或剪辑。 */
    public Joint named(String key) {
        for (Joint joint : joints) {
            if (joint.key().equals(key)) {
                return joint;
            }
        }
        throw new IllegalArgumentException("未知骨名: " + key);
    }

    /** 索引和协议里的骨架名；空串或 null 是人形。 */
    public static RigLayout of(String name) {
        if (name == null || name.isEmpty()) {
            return HUMANOID;
        }
        for (RigLayout layout : ALL) {
            if (layout.name.equals(name)) {
                return layout;
            }
        }
        throw new IllegalArgumentException("未知骨架: " + name);
    }

    @Override
    public String toString() {
        return name;
    }
}
