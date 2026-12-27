package dev.kizuna.playeranimation.client;

import org.joml.Vector3f;

/** 风痕两处取样之间怎么弯：按取样的时刻算快慢，间隔有长有短也不会冲过头折回来。 */
final class TrailCurve {
    /** 比这还近的两处当成同一处，不拿来算方向：位置的舍入误差除以它会乱指。秒。 */
    private static final double SAME = 1e-4;

    private TrailCurve() { }

    /** 一处取样：什么时刻、在哪。 */
    record Point(double time, Vector3f at) { }

    /** from 到 to 之间走到 amount（0 到 1）的位置；before、after 是前后两处，两头没有邻居时传自己。 */
    static Vector3f at(Point before, Point from, Point to, Point after, float amount) {
        float span = (float) (to.time() - from.time());
        Vector3f leave = speed(before, from, to).mul(span);
        Vector3f arrive = speed(from, to, after).mul(span);
        float squared = amount * amount;
        float cubed = squared * amount;
        return new Vector3f(from.at()).mul(2 * cubed - 3 * squared + 1)
                .add(leave.mul(cubed - 2 * squared + amount))
                .add(new Vector3f(to.at()).mul(3 * squared - 2 * cubed))
                .add(arrive.mul(cubed - squared));
    }

    /** 经过 middle 那一刻的速度：前后两段各算一个，离得近的那段更准，占得更多。 */
    private static Vector3f speed(Point before, Point middle, Point after) {
        double earlier = middle.time() - before.time();
        double later = after.time() - middle.time();
        if (earlier < SAME && later < SAME) {
            return new Vector3f();
        }
        if (earlier < SAME) {
            return speed(middle, after);
        }
        if (later < SAME) {
            return speed(before, middle);
        }
        // 平均着算的话，长段后面紧跟一小段时整个弯都挤进那一小段里，带子折出一个亮角。
        return speed(before, middle).lerp(speed(middle, after), (float) (earlier / (earlier + later)));
    }

    private static Vector3f speed(Point from, Point to) {
        return new Vector3f(to.at()).sub(from.at()).div((float) (to.time() - from.time()));
    }
}
