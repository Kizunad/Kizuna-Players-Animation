package dev.kizuna.playeranimation.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** 蛇拐弯时身子沿走过的路弯；朝向按原版口径，向右为正，0 朝 +z。 */
class SerpentTrailTest {
    private static final double FRAME = 1 / 60.0;
    private double x;
    private double z;
    private double now;

    private void walk(SerpentTrail trail, double blocks, float yaw) {
        int frames = (int) Math.round(blocks / 0.02);
        for (int i = 0; i < frames; i++) {
            x -= Math.sin(Math.toRadians(yaw)) * 0.02;
            z += Math.cos(Math.toRadians(yaw)) * 0.02;
            now += FRAME;
            trail.step(x, z, yaw, now);
        }
    }

    @Test
    void straightRoadsDoNotBend() {
        var trail = new SerpentTrail();
        walk(trail, 3, 30);
        for (double behind = 0; behind < 2.5; behind += 0.25) {
            assertEquals(0, trail.turned(behind), 1e-3);
        }
        assertEquals(1, trail.weight(), 1e-6);
    }

    @Test
    void theBodyTurnsWhereTheHeadTurned() {
        var trail = new SerpentTrail();
        walk(trail, 3, 0);
        walk(trail, 1, 40);
        assertEquals(0, trail.turned(0.8), 1e-3);
        assertEquals(-40, trail.turned(1.3), 1e-3);
    }

    @Test
    void crossingDueNorthDoesNotSpin() {
        var trail = new SerpentTrail();
        walk(trail, 2, 170);
        walk(trail, 1, -170);
        assertEquals(-20, trail.turned(1.5), 1e-3);
    }

    @Test
    void restingFadesBackToTheClipAndTeleportsForget() {
        var trail = new SerpentTrail();
        walk(trail, 2, 0);
        walk(trail, 0.5, 90);
        for (int i = 0; i < 60; i++) {
            now += FRAME;
            trail.step(x, z, 90, now);
        }
        assertEquals(0, trail.weight(), 1e-6);
        assertTrue(trail.turned(1) < -80);
        now += FRAME;
        trail.step(x + 50, z, 90, now);
        assertEquals(0, trail.turned(1), 1e-3);
    }
}
