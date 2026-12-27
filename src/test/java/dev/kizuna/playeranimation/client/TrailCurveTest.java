package dev.kizuna.playeranimation.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** 风痕的弯法：经过取样处，取样忽疏忽密也是圆的，停一下不折角。 */
class TrailCurveTest {
    private static final float NEAR = 1e-4f;
    private static final float ROUND = 0.012f;
    private static final int STEPS = 16;

    @Test
    void 两头正好落在取样处() {
        var points = arc(0, 0.6, 1.2, 1.8);
        assertTrue(at(points, 0).distance(points[1]) < NEAR);
        assertTrue(at(points, 1).distance(points[2]) < NEAR);
    }

    @Test
    void 取样匀的时候是圆的() {
        round(arc(0, 0.6, 1.2, 1.8));
    }

    @Test
    void 长段挨着一小段时照样是圆的() {
        round(arc(0, 0.6, 0.65, 1.25));
        round(arc(0.55, 0.6, 1.2, 1.25));
    }

    @Test
    void 停在同一处不算出乱指的方向() {
        var points = arc(0.6, 0.6, 1.2, 1.8);
        var alone = TrailCurve.at(points[1], points[1], points[2], points[3], 0.5f);
        assertEquals(0, at(points, 0.5f).distance(alone), NEAR);
        var still = arc(0, 0.6, 0.6, 1.2);
        assertEquals(0, at(still, 0.5f).distance(still[1]), NEAR);
    }

    @Test
    void 只有两处时走直线() {
        var points = arc(0, 0.6);
        var middle = TrailCurve.at(points[0], points[0], points[1], points[1], 0.5f);
        assertEquals(0, middle.distance(new Vector3f(points[0]).lerp(points[1], 0.5f)), NEAR);
    }

    @Test
    void 一直往前走不折回() {
        var points = arc(0, 0.6, 0.65, 1.25);
        var along = new Vector3f(points[2]).sub(points[1]);
        var last = at(points, 0);
        for (int step = 1; step <= STEPS; step++) {
            var next = at(points, step / (float) STEPS);
            assertTrue(new Vector3f(next).sub(last).dot(along) > 0, "第 " + step + " 步往回走了");
            last = next;
        }
    }

    private static void round(Vector3f[] points) {
        for (int step = 0; step <= STEPS; step++) {
            assertEquals(1, at(points, step / (float) STEPS).length(), ROUND, "第 " + step + " 步离开了圆弧");
        }
    }

    private static Vector3f at(Vector3f[] points, float amount) {
        return TrailCurve.at(points[0], points[1], points[2], points[3], amount);
    }

    /** 单位圆上这几个角度（弧度）的点。 */
    private static Vector3f[] arc(double... angles) {
        var points = new Vector3f[angles.length];
        for (int index = 0; index < angles.length; index++) {
            points[index] = new Vector3f((float) Math.sin(angles[index]), (float) Math.cos(angles[index]), 0);
        }
        return points;
    }
}
