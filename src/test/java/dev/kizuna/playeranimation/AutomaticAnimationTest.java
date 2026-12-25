package dev.kizuna.playeranimation;

import com.google.gson.JsonParser;
import dev.kizuna.playeranimation.animation.AnimationClip;
import dev.kizuna.playeranimation.animation.AnimationEntry;
import dev.kizuna.playeranimation.animation.AnimationPlayer;
import dev.kizuna.playeranimation.animation.AutomaticAnimationPlayer;
import dev.kizuna.playeranimation.model.Pose;
import dev.kizuna.playeranimation.model.Rig;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class AutomaticAnimationTest {
    private static final Path ASSETS = Path.of("src/main/resources/assets/kizuna_players_animation");
    private static final double SAMPLE_TIME = 0.3;
    private static final double TICK_SECONDS = 0.05;
    private static final double ENDED_TIME = 2;
    private static final double HIT_TIME = 0.35;
    private static final int SWING_TICKS = 6;
    private static final float SWING_END = 0.6f;

    @Test
    void repeatedObservationKeepsClockAndCrossfadesMovement() throws Exception {
        // 实际资源的重复状态不能重启时钟，换步态的同一时刻也不能跳姿态。
        var walk = entry("walk");
        var run = entry("run");
        var automatic = new AutomaticAnimationPlayer();
        var reference = new AutomaticAnimationPlayer();
        automatic.update(walk, null, 0, AnimationPlayer.Handedness.RIGHT, 0, null);
        reference.update(walk, null, 0, AnimationPlayer.Handedness.RIGHT, 0, null);
        for (double time = TICK_SECONDS; time <= SAMPLE_TIME; time += TICK_SECONDS) {
            automatic.update(walk, null, 0, AnimationPlayer.Handedness.RIGHT, time, null);
        }
        Pose[] walking = sample(reference.playback(), SAMPLE_TIME);
        assertArrayEquals(walking, sample(automatic.playback(), SAMPLE_TIME));
        automatic.update(run, null, 0, AnimationPlayer.Handedness.RIGHT, SAMPLE_TIME, null);
        assertArrayEquals(walking, sample(automatic.playback(), SAMPLE_TIME));
        automatic.playback().advance(ENDED_TIME, (animation, event) -> { });
        assertTrue(automatic.playback().hasActive("run", ENDED_TIME));
    }

    @Test
    void unitBaseRateMatchesTheOldEntry() throws Exception {
        var walk = entry("walk");
        var plain = new AutomaticAnimationPlayer();
        var rated = new AutomaticAnimationPlayer();
        for (double time = 0; time <= ENDED_TIME; time += TICK_SECONDS) {
            plain.update(walk, null, 0, AnimationPlayer.Handedness.RIGHT, time, null);
            rated.update(new AutomaticAnimationPlayer.Base(walk, 1f), null, 0, AnimationPlayer.Handedness.RIGHT, time,
                    null);
            assertArrayEquals(sample(plain.playback(), time), sample(rated.playback(), time));
        }
    }

    @Test
    void changingTheRateKeepsThePoseAndOnlyChangesTheSpeed() throws Exception {
        // 先原速走到 0.3 秒，再加倍；加倍那一刻姿势不跳，之后 0.1 秒走完原速 0.2 秒的路。
        var walk = entry("walk");
        var rated = new AutomaticAnimationPlayer();
        var plain = new AutomaticAnimationPlayer();
        rated.update(new AutomaticAnimationPlayer.Base(walk, 1f), null, 0, AnimationPlayer.Handedness.RIGHT, 0, null);
        plain.update(walk, null, 0, AnimationPlayer.Handedness.RIGHT, 0, null);
        Pose[] before = sample(rated.playback(), SAMPLE_TIME);
        rated.update(new AutomaticAnimationPlayer.Base(walk, 2f), null, 0, AnimationPlayer.Handedness.RIGHT,
                SAMPLE_TIME, null);
        assertNear(before, sample(rated.playback(), SAMPLE_TIME));
        assertNear(sample(plain.playback(), SAMPLE_TIME + 0.2), sample(rated.playback(), SAMPLE_TIME + 0.1));
    }

    @Test
    void ratedGaitChangeCarriesThePhase() throws Exception {
        // 走到一圈的四成时换跑：盖满以后，跑也接在四成处，不从头起。
        var walk = entry("walk");
        var run = entry("run");
        double switched = walk.clip().duration() * 0.4;
        var automatic = new AutomaticAnimationPlayer();
        automatic.update(new AutomaticAnimationPlayer.Base(walk, 1f), null, 0, AnimationPlayer.Handedness.RIGHT, 0,
                null);
        automatic.update(new AutomaticAnimationPlayer.Base(run, 1f), null, 0, AnimationPlayer.Handedness.RIGHT,
                switched, null);
        var reference = new AutomaticAnimationPlayer();
        reference.update(run, null, 0, AnimationPlayer.Handedness.RIGHT, 0, null);
        double later = run.blendIn() + 0.1;
        assertNear(sample(reference.playback(), run.clip().duration() * 1.4 + later),
                sample(automatic.playback(), switched + later));
    }

    @Test
    void badRatesAreRejected() throws Exception {
        var walk = entry("walk");
        for (float rate : new float[] {0, -1, 4.5f, Float.NaN, Float.POSITIVE_INFINITY}) {
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                    () -> new AutomaticAnimationPlayer.Base(walk, rate));
        }
    }

    private static void assertNear(Pose[] expected, Pose[] actual) {
        for (int i = 0; i < expected.length; i++) {
            float[] a = values(expected[i]);
            float[] b = values(actual[i]);
            assertArrayEquals(a, b, 0.05f, "第 " + i + " 根骨");
        }
    }

    private static float[] values(Pose pose) {
        return new float[] {pose.position().x(), pose.position().y(), pose.position().z(), pose.rotation().x(),
                pose.rotation().y(), pose.rotation().z()};
    }

    @Test
    void explicitActionOverridesAutomaticAndReturnsAfterNaturalEnd() throws Exception {
        // 显式动作最后采样，完成与停止后都露出仍在推进的自动层。
        var automatic = new AutomaticAnimationPlayer();
        automatic.update(entry("walk"), entry("crossbow_hold"), 1, AnimationPlayer.Handedness.RIGHT, 0, null);
        var explicit = new AnimationPlayer();
        var request = new AnimationPlayer.PlaybackRequest(0, AnimationPlayer.Handedness.RIGHT, "cast", null);
        explicit.play(entry("attack_main"), 0, request);
        Pose[] lower = sample(automatic.playback(), SAMPLE_TIME);
        Pose[] composed = explicit.sample(lower, SAMPLE_TIME, false /* firstPerson */);
        assertNotEquals(Arrays.asList(lower), Arrays.asList(composed));
        explicit.advance(ENDED_TIME, (animation, event) -> { });
        Pose[] after = sample(automatic.playback(), ENDED_TIME);
        assertArrayEquals(after, explicit.sample(after, ENDED_TIME, false /* firstPerson */));
        assertTrue(automatic.playback().hasActive("walk", ENDED_TIME));
    }

    @Test
    void swingThatBeginsUnderTechniqueStaysHiddenAfterTheClipEnds() throws Exception {
        // 阔头钢刀后撩 0.65 秒收完，命中那次挥手 0.35 秒才起：剪辑淡出时不能露出挥砍的后半截。
        var automatic = new AutomaticAnimationPlayer();
        var explicit = technique("dao_houliao");
        for (int tick = 0; tick <= SWING_TICKS; tick++) {
            double now = HIT_TIME + tick * TICK_SECONDS;
            swing(automatic, explicit, tick, now);
            assertFalse(automatic.playback().hasActive("attack_main", now + TICK_SECONDS / 2), "第 " + tick + " 刻");
        }
        assertFalse(explicit.hasActive("dao_houliao", ENDED_TIME));
        // 收招以后再挥一下是普攻，照旧画。
        automatic.update(entry("stance_idle"), null, 0, AnimationPlayer.Handedness.RIGHT, ENDED_TIME, explicit);
        swing(automatic, explicit, 1, ENDED_TIME + TICK_SECONDS);
        assertTrue(automatic.playback().hasActive("attack_main", ENDED_TIME + 2 * TICK_SECONDS));
    }

    @Test
    void reswingAfterTheClipEndsIsDrawn() throws Exception {
        // 中间没有停顿、只是进度回退，也算新的一下：剪辑已经收掉就要画。
        var automatic = new AutomaticAnimationPlayer();
        var explicit = technique("dao_houliao");
        swing(automatic, explicit, SWING_TICKS, HIT_TIME);
        swing(automatic, explicit, 1, ENDED_TIME);
        assertTrue(automatic.playback().hasActive("attack_main", ENDED_TIME + TICK_SECONDS));
    }

    @Test
    void ordinarySwingIsDrawnWithoutCoveringClip() throws Exception {
        // 没有出招剪辑、上层只是日常姿态、或挥到一半才起式，普攻都照旧画。
        var idle = technique("idle_arms_crossed");
        for (var above : new AnimationPlayer[]{null, new AnimationPlayer(), idle}) {
            var automatic = new AutomaticAnimationPlayer();
            swing(automatic, above, 1, HIT_TIME);
            assertTrue(automatic.playback().hasActive("attack_main", HIT_TIME + TICK_SECONDS));
        }
        var automatic = new AutomaticAnimationPlayer();
        var explicit = new AnimationPlayer();
        swing(automatic, explicit, 1, 0);
        explicit.play(entry("dao_houliao"), TICK_SECONDS, false /* leftHanded */);
        swing(automatic, explicit, 2, TICK_SECONDS);
        assertTrue(automatic.playback().hasActive("attack_main", 2 * TICK_SECONDS));
    }

    private static AnimationPlayer technique(String id) throws Exception {
        // 零时刻起播一段显式剪辑，和服务端发来的播放请求同一种实例。
        var explicit = new AnimationPlayer();
        explicit.play(entry(id), 0, false /* leftHanded */);
        return explicit;
    }

    private static void swing(AutomaticAnimationPlayer automatic, AnimationPlayer above, int tick, double now)
            throws Exception {
        // 自动层每刻把原版挥手游标折成前六成进度交过来。
        float progress = SWING_END * tick / SWING_TICKS;
        automatic.update(entry("stance_idle"), entry("attack_main"), progress, AnimationPlayer.Handedness.RIGHT, now,
                above);
    }

    private static Pose[] sample(AnimationPlayer playback, double time) {
        // 从中立骨姿态取样，不允许原版举斧或交叉臂混入自动层。
        return playback.sample(Rig.zeroPose(), time, false /* firstPerson */);
    }

    private static AnimationEntry entry(String id) throws Exception {
        // 读取随模组交付的索引与片段，覆盖真实淡入淡出和掩码配置。
        var index = JsonParser.parseString(Files.readString(ASSETS.resolve("player_anim_index.json")))
                .getAsJsonObject().getAsJsonArray("animations");
        for (var element : index) {
            var raw = element.getAsJsonObject();
            if (raw.get("id").getAsString().equals(id)) {
                var json = JsonParser.parseString(Files.readString(ASSETS.resolve(raw.get("file").getAsString())))
                        .getAsJsonObject();
                String key = json.getAsJsonObject("animations").keySet().iterator().next();
                var clip = AnimationClip.parse(json, key, message -> { throw new AssertionError(message); });
                return AnimationEntry.parse(raw, clip);
            }
        }
        throw new AssertionError("缺少片段 " + id);
    }
}
