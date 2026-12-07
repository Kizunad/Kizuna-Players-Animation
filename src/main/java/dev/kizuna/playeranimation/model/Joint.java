package dev.kizuna.playeranimation.model;

/**
 * 一根骨，不分骨架。人形骨是 {@link BoneId}，四足骨是 {@link QuadBoneId}；骨矩阵、蒙皮权重、剪辑轨道都按 {@link #index()} 排。
 * 只属于人形的东西（挂点、遮罩、瞄准、持物）仍直接用 {@link BoneId} 的常量比较。
 */
public interface Joint {
    /** 在本骨架里的序号；父骨的序号一定更小。 */
    int index();

    /** 父骨；根骨为 null。 */
    Joint parentJoint();

    /** 资源里的骨名（小写）。 */
    String key();

    /** 左右镜像的那根骨；中轴骨返回自己。 */
    Joint mirrored();

    /** 皮肤分区：同一分区里相邻的分段才连成一块蒙皮。 */
    String skinPart();

    /** 是否空挂点（不能带方块、不能写轨道）。 */
    boolean socket();

    RigLayout layout();

    /** 人形手臂骨；别的骨架没有手臂。 */
    default boolean arm() {
        return false;
    }
}
