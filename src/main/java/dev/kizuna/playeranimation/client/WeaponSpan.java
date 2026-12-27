package dev.kizuna.playeranimation.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * 手里这件东西的风痕从哪拖到哪，挂点坐标，格。按它画出来的模型量：从握处往更远的那一头走到顶，
 * 宽度最多和原版剑一样，所以短兵拖得短，长兵只在前头那一段拖。
 */
record WeaponSpan(Vector3f inner, Vector3f outer) {
    /** 原版手持物（handheld）第三人称显示变换下的刃根和刃尖；量不出来时也用它。 */
    static final WeaponSpan SWORD = new WeaponSpan(new Vector3f(0, 0.2f, 0.03f), new Vector3f(0, 0.84f, -0.07f));

    /** 手握着的地方，同一套显示变换下剑柄的中段。 */
    private static final Vector3f GRIP = new Vector3f(0, -0.15f, 0.05f);
    /** 顶端和原版剑差不到这么多的刃器就用原版剑那条，免得各把剑的刀光忽长忽短。 */
    private static final float SWORD_LIKE = 0.25f;
    /** 横着的一向要比竖着的长出这么多倍才算兵器是横着拿的：斜放的贴图两向几乎一样长。 */
    private static final float CLEARLY_LONGER = 1.25f;
    /** 离顶端这么近（占全长）的点都算顶端，取它们的正中。 */
    private static final float TIP_SHARE = 0.08f;
    /** 短于这么多的量不出方向。 */
    private static final float TOO_SHORT = 0.02f;

    static WeaponSpan of(ItemStackRenderState item, boolean edged) {
        List<Vector3f> points = new ArrayList<>();
        // 回调里的向量是反复用的同一个，要抄出来。
        item.visitExtents(point -> points.add(new Vector3f(point)));
        return of(points, edged);
    }

    static WeaponSpan of(List<Vector3f> points, boolean edged) {
        if (points.isEmpty() || !points.stream().allMatch(Vector3f::isFinite)) {
            return SWORD;
        }
        Vector3f low = new Vector3f(Float.POSITIVE_INFINITY);
        Vector3f high = new Vector3f(Float.NEGATIVE_INFINITY);
        for (Vector3f point : points) {
            low.min(point);
            high.max(point);
        }
        int axis = longest(new Vector3f(high).sub(low));
        float up = high.get(axis) - GRIP.get(axis);
        float down = GRIP.get(axis) - low.get(axis);
        boolean forward = up >= down;
        if (Math.max(up, down) < TOO_SHORT) {
            return SWORD;
        }
        Vector3f outer = tip(points, axis, forward ? high.get(axis) : low.get(axis),
                (high.get(axis) - low.get(axis)) * TIP_SHARE);
        if (edged && outer.distance(SWORD.outer) < SWORD_LIKE) {
            return SWORD;
        }
        float reach = outer.distance(GRIP);
        float swordReach = SWORD.outer.distance(GRIP);
        float width = SWORD.inner.distance(SWORD.outer) * Math.min(1, reach / swordReach);
        Vector3f inner = new Vector3f(outer).lerp(GRIP, width / reach);
        return new WeaponSpan(inner, outer);
    }

    private static int longest(Vector3fc size) {
        int across = size.x() > size.z() ? 0 : 2;
        return size.get(across) > size.y() * CLEARLY_LONGER ? across : 1;
    }

    private static Vector3f tip(List<Vector3f> points, int axis, float end, float near) {
        // 顶端那一圈点的包围盒正中：点多点少都不偏。
        Vector3f low = new Vector3f(Float.POSITIVE_INFINITY);
        Vector3f high = new Vector3f(Float.NEGATIVE_INFINITY);
        for (Vector3f point : points) {
            if (Math.abs(point.get(axis) - end) <= near) {
                low.min(point);
                high.max(point);
            }
        }
        Vector3f middle = low.add(high).mul(0.5f);
        middle.setComponent(axis, end);
        return middle;
    }
}
