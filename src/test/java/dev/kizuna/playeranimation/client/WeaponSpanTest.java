package dev.kizuna.playeranimation.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** 风痕从哪拖到哪：拿原版剑和兵器仓几件的模型外框、第三人称显示变换算，看长短对不对。 */
class WeaponSpanTest {
    private static final float NEAR = 0.02f;
    private static final float PIXELS = 16;
    private static final Vector3f FIST = new Vector3f(0, -0.15f, 0.05f);

    @Test
    void 原版剑和差不多长的剑还是原来那条() {
        assertEquals(WeaponSpan.SWORD, WeaponSpan.of(vanillaSword(), true));
        assertEquals(WeaponSpan.SWORD, WeaponSpan.of(plainSword(), true));
    }

    @Test
    void 短兵的风痕停在兵器顶上() {
        // 铁扇合拢了只比拳头长出一截。
        var fan = WeaponSpan.of(box(7.08f, 0.2f, 6.875f, 8.92f, 17.1f, 9.125f, 0, -90, 14, 0, -1.6f, 0.9f, 0.5f),
                false);
        assertEquals(0.18, fan.outer().y, NEAR);
        assertTrue(fan.inner().y < fan.outer().y && fan.inner().y > FIST.y, "里侧在拳头和顶端之间：" + fan);
        assertTrue(width(fan) < width(WeaponSpan.SWORD) / 2, "短兵的带子要窄：" + fan);
    }

    @Test
    void 横着拿的顺着它自己的方向() {
        // 短拐贴着小臂，长的一头朝前后，不朝上。
        var crutch = WeaponSpan.of(box(2.55f, 0.4f, 6.88f, 22.015f, 11.5f, 9.12f, 90, 0, 90, 0, -1.9f, 0.9f, 0.55f),
                false);
        assertTrue(Math.abs(crutch.outer().z - FIST.z) > Math.abs(crutch.outer().y - FIST.y), "朝向不对：" + crutch);
        assertEquals(0.54, Math.abs(crutch.outer().z), NEAR);
    }

    @Test
    void 长兵只在前头那一段拖() {
        var spear = WeaponSpan.of(box(7.18f, -15.7f, 7.32f, 8.82f, 28.4173f, 8.68f, 0, -90, 0, 0, 6, 2, 1), true);
        assertEquals(1.65, spear.outer().y, NEAR);
        assertEquals(width(WeaponSpan.SWORD), width(spear), NEAR);
    }

    @Test
    void 量不出来就用原版剑那条() {
        assertEquals(WeaponSpan.SWORD, WeaponSpan.of(List.of(), true));
        assertEquals(WeaponSpan.SWORD, WeaponSpan.of(List.of(), false));
        assertEquals(WeaponSpan.SWORD, WeaponSpan.of(List.of(new Vector3f(Float.NaN, 0, 0)), false));
        assertEquals(WeaponSpan.SWORD, WeaponSpan.of(List.of(new Vector3f(FIST)), false));
    }

    private static float width(WeaponSpan span) {
        return span.inner().distance(span.outer());
    }

    private static List<Vector3f> vanillaSword() {
        // 平面贴图：量到的是整张图的四角，厚一格像素。
        return box(0, 0, 7.5f, 16, 16, 8.5f, 0, -90, 55, 0, 4, 0.5f, 0.85f);
    }

    private static List<Vector3f> plainSword() {
        return box(6.25f, 3.2975f, 7.28f, 9.75f, 25.3487f, 8.72f, 0, -90, 10, 0, -2, 1.55f, 1);
    }

    /** 模型外框八个角过一遍显示变换：平移和缩放按模型文件里的写法，转角是度。 */
    private static List<Vector3f> box(float x0, float y0, float z0, float x1, float y1, float z1, float turnX,
                                      float turnY, float turnZ, float moveX, float moveY, float moveZ, float scale) {
        var display = new Matrix4f().translate(moveX / PIXELS, moveY / PIXELS, moveZ / PIXELS)
                .rotateXYZ((float) Math.toRadians(turnX), (float) Math.toRadians(turnY), (float) Math.toRadians(turnZ))
                .scale(scale).translate(-0.5f, -0.5f, -0.5f);
        List<Vector3f> corners = new ArrayList<>();
        for (float x : new float[] {x0, x1}) {
            for (float y : new float[] {y0, y1}) {
                for (float z : new float[] {z0, z1}) {
                    corners.add(display.transformPosition(new Vector3f(x, y, z).div(PIXELS)));
                }
            }
        }
        return corners;
    }
}
