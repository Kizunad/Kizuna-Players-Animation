package dev.kizuna.playeranimation.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** 风痕的弯法：经过取样处，取样间隔忽长忽短也一直往前走。 */
class TrailCurveTest {
    private static final float NEAR = 1e-4f;
    private static final int STEPS = 16;

    @Test
    void 两头正好落在取样处() {
        var points = arc(0, 0.05, 0.1, 0.15);
        assertTrue(at(points, 0).distance(points[1].at()) < NEAR);
        assertTrue(at(points, 1).distance(points[2].at()) < NEAR);
    }

    @Test
    void 夹在两段长的中间那一小段不折回() {
        // 等间隔的样条在这里会冲过头再折回来，带子叠在自己身上亮出一块硬角。
        forward(arc(0, 0.05, 0.052, 0.102));
    }

    @Test
    void 挨着一小段的长段也不折回() {
        forward(arc(0, 0.002, 0.052, 0.054));
        forward(arc(0, 0.05, 0.1, 0.102));
    }

    @Test
    void 长段挨着一小段时照样是圆的() {
        // 实拍里一刻只多取一处、紧挨着刻末：弯要摊在长段上，不能全挤进那一小段折成角。
        round(arc(0.05, 0.052, 0.102, 0.104));
        round(arc(0, 0.05, 0.052, 0.102));
    }

    @Test
    void 几乎同一刻的两处当成没有邻居() {
        var points = arc(0.05, 0.05 + 1e-7, 0.1, 0.15);
        // 位置差一丁点，除以这么短的时间就是乱指的方向。
        points[0].at().add(1e-4f, 0, 0);
        var alone = TrailCurve.at(points[1], points[1], points[2], points[3], 0.5f);
        assertEquals(0, at(points, 0.5f).distance(alone), NEAR);
    }

    @Test
    void 没有邻居时拿自己顶替() {
        var points = arc(0, 0.05);
        var middle = TrailCurve.at(points[0], points[0], points[1], points[1], 0.5f);
        var straight = new Vector3f(points[0].at()).lerp(points[1].at(), 0.5f);
        assertEquals(0, middle.distance(straight), NEAR);
    }

    private static void forward(TrailCurve.Point[] points) {
        var along = new Vector3f(points[2].at()).sub(points[1].at());
        var last = at(points, 0);
        for (int step = 1; step <= STEPS; step++) {
            var next = at(points, step / (float) STEPS);
            assertTrue(new Vector3f(next).sub(last).dot(along) > 0, "第 " + step + " 步往回走了");
            last = next;
        }
    }

    private static void round(TrailCurve.Point[] points) {
        for (int step = 0; step <= STEPS; step++) {
            assertEquals(1, at(points, step / (float) STEPS).length(), 0.01f, "第 " + step + " 步离开了圆弧");
        }
    }

    private static Vector3f at(TrailCurve.Point[] points, float amount) {
        return TrailCurve.at(points[0], points[1], points[2], points[3], amount);
    }

    /** 匀速抡一道弧，在这几个时刻取样。 */
    private static TrailCurve.Point[] arc(double... times) {
        var points = new TrailCurve.Point[times.length];
        for (int index = 0; index < times.length; index++) {
            float angle = (float) times[index] * 12;
            points[index] = new TrailCurve.Point(times[index],
                    new Vector3f((float) Math.sin(angle), (float) Math.cos(angle), 0));
        }
        return points;
    }
}
