package dev.kizuna.playeranimation.client;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalAnimationClockTest {
    private static final double TICK_SECONDS = 1.0 / 20;
    private static final double EPSILON = 1e-9;

    @BeforeEach
    void clearFeel() {
        LocalAnimationClock.resetFeel();
        LocalAnimationClock.step(true);
    }

    @Test
    void pausedOrFrozenTicksDoNotAdvanceTheClock() {
        // 暂停、/tick freeze 期间招式停在原处，帧内插值也不再往前推。
        double before = LocalAnimationClock.seconds(0);
        for (int tick = 0; tick < 40; tick++) {
            LocalAnimationClock.step(false);
        }
        assertEquals(before, LocalAnimationClock.seconds(0), EPSILON);
        assertEquals(before, LocalAnimationClock.seconds(0.9f), EPSILON);
        LocalAnimationClock.step(true);
        assertEquals(before + TICK_SECONDS, LocalAnimationClock.seconds(0), EPSILON);
    }

    @Test
    void hitStopDoesNotRunOutWhilePaused() {
        // 顿帧剩余时长只在时钟走的时候扣，暂停回来仍然顿住。
        LocalAnimationClock.hold(3);
        for (int tick = 0; tick < 10; tick++) {
            LocalAnimationClock.step(false);
        }
        double held = LocalAnimationClock.seconds(0);
        for (int tick = 0; tick < 3; tick++) {
            LocalAnimationClock.step(true);
        }
        assertEquals(held, LocalAnimationClock.seconds(0), EPSILON);
        LocalAnimationClock.step(true);
        assertEquals(held + TICK_SECONDS, LocalAnimationClock.seconds(0), EPSILON);
    }

    @Test
    void nanSlowMotionIsRejectedAndLeavesTheClockFinite() {
        assertThrows(IllegalArgumentException.class, () -> AnimationFeel.slowMotion(10, Float.NaN));
        LocalAnimationClock.step(true);
        assertTrue(Double.isFinite(LocalAnimationClock.seconds(0.5f)));
    }
}
