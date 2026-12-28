package dev.kizuna.playeranimation;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.kizuna.playeranimation.animation.AnimationClip;
import dev.kizuna.playeranimation.animation.AnimationEntry;
import dev.kizuna.playeranimation.animation.AnimationPlayer;
import dev.kizuna.playeranimation.animation.AnimationPlayer.Handedness;
import dev.kizuna.playeranimation.animation.StanceCatalog;
import dev.kizuna.playeranimation.animation.StanceCatalog.StanceClass;
import dev.kizuna.playeranimation.animation.StancePlayback;
import dev.kizuna.playeranimation.animation.StancePlayback.Motion;
import dev.kizuna.playeranimation.model.BoneId;
import dev.kizuna.playeranimation.model.Pose;
import dev.kizuna.playeranimation.model.Rig;
import dev.kizuna.playeranimation.model.Vec3;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.joml.Quaternionf;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 战斗架势怎么叠：站着整段用变体，走跑腿用步子、上身在模型空间里的朝向不变，进退和出手都不露通用站姿。 */
class StancePlaybackTest {
    private static final Path INDEX = Path.of(
            "src/main/resources/assets/kizuna_players_animation/player_anim_index.json");
    private static final String KEY_PREFIX = "animation.kizuna_players_animation.player.";
    private static final double TICK = 0.05;
    /** 度；欧拉来回转一次的误差。 */
    private static final double SAME = 0.1;
    /** 先隔开播放器首次起播的补发窗口，淡入才按平常算。 */
    private static final double START = 10;
    private static final Map<String, AnimationEntry> CLIPS = new HashMap<>();
    private static JsonObject index;

    private final AnimationPlayer player = new AnimationPlayer();
    private double now = START;

    @AfterEach
    void restoreStrictness() {
        AnimationPlayer.strictOverride(null);
    }

    @Test
    void everyVariantWalksAndRunsFacingWhereItStands() {
        for (StanceClass kind : StanceClass.values()) {
            for (String variant : kind.variants()) {
                if (StanceCatalog.ownGait(variant) || variant.equals(StanceCatalog.PLANTED)) {
                    continue;
                }
                for (Handedness hand : Handedness.values()) {
                    for (Motion motion : List.of(Motion.FORWARD, Motion.BACK, Motion.LEFT, Motion.RIGHT, Motion.RUN)) {
                        AnimationPlayer walker = new AnimationPlayer();
                        StancePlayback stance = new StancePlayback(StancePlaybackTest::clip);
                        stance.alreadyStanding();
                        double time = START;
                        for (int tick = 0; tick < 12; tick++, time += TICK) {
                            stance.update(walker, variant, motion, hand, time);
                        }
                        // 对照：同一刻只播这一种的循环段。
                        AnimationPlayer still = new AnimationPlayer();
                        still.play(clip(StanceCatalog.clip(variant, "idle")), START, hand == Handedness.LEFT);
                        Pose[] walking = walker.sample(Rig.zeroPose(), time, false);
                        Pose[] standing = still.sample(Rig.zeroPose(), time, false);
                        String label = variant + " " + motion + " " + hand;
                        assertTrue(apart(chest(walking), chest(standing)) < SAME, label + " 胸口朝向变了 "
                                + apart(chest(walking), chest(standing)));
                        same(standing, walking, BoneId.R_UPPER_ARM, label);
                        same(standing, walking, BoneId.L_FOREARM, label);
                        // 绕柄转角跟着上身层。
                        same(standing, walking, BoneId.R_ITEM, label);
                        same(standing, walking, BoneId.L_ITEM, label);
                    }
                }
            }
        }
    }

    @Test
    void walkingUsesTheSharedGaitForTheLegs() {
        StancePlayback stance = standing("sword_back");
        run(stance, "sword_back", Motion.FORWARD, 12);
        assertEquals(Set.of("stance_walk_forward", "stance_sword_back_idle"), active());
        assertEquals(180, Math.abs(player.sample(Rig.zeroPose(), now, false)[BoneId.R_ITEM.index()].rotation().x()),
                SAME, "背剑走起来剑没有调头");
        run(stance, "sword_back", Motion.RUN, 12);
        assertEquals(Set.of("stance_run", "stance_sword_back_idle"), active());
        run(stance, "sword_back", Motion.STILL, 12);
        assertEquals(Set.of("stance_sword_back_idle"), active());
    }

    @Test
    void reversedGripsKeepTheClipsWeaponDirection() {
        // 背剑、反握匕首在索引里把兵器调了头；站、走、跑、停下，手里兵器的朝向都和剪辑里一致。
        for (String variant : List.of("sword_back", "dagger_reverse")) {
            now = START;
            AnimationPlayer mover = new AnimationPlayer();
            StancePlayback stance = new StancePlayback(StancePlaybackTest::clip);
            stance.alreadyStanding();
            for (Motion motion : List.of(Motion.STILL, Motion.FORWARD, Motion.RUN, Motion.BACK, Motion.STILL)) {
                for (int tick = 0; tick < 10; tick++, now += TICK) {
                    stance.update(mover, variant, motion, Handedness.RIGHT, now);
                }
                AnimationPlayer still = new AnimationPlayer();
                still.play(clip(StanceCatalog.clip(variant, "idle")), START, false);
                Pose[] reference = still.sample(Rig.zeroPose(), now, false);
                assertTrue(apart(turn(reference, BoneId.R_ITEM), new Quaternionf()) > 90, variant + " 剪辑里没有调头");
                same(reference, mover.sample(Rig.zeroPose(), now, false), BoneId.R_ITEM, variant + " " + motion);
            }
        }
    }

    @Test
    void plantedHammerGoesOnTheShoulderWhileMoving() {
        StancePlayback stance = standing("heavy_planted");
        assertEquals(Set.of("stance_heavy_planted_idle"), active());
        run(stance, "heavy_planted", Motion.FORWARD, 12);
        assertEquals(Set.of("stance_walk_forward", "stance_heavy_shoulder_idle"), active());
        // 刚停下还扛着，站定了才放下来。
        run(stance, "heavy_planted", Motion.STILL, 8);
        assertEquals(Set.of("stance_heavy_shoulder_idle"), active());
        run(stance, "heavy_planted", Motion.STILL, 14);
        assertEquals(Set.of("stance_heavy_planted_idle"), active());
    }

    @Test
    void beastUsesItsOwnGait() {
        StancePlayback stance = standing("unarmed_beast");
        run(stance, "unarmed_beast", Motion.LEFT, 12);
        assertEquals(Set.of("stance_unarmed_beast_walk"), active());
        run(stance, "unarmed_beast", Motion.RUN, 12);
        assertEquals(Set.of("stance_unarmed_beast_run"), active());
    }

    @Test
    void startingAndStoppingNeverJerksTheArms() {
        for (String variant : List.of("unarmed_santi", "unarmed_longfist", "sword_high", "sword_back", "spear_low")) {
            now = START;
            AnimationPlayer mover = new AnimationPlayer();
            StancePlayback stance = new StancePlayback(StancePlaybackTest::clip);
            stance.alreadyStanding();
            AnimationPlayer still = new AnimationPlayer();
            still.play(clip(StanceCatalog.clip(variant, "idle")), START, false);
            List<Motion> script = List.of(Motion.STILL, Motion.FORWARD, Motion.STILL, Motion.LEFT, Motion.RUN,
                    Motion.STILL);
            for (int tick = 0; tick < script.size() * 10; tick++) {
                stance.update(mover, variant, script.get(tick / 10), Handedness.RIGHT, now);
                for (int part = 0; tick >= 5 && part < 5; part++) {
                    double time = now + part * TICK / 5;
                    Pose[] moving = mover.sample(Rig.zeroPose(), time, false);
                    Pose[] standing = still.sample(Rig.zeroPose(), time, false);
                    String label = variant + " 第 " + tick + " 刻";
                    assertTrue(apart(chest(moving), chest(standing)) < 1, label + " 胸口晃了 "
                            + apart(chest(moving), chest(standing)));
                    assertTrue(apart(turn(moving, BoneId.R_UPPER_ARM), turn(standing, BoneId.R_UPPER_ARM)) < 1, label);
                }
                now += TICK;
            }
        }
    }

    @Test
    void enteringAndLeavingPlayTheirOwnPassAndNeverTheSharedStance() {
        StancePlayback stance = new StancePlayback(StancePlaybackTest::clip);
        Set<String> seen = new HashSet<>();
        for (int tick = 0; tick < 40; tick++, now += TICK) {
            stance.update(player, "unarmed_tiger", Motion.STILL, Handedness.RIGHT, now);
            seen.addAll(active());
            if (tick > 3) {
                assertTrue(covered(), "第 " + tick + " 刻露出了原版站姿 " + active());
            }
        }
        assertEquals(Set.of("stance_unarmed_tiger_enter", "stance_unarmed_tiger_idle"), seen);
        assertEquals(Set.of("stance_unarmed_tiger_idle"), active());
        boolean showing = true;
        for (int tick = 0; tick < 40; tick++, now += TICK) {
            showing = stance.update(player, "", Motion.STILL, Handedness.RIGHT, now);
            seen.addAll(active());
            player.advance(now, (animation, event) -> { });
        }
        assertFalse(showing);
        assertTrue(player.empty(), "退出以后还挂着 " + active());
        assertTrue(seen.contains("stance_unarmed_tiger_exit"));
        assertTrue(seen.stream().allMatch(id -> id.startsWith("stance_unarmed_tiger_")), "混进了别的架势 " + seen);
    }

    @Test
    void switchingWeaponsGoesStraightToTheOtherVariant() {
        StancePlayback stance = standing("unarmed_santi");
        for (int tick = 0; tick < 12; tick++, now += TICK) {
            stance.update(player, "sword_high", Motion.STILL, Handedness.RIGHT, now);
            assertTrue(covered(), "换架时露出了原版站姿 " + active());
        }
        assertEquals(Set.of("stance_sword_high_idle"), active());
    }

    @Test
    void strikingLeavesTheLegsAloneAndReturnsToTheSameVariant() {
        StancePlayback stance = standing("sword_level");
        Pose[] before = player.sample(Rig.zeroPose(), now, false);
        player.scrub(clip("attack_main"), now, 0.4f, false);
        now += 0.05;
        Pose[] striking = player.sample(Rig.zeroPose(), now, false);
        assertTrue(apart(turn(before, BoneId.L_THIGH), turn(striking, BoneId.L_THIGH)) < 2, "出手把腿拖回了并步");
        player.stop("attack_main", now);
        run(stance, "sword_level", Motion.STILL, 8);
        assertEquals(Set.of("stance_sword_level_idle"), active());
    }

    @Test
    void strikesPointTheSameWayWhateverTheStance() {
        // 侧身的架子上出手，胸口朝向要和没摆架势时一致，不能跟着胯打偏。
        AnimationPlayer plain = new AnimationPlayer();
        plain.scrub(clip("attack_main"), START, 0.4f, false);
        for (String variant : StanceClass.SWORD.variants()) {
            AnimationPlayer fighter = new AnimationPlayer();
            StancePlayback stance = new StancePlayback(StancePlaybackTest::clip);
            stance.alreadyStanding();
            double time = START;
            for (int tick = 0; tick < 12; tick++, time += TICK) {
                stance.update(fighter, variant, Motion.STILL, Handedness.RIGHT, time);
            }
            fighter.scrub(clip("attack_main"), time, 0.4f, false);
            Pose[] pose = fighter.sample(Rig.zeroPose(), time + 0.2, false);
            Pose[] reference = plain.sample(Rig.zeroPose(), START + 0.2, false);
            Quaternionf upper = turn(reference, BoneId.WAIST).mul(turn(reference, BoneId.CHEST));
            assertTrue(apart(chest(pose), upper) < SAME, variant + " 出手偏了 " + apart(chest(pose), upper));
        }
    }

    @Test
    void stoppingEverythingElseKeepsTheStance() {
        standing("sword_low");
        player.stop(null, now);
        now += 1;
        assertEquals(Set.of("stance_sword_low_idle"), active());
    }

    @Test
    void ownFirstPersonBodyNeverShowsTheStance() {
        standing("unarmed_boxer");
        Pose[] base = Rig.zeroPose();
        Pose[] seen = player.sampleFirstPersonBody(base, now, false);
        for (BoneId bone : BoneId.ALL) {
            assertEquals(base[bone.index()], seen[bone.index()], bone.key);
        }
    }

    @Test
    void missingClipThrowsInDevelopmentAndFallsBackInRelease() {
        StancePlayback stance = new StancePlayback(id -> id.startsWith("stance_unarmed_crane") ? null : clip(id));
        AnimationPlayer.strictOverride(true);
        assertThrows(IllegalArgumentException.class,
                () -> stance.update(player, "unarmed_crane", Motion.STILL, Handedness.RIGHT, now));
        AnimationPlayer.strictOverride(false);
        StancePlayback released = new StancePlayback(id -> id.startsWith("stance_unarmed_crane") ? null : clip(id));
        run(released, "unarmed_crane", Motion.STILL, 40);
        assertEquals(Set.of("stance_idle"), active());
        run(released, "unarmed_crane", Motion.FORWARD, 12);
        assertEquals(Set.of("stance_walk_forward", "stance_idle"), active());
    }

    @Test
    void directionsUseFourSectorsWithTenDegreesOfSlack() {
        assertEquals(Motion.FORWARD, StancePlayback.direction(40, Motion.STILL));
        assertEquals(Motion.LEFT, StancePlayback.direction(50, Motion.STILL));
        assertEquals(Motion.FORWARD, StancePlayback.direction(50, Motion.FORWARD));
        assertEquals(Motion.LEFT, StancePlayback.direction(60, Motion.FORWARD));
        assertEquals(Motion.RIGHT, StancePlayback.direction(-90, Motion.BACK));
        assertEquals(Motion.BACK, StancePlayback.direction(-170, Motion.STILL));
        assertEquals(Motion.BACK, StancePlayback.direction(190, Motion.BACK));
    }

    private StancePlayback standing(String variant) {
        StancePlayback stance = new StancePlayback(StancePlaybackTest::clip);
        stance.alreadyStanding();
        run(stance, variant, Motion.STILL, 12);
        return stance;
    }

    private void run(StancePlayback stance, String variant, Motion motion, int ticks) {
        for (int tick = 0; tick < ticks; tick++, now += TICK) {
            stance.update(player, variant, motion, Handedness.RIGHT, now);
            player.advance(now, (animation, event) -> { });
        }
    }

    private Set<String> active() {
        Set<String> ids = new HashSet<>();
        player.active(now).forEach(playing -> ids.add(playing.entry().id()));
        return ids;
    }

    /** 底下的原版姿势有没有透出来：换一个底层再取样，结果一样才算盖严。 */
    private boolean covered() {
        Pose[] other = Rig.zeroPose();
        other[BoneId.L_THIGH.index()] = new Pose(Vec3.ZERO, new Vec3(60, 0, 0));
        Pose[] one = player.sample(Rig.zeroPose(), now, false);
        Pose[] two = player.sample(other, now, false);
        return apart(turn(one, BoneId.L_THIGH), turn(two, BoneId.L_THIGH)) < 3;
    }

    private static Quaternionf turn(Pose[] pose, BoneId bone) {
        Vec3 degrees = pose[bone.index()].rotation();
        return new Quaternionf().rotationZYX((float) Math.toRadians(degrees.z()), (float) Math.toRadians(degrees.y()),
                (float) Math.toRadians(degrees.x()));
    }

    private static Quaternionf chest(Pose[] pose) {
        return turn(pose, BoneId.PELVIS).mul(turn(pose, BoneId.WAIST)).mul(turn(pose, BoneId.CHEST));
    }

    private static double apart(Quaternionf one, Quaternionf other) {
        return Math.toDegrees(2 * Math.acos(Math.min(1, Math.abs(one.dot(other)))));
    }

    private static void same(Pose[] expected, Pose[] actual, BoneId bone, String label) {
        assertTrue(apart(turn(expected, bone), turn(actual, bone)) < SAME, label + " " + bone.key);
    }

    private static AnimationEntry clip(String id) {
        return CLIPS.computeIfAbsent(id, StancePlaybackTest::load);
    }

    private static AnimationEntry load(String id) {
        try {
            if (index == null) {
                index = JsonParser.parseString(Files.readString(INDEX)).getAsJsonObject();
            }
            for (var element : index.getAsJsonArray("animations")) {
                JsonObject raw = element.getAsJsonObject();
                if (raw.get("id").getAsString().equals(id)) {
                    Path file = INDEX.getParent().resolve(raw.get("file").getAsString());
                    return AnimationEntry.parse(raw, AnimationClip.parse(
                            JsonParser.parseString(Files.readString(file)).getAsJsonObject(), KEY_PREFIX + id,
                            message -> { throw new IllegalStateException(message); }));
                }
            }
            return null;
        } catch (java.io.IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
    }
}
