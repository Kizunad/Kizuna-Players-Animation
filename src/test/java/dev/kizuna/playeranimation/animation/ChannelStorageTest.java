package dev.kizuna.playeranimation.animation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import com.google.gson.JsonParser;
import dev.kizuna.playeranimation.animation.Channel.Interpolation;
import dev.kizuna.playeranimation.animation.Channel.Keyframe;
import dev.kizuna.playeranimation.model.Vec3;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** 关键帧平铺进数组以后，逐帧内容和取样结果要与逐帧对象的写法逐位相同。 */
final class ChannelStorageTest {
    private static final int ROUNDS = 400;
    private static final float[] FRACTIONS = {0, 0.13f, 0.5f, 0.97f};

    @Test
    void framesSurviveTheRoundTrip() {
        Random random = new Random(1228);
        for (int round = 0; round < ROUNDS; round++) {
            List<Keyframe> frames = randomFrames(random);
            assertEquals(frames, new Channel(frames).frames());
            assertEquals(new Channel(frames), new Channel(frames));
        }
    }

    @Test
    void samplesMatchThePerFrameAlgorithm() {
        Random random = new Random(20261228);
        for (int round = 0; round < ROUNDS; round++) {
            List<Keyframe> frames = randomFrames(random);
            Channel channel = new Channel(frames);
            for (int i = 0; i < frames.size(); i++) {
                float start = frames.get(i).seconds();
                float end = i + 1 < frames.size() ? frames.get(i + 1).seconds() : start + 1;
                for (float fraction : FRACTIONS) {
                    float time = start + (end - start) * fraction;
                    for (boolean loop : new boolean[] {false, true}) {
                        assertEquals(reference(frames, time, loop), channel.sample(time, loop));
                    }
                }
            }
            assertEquals(frames.getFirst().pre(), channel.sample(-1));
        }
    }

    @Test
    void jumpsAndModesAreKept() {
        Channel jump = Channel.parse(JsonParser.parseString("""
                {"0.0": [0, 0, 0], "0.5": {"pre": [1, 2, 3], "post": [4, 5, 6]}, "1.0": {"post": [7, 8, 9], "lerp_mode": "step"}}
                """), 1);
        assertEquals(new Vec3(4, 5, 6), jump.sample(0.5f));
        assertEquals(new Vec3(0.5f, 1, 1.5f), jump.sample(0.25f));
        assertEquals(Interpolation.STEP, jump.frames().getLast().interpolation());
        // -0 和 0 是不同的位，不能并成「没有跳变」。
        Vec3 negative = new Vec3(-0f, 0, 0);
        Channel signed = new Channel(List.of(new Keyframe(0, negative, Vec3.ZERO, Interpolation.LINEAR)));
        assertEquals(negative, signed.frames().getFirst().pre());
        assertNotEquals(new Channel(List.of(new Keyframe(0, Vec3.ZERO, Vec3.ZERO, Interpolation.LINEAR))), signed);
    }

    private static List<Keyframe> randomFrames(Random random) {
        List<Keyframe> frames = new ArrayList<>();
        int count = 1 + random.nextInt(7);
        boolean plain = random.nextBoolean();
        float time = random.nextBoolean() ? 0 : random.nextFloat();
        for (int i = 0; i < count; i++) {
            Vec3 post = randomVector(random);
            Vec3 pre = plain || random.nextInt(3) > 0 ? post : randomVector(random);
            Interpolation mode = plain ? Interpolation.LINEAR
                    : Interpolation.values()[random.nextInt(Interpolation.values().length)];
            frames.add(new Keyframe(time, pre, post, mode));
            time += 0.01f + random.nextFloat();
        }
        return frames;
    }

    private static Vec3 randomVector(Random random) {
        return new Vec3(random.nextFloat() * 720 - 360, random.nextFloat() * 32 - 16, random.nextInt(3) - 1);
    }

    /** 改存法之前的取样算法，原样留作对照。 */
    private static Vec3 reference(List<Keyframe> frames, float time, boolean loop) {
        if (time < frames.getFirst().seconds()) {
            return frames.getFirst().pre();
        }
        int size = frames.size();
        for (int i = 0; i + 1 < size; i++) {
            Keyframe left = frames.get(i);
            Keyframe right = frames.get(i + 1);
            if (time >= right.seconds()) {
                continue;
            }
            float amount = (time - left.seconds()) / (right.seconds() - left.seconds());
            if (left.interpolation() == Interpolation.STEP) {
                return left.post();
            }
            if (left.interpolation() != Interpolation.CATMULLROM && right.interpolation() != Interpolation.CATMULLROM) {
                return left.post().lerp(right.pre(), amount);
            }
            int before = i > 0 ? i - 1 : loop && size >= 3 ? size - 2 : 0;
            int after = i + 2 < size ? i + 2 : loop && size >= 3 ? 1 : size - 1;
            Vec3 previous = left.pre().equals(left.post()) ? frames.get(before).post() : left.post();
            Vec3 next = right.pre().equals(right.post()) ? frames.get(after).pre() : right.pre();
            return new Vec3(catmull(previous.x(), left.post().x(), right.pre().x(), next.x(), amount),
                    catmull(previous.y(), left.post().y(), right.pre().y(), next.y(), amount),
                    catmull(previous.z(), left.post().z(), right.pre().z(), next.z(), amount));
        }
        return frames.getLast().post();
    }

    private static float catmull(float a, float b, float c, float d, float t) {
        return 0.5f * (2 * b + (-a + c) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (-a + 3 * b - 3 * c + d) * t * t * t);
    }
}
