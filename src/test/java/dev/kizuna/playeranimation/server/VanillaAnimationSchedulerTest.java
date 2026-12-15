package dev.kizuna.playeranimation.server;

import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import dev.kizuna.playeranimation.animation.AnimationPlayer;
import dev.kizuna.playeranimation.animation.PlayerAnimationAction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.SwingAnimationType;
import net.minecraft.world.phys.Vec3;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VanillaAnimationSchedulerTest {
    @Test
    void miningCompletesFullLoopsAtEightyPercentSpeed() {
        var state = new VanillaAnimationScheduler.ToolSwingState();
        // 默认 6 tick 挥手时长：原有 4 tick 视觉循环延长为 5 tick，幅度不缩小。
        for (int tick = 0; tick <= 20; tick++) {
            assertEquals((tick % 5) * 0.08f, state.progress(true, (tick % 4) / 6f, tick, 6), 0.00001f);
        }
    }

    @Test
    void miningReleaseContinuesFromCurrentPoseAndCanResume() {
        var state = new VanillaAnimationScheduler.ToolSwingState();
        assertEquals(0, state.progress(true, 0, 40, 6), 0.00001f);
        assertEquals(0.16f, state.progress(true, 2f / 6, 42, 6), 0.00001f);
        assertEquals(0.24f, state.progress(false, 0, 43, 6), 0.00001f);
        assertEquals(0.32f, state.progress(true, 0, 44, 6), 0.00001f);
        assertEquals(0.40f, state.progress(false, 0, 45, 6), 0.00001f);
        assertEquals(0.48f, state.progress(false, 0, 46, 6), 0.00001f);
        assertEquals(1, state.progress(false, 0, 53, 6), 0.00001f);
    }

    @Test
    void miningRespectsHasteWithoutRestartingItsVisualClock() {
        var state = new VanillaAnimationScheduler.ToolSwingState();
        assertEquals(0, state.progress(true, 0, 0, 6), 0.00001f);
        assertEquals(0.08f, state.progress(true, 1f / 6, 1, 6), 0.00001f);
        assertEquals(0.20f, state.progress(true, 0.5f, 2, 4), 0.00001f);
        assertEquals(0.32f, state.progress(true, 0, 3, 4), 0.00001f);
        assertEquals(0.04f, state.progress(true, 0.25f, 4, 4), 0.00001f);
    }

    @Test
    void aSingleToolClickDoesNotStartASecondStrike() {
        var state = new VanillaAnimationScheduler.ToolSwingState();
        for (int tick = 0; tick < 6; tick++) {
            assertEquals(tick * 0.08f, state.progress(true, tick / 6f, tick, 6), 0.00001f);
        }
        assertEquals(0.48f, state.progress(false, 0, 6, 6), 0.00001f);
    }

    @Test
    void eatingBitesStayOnTheVanillaConsumptionBeat() {
        // 原版 32 tick 食物在已使用 8、12…28 tick 播放进食音效；剪辑 0.40 / 0.60 秒是两次咬下。
        for (int used = 8; used <= 28; used += 4) {
            float seconds = VanillaAnimationScheduler.loopedSecondsProgress(used, 0.80f, 0.40f, 0.80f) * 0.80f;
            float bite = used % 8 == 0 ? 0.40f : 0.60f;
            assertEquals(bite, seconds, 0.0001f, "used=" + used);
        }
    }

    @Test
    void shieldIsRaisedExactlyWhenVanillaBlockingStarts() {
        // 原版已使用 5 tick 才格挡；剪辑 0.25 秒到位，之后在 0.35–1.95 秒回绕而不回到举盾过程。
        assertEquals(0.25f, VanillaAnimationScheduler.loopedSecondsProgress(5, 1.95f, 0.35f, 1.95f) * 1.95f, 0.0001f);
        float later = VanillaAnimationScheduler.loopedSecondsProgress(45, 1.95f, 0.35f, 1.95f) * 1.95f;
        assertEquals(0.65f, later, 0.0001f);
    }

    @Test
    void bowFollowsVanillaPullAndLoopsOnlyAfterFullDraw() {
        // 原版 20 tick 满弓：拉弦段剪辑秒数 = 拉弓进度，满弓后在 1.0–1.6 秒回绕，与拉弦段首尾连续。
        // 拉弓进度按原版 BowItem.getPowerForTime：f = t/20，(f² + 2f)/3，封顶 1。
        float pull5 = (0.25f * 0.25f + 0.5f) / 3f;
        assertEquals(0, VanillaAnimationScheduler.bowProgress(0, 0) * 1.9f, 0.0001f);
        assertEquals(pull5, VanillaAnimationScheduler.bowProgress(pull5, 5) * 1.9f, 0.0001f);
        assertEquals(1.0f, VanillaAnimationScheduler.bowProgress(1, 20) * 1.9f, 0.0001f);
        assertEquals(1.3f, VanillaAnimationScheduler.bowProgress(1, 26) * 1.9f, 0.0001f);
        assertEquals(1.0f, VanillaAnimationScheduler.bowProgress(1, 32) * 1.9f, 0.0001f);
    }

    @Test
    void tridentIsReadyExactlyAtTheVanillaThrowThreshold() {
        // 原版已使用 10 tick 才能投掷：剪辑 0.50 秒后引到位，之后在 0.50–1.70 秒回绕，不进入投掷跟随段。
        assertEquals(0.50f, VanillaAnimationScheduler.loopedSecondsProgress(10, 2.15f, 0.50f, 1.70f) * 2.15f, 0.0001f);
        assertEquals(0.60f, VanillaAnimationScheduler.loopedSecondsProgress(36, 2.15f, 0.50f, 1.70f) * 2.15f, 0.0001f);
    }

    @Test
    void everyVanillaUseAnimationHasAnExplicitDecision() {
        // 26.2 新增 BUNDLE、SPEAR：每个值都要在此写明决定（null 为保留原版姿态），映射到的动作必须在目录中登记。
        Map<ItemUseAnimation, String> expected = new EnumMap<>(ItemUseAnimation.class);
        expected.put(ItemUseAnimation.NONE, "use_item");
        expected.put(ItemUseAnimation.EAT, "eat");
        expected.put(ItemUseAnimation.DRINK, "drink");
        expected.put(ItemUseAnimation.BLOCK, "block_shield");
        expected.put(ItemUseAnimation.BOW, "bow_draw");
        expected.put(ItemUseAnimation.TRIDENT, "trident_charge");
        expected.put(ItemUseAnimation.CROSSBOW, "crossbow_charge");
        expected.put(ItemUseAnimation.SPYGLASS, "spyglass");
        expected.put(ItemUseAnimation.TOOT_HORN, "toot_horn");
        expected.put(ItemUseAnimation.BRUSH, "brush");
        expected.put(ItemUseAnimation.BUNDLE, "use_item");
        expected.put(ItemUseAnimation.SPEAR, null);
        for (ItemUseAnimation animation : ItemUseAnimation.values()) {
            assertTrue(expected.containsKey(animation), "未决定的使用动画：" + animation);
            String main = expected.get(animation);
            String off = main == null ? null : main + "_off";
            assertEquals(main, VanillaAnimationScheduler.armPoseAction(animation, InteractionHand.MAIN_HAND), animation.name());
            assertEquals(off, VanillaAnimationScheduler.armPoseAction(animation, InteractionHand.OFF_HAND), animation.name());
            if (main != null) {
                assertNotNull(PlayerAnimationAction.find(main), main);
                assertNotNull(PlayerAnimationAction.find(off), off);
            }
        }
    }

    @Test
    void onlyWhackSwingsRequestTheHandSwingTemplates() {
        // 矛戳刺（STAB）与不摆臂（NONE）交还原版，即使物品同时算作工具；WHACK 仍按物品选放置、挖掘或攻击。
        for (SwingAnimationType swing : SwingAnimationType.values()) {
            String expected = swing == SwingAnimationType.WHACK ? "attack_main" : null;
            assertEquals(expected, VanillaAnimationScheduler.swingAction(swing, false, false, InteractionHand.MAIN_HAND),
                    swing.name());
        }
        assertEquals("mine_main", VanillaAnimationScheduler.swingAction(SwingAnimationType.WHACK, false, true,
                InteractionHand.MAIN_HAND));
        assertEquals("place_block_off", VanillaAnimationScheduler.swingAction(SwingAnimationType.WHACK, true, false,
                InteractionHand.OFF_HAND));
        assertNull(VanillaAnimationScheduler.swingAction(SwingAnimationType.STAB, false, true, InteractionHand.MAIN_HAND));
    }

    @Test
    void releaseTailPlaysOnceOnlyWhenTheShotFires() {
        var tail = new VanillaAnimationScheduler.ReleaseTail();
        tail.using("bow_draw", true, 1.6f, 1.9f, 1.9f);
        assertEquals(1.6f / 1.9f, tail.released(100), 0.0001f);
        assertEquals(1.9f / 1.9f, tail.released(106), 0.0001f);
        assertNull(tail.released(107));
        tail.using("bow_draw", false, 1.6f, 1.9f, 1.9f);
        assertNull(tail.released(120));
    }

    @Test
    void climbPhaseFollowsVerticalDistanceBothWays() {
        // 一个循环 = 爬升 1 格；下滑时相位倒退，挂住不动时相位不变。
        var state = new VanillaAnimationScheduler.ClimbState();
        assertEquals(0, state.progress(64.0), 0.0001f);
        assertEquals(0.25f, state.progress(64.25), 0.0001f);
        assertEquals(0.25f, state.progress(64.25), 0.0001f);
        assertEquals(0.10f, state.progress(65.10), 0.0001f);
        assertEquals(0.85f, state.progress(64.85), 0.0001f);
    }

    @Test
    void swimStrokeFollowsTheVanillaLimbClock() {
        // 全速（每 tick 位移 ≥ 0.25 格）时 26 tick 一个划臂周期；慢游按 位移 × 4 变慢，停下不前进。
        var state = new VanillaAnimationScheduler.SwimState();
        assertEquals(0, state.progress(new Vec3(0, 0, 0)), 0.0001f);
        assertEquals(1 / 26f, state.progress(new Vec3(0.3, 0, 0)), 0.0001f);
        assertEquals(1.5f / 26f, state.progress(new Vec3(0.3, 0, 0.125)), 0.0001f);
        assertEquals(1.5f / 26f, state.progress(new Vec3(0.3, 0, 0.125)), 0.0001f);
    }

    @Test
    void climbPhaseStaysInRangeWhenCoordinatesAreNotFinite() {
        // 原版会先踢掉坐标非有限的玩家；这里兜底：那一 tick 相位不动，回到有限坐标后照常累计，始终在 [0,1]。
        var state = new VanillaAnimationScheduler.ClimbState();
        assertEquals(0, state.progress(Double.NaN), 0.0001f);
        assertEquals(0, state.progress(64.0), 0.0001f);
        assertEquals(0.25f, state.progress(64.25), 0.0001f);
        assertEquals(0.25f, state.progress(Double.POSITIVE_INFINITY), 0.0001f);
        assertEquals(0.25f, state.progress(Double.NaN), 0.0001f);
        assertEquals(0.50f, state.progress(64.50), 0.0001f);
        // 双精度小数部分 0.99999999 转单精度会舍入成 1，仍在范围内。
        var near = new VanillaAnimationScheduler.ClimbState();
        near.progress(0);
        float top = near.progress(0.99999999);
        assertTrue(top >= 0 && top <= 1, "进度 " + top);
    }

    @Test
    void swimStrokeStaysInRangeWhenCoordinatesAreNotFinite() {
        var state = new VanillaAnimationScheduler.SwimState();
        assertEquals(0, state.progress(new Vec3(Double.NaN, 0, 0)), 0.0001f);
        assertEquals(0, state.progress(new Vec3(0, 0, 0)), 0.0001f);
        assertEquals(1 / 26f, state.progress(new Vec3(0.3, 0, 0)), 0.0001f);
        assertEquals(1 / 26f, state.progress(new Vec3(Double.POSITIVE_INFINITY, 0, 0)), 0.0001f);
        assertEquals(1 / 26f, state.progress(new Vec3(0, Double.NaN, 0)), 0.0001f);
        assertEquals(2 / 26f, state.progress(new Vec3(0.6, 0, 0)), 0.0001f);
    }

    @Test
    void jumpOnlyStartsAndStopsAtGroundEdges() {
        var state = new VanillaAnimationScheduler.JumpState();
        assertNull(state.progress(true, true, 0, 0));
        assertEquals(0, state.progress(true, false, 0.42, 1), 0.001);
        assertEquals(1f / 3f, state.progress(true, false, 0, 6), 0.001);
        assertEquals(2f / 3f, state.progress(true, true, 0, 12), 0.001);
        assertEquals(0, state.progress(true, false, 0.42, 14), 0.001);
        assertEquals(2f / 3f, state.progress(true, true, 0, 25), 0.001);
        assertNull(state.progress(true, true, 0, 31));
    }

    @Test
    void excludedMovementCannotStartJumpOrLeaveAStaleLandingBuffer() {
        var state = new VanillaAnimationScheduler.JumpState();
        // 骑乘、飞行和流体状态不因 onGround=false 而进入跳跃。
        assertNull(state.progress(false, false, 0.42, 0));
        assertNull(state.progress(true, true, 0, 1));
        assertEquals(0, state.progress(true, false, 0.42, 2), 0.001);
        assertNull(state.progress(false, false, -0.2, 3));
        assertNull(state.progress(true, true, 0, 4));
        // 离开飞行后确实仍在空中，则按下落速度重新采样，不演出虚假的蹬地。
        assertEquals(2f / 3f, state.progress(true, false, -0.42, 5), 0.001);
        assertEquals(2f / 3f, state.progress(true, true, 0, 6), 0.001);
        assertNull(state.progress(false, true, 0, 7));
        assertNull(state.progress(true, true, 0, 8));
    }

    @Test
    void originalProgressSourcesAreNormalizedAndClamped() {
        assertEquals(0.0f, VanillaAnimationScheduler.useProgress(32, 32), 0.0001f);
        assertEquals(0.5f, VanillaAnimationScheduler.useProgress(16, 32), 0.0001f);
        assertEquals(1.0f, VanillaAnimationScheduler.useProgress(0, 32), 0.0001f);
        assertEquals(0.0f, VanillaAnimationScheduler.useProgress(4, 0), 0.0001f);
        assertEquals(0.0f, VanillaAnimationScheduler.jumpAirProgress(0.5), 0.0001f);
        assertEquals(1.0f, VanillaAnimationScheduler.jumpAirProgress(-0.5), 0.0001f);
        assertEquals(0.0f, VanillaAnimationScheduler.jumpVelocityProgress(0.42, 0.42), 0.0001f);
        assertEquals(2f / 3f, VanillaAnimationScheduler.jumpVelocityProgress(-0.48, 0.42), 0.0001f);
        assertEquals(2f / 3f, VanillaAnimationScheduler.jumpLandingProgress(0), 0.0001f);
        assertEquals(1.0f, VanillaAnimationScheduler.jumpLandingProgress(6), 0.0001f);
        assertEquals(0.60f, VanillaAnimationScheduler.attackTailProgress(0, 6), 0.0001f);
        assertEquals(1.0f, VanillaAnimationScheduler.attackTailProgress(4, 6), 0.0001f);
    }

    @Test
    void jumpProgressFromBrokenVelocityStaysInRange() {
        // 速度坏成 NaN/无穷时服务端 scrub 会抛进服务端 tick；进度必须仍在 [0,1]。
        for (double velocity : new double[]{Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            for (double initial : new double[]{0.42, Double.NaN, Double.POSITIVE_INFINITY}) {
                float progress = VanillaAnimationScheduler.jumpVelocityProgress(velocity, initial);
                assertTrue(Float.isFinite(progress) && progress >= 0 && progress <= 1,
                        velocity + "/" + initial + " -> " + progress);
            }
        }
        assertEquals(0.0f, VanillaAnimationScheduler.jumpVelocityProgress(Double.NaN, 0.42), 0.0001f);
    }

    @Test
    void continuousStatesUseStablePhaseAndHandMirror() {
        assertEquals(0.0f, VanillaAnimationScheduler.phase(40, 20), 0.0001f);
        assertEquals(0.5f, VanillaAnimationScheduler.phase(10, 20), 0.0001f);
        assertEquals("attack_main", VanillaAnimationScheduler.handAction("attack_main", "attack_off", InteractionHand.MAIN_HAND));
        assertEquals("attack_off", VanillaAnimationScheduler.handAction("attack_main", "attack_off", InteractionHand.OFF_HAND));
        assertEquals(VanillaAnimationScheduler.Transition.START,
                VanillaAnimationScheduler.armorTransition(false, true));
        assertEquals(VanillaAnimationScheduler.Transition.NONE,
                VanillaAnimationScheduler.armorTransition(true, true));
        assertEquals(18, PlayerAnimationAction.JUMP.naturalDurationTicks());
        assertEquals(10, PlayerAnimationAction.ATTACK_OFF.naturalDurationTicks());
        assertEquals(26, PlayerAnimationAction.EQUIP_HELMET.naturalDurationTicks());
        assertEquals(50, PlayerAnimationAction.EQUIP_LEGGINGS.naturalDurationTicks());
        assertEquals(51, PlayerAnimationAction.EQUIP_BOOTS.naturalDurationTicks());
        assertEquals(47, PlayerAnimationAction.SPYGLASS.naturalDurationTicks());
        assertEquals(25, PlayerAnimationAction.CROSSBOW_CHARGE.naturalDurationTicks());
    }

    @Test
    void unknownScheduledActionThrowsInDevelopmentAndIsSkippedInRelease() {
        // 覆盖口给了动作目录里没有的剪辑（12-16 轻功快爬崩服）：开发里抛，正式包跳过不播、不崩服务器。
        try {
            AnimationPlayer.strictOverride(true);
            assertThrows(IllegalStateException.class, () -> VanillaAnimationScheduler.playable("not_a_catalog_action"));
            AnimationPlayer.strictOverride(false);
            assertFalse(VanillaAnimationScheduler.playable("not_a_catalog_action"));
            assertFalse(VanillaAnimationScheduler.playable("not_a_catalog_action"));
            assertTrue(VanillaAnimationScheduler.playable("qinggong_wall_climb_fast"));
            assertTrue(VanillaAnimationScheduler.playable("climb"));
        } finally {
            AnimationPlayer.strictOverride(null);
        }
    }
}
