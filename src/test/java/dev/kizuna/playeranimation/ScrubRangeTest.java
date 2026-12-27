package dev.kizuna.playeranimation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import dev.kizuna.playeranimation.animation.AnimationClip;
import dev.kizuna.playeranimation.animation.AnimationEntry;
import dev.kizuna.playeranimation.animation.AnimationPlayer;
import dev.kizuna.playeranimation.model.BoneId;
import dev.kizuna.playeranimation.model.Rig;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** scrub 进度越界：开发和测试里抛，正式包换成夹住后照画（用户 12-15 拿矛连点崩溃）。 */
final class ScrubRangeTest {
    private static final double EPSILON = 0.00001;

    @ParameterizedTest
    @CsvSource({"1.0761", "1.0000001", "-0.01", "NaN", "Infinity", "-Infinity"})
    void developmentRejectsOutOfRangeProgress(float progress) {
        AnimationPlayer player = new AnimationPlayer();
        var failure = assertThrows(IllegalArgumentException.class,
                () -> player.scrub(entry(), 0, progress, false /* leftHanded */));
        // 报错里带上动作和收到的值，崩溃报告一眼看得出是谁算错了。
        assertTrue(failure.getMessage().contains("range") && failure.getMessage().contains(String.valueOf(progress)),
                failure.getMessage());
    }

    @ParameterizedTest
    @CsvSource({"1.0761, 1", "1.5, 1", "Infinity, 1", "-0.01, 0", "-Infinity, 0", "NaN, 0"})
    void releaseClampsAndKeepsPlaying(float progress, float expected) {
        List<String> seen = new ArrayList<>();
        AnimationPlayer.outOfRangeProgress((id, value) -> {
            seen.add(id + "=" + value);
            return AnimationPlayer.clampProgress(value);
        });
        try {
            AnimationPlayer player = new AnimationPlayer();
            player.scrub(entry(), 0, progress, false /* leftHanded */);
            assertEquals(List.of("range=" + progress), seen);
            assertEquals(100 * expected, angle(player, 1), EPSILON);
        } finally {
            AnimationPlayer.outOfRangeProgress(AnimationPlayer.DEFAULT_OUT_OF_RANGE);
        }
    }

    @Test
    void strengthStopsPartWayAndMayChangeOnTheNextSample() {
        // 送远的一段按比例叠在下面那层上；下一下换了比例，同一个实例跟着换。
        AnimationPlayer player = new AnimationPlayer();
        player.scrub(entry(), 0, 1, false /* leftHanded */, 0.4);
        assertEquals(40, angle(player, 1), EPSILON);
        player.scrub(entry(), 1, 1, false /* leftHanded */, 0.9);
        assertEquals(90, angle(player, 2), EPSILON);
        assertThrows(IllegalArgumentException.class, () -> player.scrub(entry(), 2, 1, false /* leftHanded */, 0));
    }

    @Test
    void inRangeProgressNeverReachesTheHandler() {
        AnimationPlayer.outOfRangeProgress((id, value) -> {
            throw new AssertionError("范围内的进度不该经过越界处理: " + value);
        });
        try {
            AnimationPlayer player = new AnimationPlayer();
            for (float progress : new float[]{0, 0.5f, 1}) {
                player.scrub(entry(), progress, progress, false /* leftHanded */);
            }
        } finally {
            AnimationPlayer.outOfRangeProgress(AnimationPlayer.DEFAULT_OUT_OF_RANGE);
        }
    }

    private static double angle(AnimationPlayer player, double time) {
        return player.sample(Rig.zeroPose(), time, false /* firstPerson */)
                [BoneId.R_FOREARM.ordinal()].rotation().x();
    }

    private static AnimationEntry entry() {
        var document = JsonParser.parseString("""
                {"format_version":"1.8.0","animations":{"test":{"animation_length":1,"bones":{"r_forearm":{
                  "rotation":{"0":[0,0,0],"1":[-100,0,0]}}}}}}
                """).getAsJsonObject();
        AnimationClip clip = AnimationClip.parse(document, "test", message -> { throw new AssertionError(message); });
        var metadata = JsonParser.parseString("""
                {"id":"range","file":"animations/test.animation.json","mask":"r_arm",
                 "priority":0,"blend_in":0,"blend_out":0.1,"hand":"none","fpv":false}
                """).getAsJsonObject();
        return AnimationEntry.parse(metadata, clip);
    }
}
