package dev.kizuna.playeranimation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import dev.kizuna.playeranimation.animation.AnimationClip;
import dev.kizuna.playeranimation.animation.AnimationEntry;
import dev.kizuna.playeranimation.animation.AnimationPlayer;
import dev.kizuna.playeranimation.model.BoneId;
import dev.kizuna.playeranimation.model.Pose;
import dev.kizuna.playeranimation.model.Rig;
import dev.kizuna.playeranimation.model.Vec3;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 接力道：一段接一段时不露出底层，播完停在末帧，停止才淡回底层。 */
final class LanePlaybackTest {
    private static final String KEY = "animation.kizuna_players_animation.player.test";
    private static final String LANE = "idle";
    private static final float FADE = 0.2f;
    private static final float ANGLE = 60;
    private static final double STEP = 0.01;

    @Test
    void handOverBetweenEqualPosesNeverShowsTheLayerBelow() {
        // 坐着做手势：手势末帧就是坐姿首帧。不走接力道时两段各自淡入淡出，中间底层的站姿会透出来；走接力道时角度一直不变。
        var gesture = entry("gesture", "[-60,0,0]", "", 8);
        var seated = entry("seated", "[-60,0,0]", ",\"loop\":true", 6);
        var player = new AnimationPlayer();
        player.play(gesture, 0, request(0, LANE));
        player.play(seated, 1, request(1, LANE));
        var loose = new AnimationPlayer();
        loose.play(gesture, 0, request(0, null));
        loose.play(seated, 1, request(1, null));
        double lowest = ANGLE;
        for (double time = 1; time < 1 + 2 * FADE; time += STEP) {
            assertEquals(ANGLE, thigh(player, time), 0.001, "接力时露出了底层，时刻 " + time);
            lowest = Math.min(lowest, thigh(loose, time));
        }
        assertTrue(lowest < 0.8 * ANGLE, "对照组没露出底层，这条测试就没在测东西");
    }

    @Test
    void finishedClipHoldsItsLastFrameUntilStopped() {
        // 下一段晚到（网络、服务端按整 tick 算时长）时停在末帧等，不先淡出；停止后按自己的淡出时长回到底层。
        var player = new AnimationPlayer();
        player.play(entry("gesture", "[-60,0,0]", "", 8), 0, request(0, LANE));
        player.advance(2, (animation, event) -> { });
        assertEquals(ANGLE, thigh(player, 2), 0.001);
        player.stop("gesture", 2);
        assertEquals(ANGLE / 2, thigh(player, 2 + FADE / 2), 0.01);
        player.advance(2 + FADE, (animation, event) -> { });
        assertTrue(player.empty());
    }

    @Test
    void heldFrameGivesUpWhenNothingFollows() {
        // 下一段一直没来（宿主出错、丢了消息）：等满上限就淡回底层，不一直僵着；正在淡回时来了新的一段，也不跳回末帧。
        double limit = 1 + AnimationPlayer.LANE_HOLD_SECONDS;
        var player = new AnimationPlayer();
        player.play(entry("gesture", "[-60,0,0]", "", 8), 0, request(0, LANE));
        player.advance(limit, (animation, event) -> { });
        assertEquals(ANGLE, thigh(player, limit), 0.001);
        double half = limit + FADE / 2;
        assertEquals(ANGLE / 2, thigh(player, half), 0.01);
        player.play(entry("seated", "[-60,0,0]", ",\"loop\":true", 6), half, request(half, LANE));
        assertEquals(ANGLE / 2, thigh(player, half), 0.01);
        player.advance(half + FADE, (animation, event) -> { });
        assertEquals(1, player.active(half + FADE).size());
        assertEquals(ANGLE, thigh(player, half + FADE), 0.001);
    }

    @Test
    void stoppingThePreviousClipAfterTheHandOverChangesNothing() {
        // 服务端为旧客户端照旧补发「停上一段」；接力已经接过去了，这条停止不能把垫在底下的抽走。
        var player = new AnimationPlayer();
        player.play(entry("gesture", "[-60,0,0]", "", 8), 0, request(0, LANE));
        player.play(entry("seated", "[-60,0,0]", ",\"loop\":true", 6), 1, request(1, LANE));
        player.stop("gesture", 1);
        for (double time = 1; time < 1 + 2 * FADE; time += STEP) {
            assertEquals(ANGLE, thigh(player, time), 0.001, "时刻 " + time);
        }
    }

    @Test
    void nextClipStartsFromWhereThePreviousOneWas() {
        // 打断在半路：从当时的姿势接过去，第一刻不跳；再被打断也一样，停止时整组一起淡回底层。
        var player = new AnimationPlayer();
        player.play(entry("first", "{\"0\":[0,0,0],\"1\":[-60,0,0]}", "", 8), 0, request(0, LANE));
        player.play(entry("second", "[-10,0,0]", ",\"loop\":true", 6), 0.5, request(0.5, LANE));
        assertEquals(30, thigh(player, 0.5), 0.001);
        assertEquals(20, thigh(player, 0.5 + FADE / 2), 0.01);
        double before = thigh(player, 0.6);
        player.play(entry("third", "[-50,0,0]", ",\"loop\":true", 6), 0.6, request(0.6, LANE));
        assertEquals(before, thigh(player, 0.6), 0.001);
        assertTrue(player.hasActive("first", 0.65), "还垫在底下的也算在播");
        assertEquals(50, thigh(player, 0.6 + FADE), 0.001);
        player.advance(0.6 + FADE, (animation, event) -> { });
        assertFalse(player.hasActive("first", 0.6 + FADE));
        assertEquals(1, player.active(0.6 + FADE).size());
        player.stop("third", 1);
        player.advance(1 + FADE, (animation, event) -> { });
        assertTrue(player.empty());
    }

    @Test
    void eventsUpToTheHandOverStillFire() {
        // 交接和末帧事件落在同一刻：交出去的那段补完事件才放手，之后的不再发。
        var events = new ArrayList<String>();
        var player = new AnimationPlayer();
        var give = entry("give", "[-60,0,0]", ",\"timeline\":{\"0.5\":\"hit\",\"1\":\"release\"}", 8);
        player.play(give, 0, request(0, LANE));
        player.advance(0.9, (animation, event) -> events.add(event));
        player.play(entry("seated", "[-60,0,0]", ",\"loop\":true", 6), 1, request(1, LANE));
        player.advance(1, (animation, event) -> events.add(event));
        player.advance(2, (animation, event) -> events.add(event));
        assertEquals(List.of("hit", "release"), events);
    }

    @Test
    void turnTakesTheShortWayBetweenEquivalentAngles() {
        // 同一个姿势的两种欧拉写法（绕 X 差一整圈、三轴各差半圈）之间不动，不甩一圈。
        var pose = new Pose(Vec3.ZERO, new Vec3(170, 20, 30));
        for (var same : List.of(new Vec3(-190, 20, 30), new Vec3(-10, 160, 210))) {
            var between = pose.turn(new Pose(Vec3.ZERO, same), 0.5f).rotation();
            assertEquals(20, between.y(), 0.01);
            assertEquals(30, between.z(), 0.01);
            assertEquals(170, between.x(), 0.01);
        }
    }

    private static AnimationPlayer.PlaybackRequest request(double start, String lane) {
        return new AnimationPlayer.PlaybackRequest(start, AnimationPlayer.Handedness.RIGHT, null, null, 1, lane);
    }

    private static double thigh(AnimationPlayer player, double time) {
        // 底层是中立姿势，大腿 0 度。
        return Math.abs(player.sample(Rig.zeroPose(), time, false /* firstPerson */)[BoneId.R_THIGH.ordinal()]
                .rotation().x());
    }

    private static AnimationEntry entry(String id, String rotation, String extra, int priority) {
        var json = JsonParser.parseString("{\"format_version\":\"1.8.0\",\"animations\":{\"" + KEY
                + "\":{\"animation_length\":1,\"bones\":{\"r_thigh\":{\"rotation\":" + rotation + "}}" + extra + "}}}");
        var clip = AnimationClip.parse(json.getAsJsonObject(), KEY, message -> { throw new AssertionError(message); });
        return new AnimationEntry(id, "animations/" + id + ".animation.json", AnimationEntry.Mask.FULL, priority, FADE,
                FADE, AnimationEntry.Hand.NONE, false /* firstPerson */, clip);
    }
}
