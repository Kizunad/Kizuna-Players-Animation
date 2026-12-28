package dev.kizuna.playeranimation.animation;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.kizuna.playeranimation.model.Vec3;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * 一根骨头的一条通道（位置或旋转）。全库有四百多万个关键帧，常驻内存，所以数值平铺在数组里，不为每帧留对象；
 * {@link #frames()} 要看逐帧对象时才现建。取样结果与逐帧对象的写法逐位相同。
 */
public final class Channel {
    public enum Interpolation { LINEAR, CATMULLROM, STEP }
    public record Keyframe(float seconds, Vec3 pre, Vec3 post, Interpolation interpolation) { }

    private static final Interpolation[] MODES = Interpolation.values();

    private final float[] seconds;
    /** 每帧三个数。 */
    private final float[] post;
    /** 和 post 逐位相同时为 null（绝大多数通道没有跳变）。 */
    private final float[] pre;
    /** 每帧的插值序号；全是 LINEAR 时为 null。 */
    private final byte[] modes;

    public Channel(List<Keyframe> frames) {
        this(frames, UnaryOperator.identity());
    }

    private Channel(List<Keyframe> frames, UnaryOperator<float[]> times) {
        int count = frames.size();
        float[] clock = new float[count];
        float[] after = new float[count * 3];
        float[] before = new float[count * 3];
        byte[] kinds = new byte[count];
        boolean linear = true;
        for (int i = 0; i < count; i++) {
            Keyframe frame = frames.get(i);
            clock[i] = frame.seconds;
            write(after, i, frame.post);
            write(before, i, frame.pre);
            kinds[i] = (byte) frame.interpolation.ordinal();
            linear &= frame.interpolation == Interpolation.LINEAR;
        }
        seconds = times.apply(clock);
        post = after;
        // Arrays.equals 按位比（-0 和 0 算不同），和 Vec3 记录的 equals 同一口径。
        pre = Arrays.equals(before, after) ? null : before;
        modes = linear ? null : kinds;
    }

    private static void write(float[] target, int frame, Vec3 value) {
        target[frame * 3] = value.x();
        target[frame * 3 + 1] = value.y();
        target[frame * 3 + 2] = value.z();
    }

    /** 逐帧对象，每次现建；播放取样走 {@link #sample}，不经过这里。 */
    public List<Keyframe> frames() {
        List<Keyframe> frames = new ArrayList<>(seconds.length);
        for (int i = 0; i < seconds.length; i++) {
            frames.add(new Keyframe(seconds[i], pre(i), post(i), mode(i)));
        }
        return List.copyOf(frames);
    }

    public static Channel parse(JsonElement element, float duration) {
        return parse(element, duration, UnaryOperator.identity());
    }

    /** times 收下这条通道的时刻表，返回内容相同的一份：同一段剪辑里各通道的时刻多半一样，共用一个数组。 */
    static Channel parse(JsonElement element, float duration, UnaryOperator<float[]> times) {
        // 常量通道等价于零秒关键帧；时间映射先按数值排序，不能按字符串排序。
        List<Keyframe> frames = new ArrayList<>();
        if (element.isJsonArray()) {
            Vec3 vector = JsonInput.vector(element);
            frames.add(new Keyframe(0, vector, vector, Interpolation.LINEAR));
        } else {
            for (var entry : element.getAsJsonObject().entrySet()) {
                float time = Float.parseFloat(entry.getKey());
                if (!Float.isFinite(time) || time < 0 || time > duration) {
                    throw new IllegalArgumentException("关键帧时间超出动画范围: " + entry.getKey());
                }
                JsonElement raw = entry.getValue();
                if (raw.isJsonArray()) {
                    Vec3 vector = JsonInput.vector(raw);
                    frames.add(new Keyframe(time, vector, vector, Interpolation.LINEAR));
                } else {
                    JsonObject object = raw.getAsJsonObject();
                    Vec3 post = JsonInput.vector(object.get("post"));
                    Vec3 pre = object.has("pre") ? JsonInput.vector(object.get("pre")) : post;
                    String mode = object.has("lerp_mode") ? JsonInput.string(object, "lerp_mode") : "linear";
                    Interpolation interpolation = switch (mode) {
                        case "linear" -> Interpolation.LINEAR;
                        case "catmullrom" -> Interpolation.CATMULLROM;
                        case "step" -> Interpolation.STEP;
                        default -> throw new IllegalArgumentException("未知插值: " + mode);
                    };
                    frames.add(new Keyframe(time, pre, post, interpolation));
                }
            }
        }
        frames.sort(Comparator.comparingDouble(Keyframe::seconds));
        if (frames.isEmpty()) {
            throw new IllegalArgumentException("动画通道不能为空");
        }
        for (int i = 1; i < frames.size(); i++) {
            if (frames.get(i - 1).seconds == frames.get(i).seconds) {
                throw new IllegalArgumentException("关键帧时间重复: " + frames.get(i).seconds);
            }
        }
        return new Channel(frames, times);
    }

    public Vec3 sample(float seconds) {
        return sample(seconds, false);
    }

    public Vec3 sample(float time, boolean loop) {
        // 精确到达帧时使用 post，帧左侧使用 pre，从而保留 Blockbench 的跳变。
        if (time < seconds[0]) {
            return pre(0);
        }
        int count = seconds.length;
        int i = segment(time);
        if (i >= 0) {
            float amount = (time - seconds[i]) / (seconds[i + 1] - seconds[i]);
            Interpolation left = mode(i);
            if (left == Interpolation.STEP) {
                return post(i);
            }
            if (left == Interpolation.CATMULLROM || mode(i + 1) == Interpolation.CATMULLROM) {
                // 闭合循环借用倒数第二帧和第二帧的切线，和 Blockbench 循环预览一致。
                int previousIndex = i > 0 ? i - 1 : loop && count >= 3 ? count - 2 : 0;
                int nextIndex = i + 2 < count ? i + 2 : loop && count >= 3 ? 1 : count - 1;
                Vec3 from = post(i);
                Vec3 to = pre(i + 1);
                Vec3 previous = continuous(i) ? post(previousIndex) : from;
                Vec3 next = continuous(i + 1) ? pre(nextIndex) : to;
                return new Vec3(catmull(previous.x(), from.x(), to.x(), next.x(), amount),
                        catmull(previous.y(), from.y(), to.y(), next.y(), amount),
                        catmull(previous.z(), from.z(), to.z(), next.z(), amount));
            }
            return post(i).lerp(pre(i + 1), amount);
        }
        return post(count - 1);
    }

    private Vec3 post(int frame) {
        return read(post, frame);
    }

    private Vec3 pre(int frame) {
        return read(pre == null ? post : pre, frame);
    }

    private static Vec3 read(float[] source, int frame) {
        return new Vec3(source[frame * 3], source[frame * 3 + 1], source[frame * 3 + 2]);
    }

    private Interpolation mode(int frame) {
        return modes == null ? Interpolation.LINEAR : MODES[modes[frame]];
    }

    /** 这一帧没有跳变（pre 与 post 相同）。 */
    private boolean continuous(int frame) {
        return pre == null || pre(frame).equals(post(frame));
    }

    private int segment(float time) {
        // 二分找右端时间第一个大于 time 的那一段，返回它的左帧序号；已过末帧返回 -1。
        int low = 0;
        int high = seconds.length - 1;
        if (time >= seconds[high]) {
            return -1;
        }
        while (high - low > 1) {
            int middle = (low + high) >>> 1;
            if (time >= seconds[middle]) {
                low = middle;
            } else {
                high = middle;
            }
        }
        return low;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Channel channel && Arrays.equals(seconds, channel.seconds)
                && Arrays.equals(post, channel.post) && Arrays.equals(pre, channel.pre)
                && Arrays.equals(modes, channel.modes);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(seconds) * 31 + Arrays.hashCode(post);
    }

    @Override
    public String toString() {
        return "Channel" + frames();
    }

    private static float catmull(float a, float b, float c, float d, float t) {
        // 均匀 Catmull-Rom，与 Blockbench 每段的局部参数一致。
        return 0.5f * (2 * b + (-a + c) * t + (2 * a - 5 * b + 4 * c - d) * t * t
                + (-a + 3 * b - 3 * c + d) * t * t * t);
    }
}
