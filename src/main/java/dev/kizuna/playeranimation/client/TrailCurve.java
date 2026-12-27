package dev.kizuna.playeranimation.client;

import org.joml.Vector3f;

/** 风痕两处取样之间怎么弯：按两处隔多远算快慢，取样疏密不匀也不会折回来或叠出角。 */
final class TrailCurve {
    /** 比这还近的两处当成同一处，格。 */
    private static final float SAME = 1e-3f;

    private TrailCurve() { }

    /** from 到 to 之间走到 amount（0 到 1）的位置；before、after 是前后两处，两头没有邻居时传自己。 */
    static Vector3f at(Vector3f before, Vector3f from, Vector3f to, Vector3f after, float amount) {
        // 两处之间的「时长」就取距离。拿真实时刻算不行：招式停一下再走时，那里的速度是零，两边会折成角。
        float span = gap(from, to);
        if (span == 0) {
            return new Vector3f(from).lerp(to, amount);
        }
        Vector3f leave = slope(before, from, to).mul(span);
        Vector3f arrive = slope(from, to, after).mul(span);
        float squared = amount * amount;
        float cubed = squared * amount;
        return new Vector3f(from).mul(2 * cubed - 3 * squared + 1)
                .add(leave.mul(cubed - 2 * squared + amount))
                .add(new Vector3f(to).mul(3 * squared - 2 * cubed))
                .add(arrive.mul(cubed - squared));
    }

    /** 经过 middle 时朝哪走：前后两段各算一个，离得近的那段更准，占得更多。 */
    private static Vector3f slope(Vector3f before, Vector3f middle, Vector3f after) {
        float earlier = gap(before, middle);
        float later = gap(middle, after);
        if (earlier == 0) {
            return slope(middle, after, later);
        }
        if (later == 0) {
            return slope(before, middle, earlier);
        }
        return slope(before, middle, earlier).lerp(slope(middle, after, later), earlier / (earlier + later));
    }

    private static Vector3f slope(Vector3f from, Vector3f to, float gap) {
        return gap == 0 ? new Vector3f() : new Vector3f(to).sub(from).div(gap);
    }

    private static float gap(Vector3f from, Vector3f to) {
        float distance = from.distance(to);
        return distance < SAME ? 0 : distance;
    }
}
