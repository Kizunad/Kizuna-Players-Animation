package dev.kizuna.playeranimation.client;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.client.Minecraft;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * 12-15 回归里客户端崩在 PlayerPlayback.tick 复制 players 时：Fabric 在 Netty 线程上发断线事件，
 * PA 在回调里直接清播放表，和主线程的 tick 交错，把 HashMap 的计数改成 -1。
 * 这里在主线程上跑，用一条别的线程扮演 Netty 线程。
 */
final class DisconnectThreadClientTest {
    private static final String ANIMATION = "wayfarer_full_draw";
    private static final int STRESS_ROUNDS = 3000;
    private static final long JOIN_MILLIS = 10_000;

    @Test
    void disconnectFromNettyThreadMustNotTouchPlaybackOffThread() throws Exception {
        // 确定性复现：另一线程发断线回调、主线程等它跑完；修前播放表已被那条线程清空，修后清理排进主线程队列。
        Minecraft client = Minecraft.getInstance();
        PlayerPlayback playback = PlayerAnimationClient.PLAYBACK;
        UUID id = client.player.getUUID();
        try {
            playback.play(id, ANIMATION);
            assertNotNull(playback.player(id));
            runOnOtherThread(() -> PlayerAnimationClient.onDisconnect(client));
            assertNotNull(playback.player(id), "断线回调在非主线程上直接清了播放表，会和主线程 tick 抢同一个 HashMap");
        } finally {
            playback.clear();
        }
    }

    @Test
    void offThreadWriteFailsFastInDevelopment() throws Exception {
        // 开发和测试环境里，任何线程越界写播放表都要当场抛错，不能悄悄改坏共享状态。
        Minecraft client = Minecraft.getInstance();
        UUID id = client.player.getUUID();
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        runOnOtherThread(() -> {
            try {
                PlayerAnimationClient.PLAYBACK.remove(id);
            } catch (IllegalStateException expected) {
                thrown.set(expected);
            }
        });
        assertTrue(thrown.get() != null, "非主线程调用 PlayerPlayback.remove 没有抛错");
    }

    @Test
    void tickSurvivesDisconnectsRacingFromAnotherThread() throws Exception {
        // 压力复现：主线程反复 play + tick，同时另一线程不停发断线回调；修前多轮内会把计数改坏或抛并发异常。
        Minecraft client = Minecraft.getInstance();
        PlayerPlayback playback = PlayerAnimationClient.PLAYBACK;
        UUID id = client.player.getUUID();
        AtomicBoolean running = new AtomicBoolean(true);
        Thread netty = new Thread(() -> {
            for (int fired = 0; running.get() && fired < STRESS_ROUNDS * 4; fired++) {
                PlayerAnimationClient.onDisconnect(client);
            }
        }, "Netty Local Client IO (test)");
        netty.setDaemon(true);
        netty.start();
        try {
            for (int round = 0; round < STRESS_ROUNDS; round++) {
                try {
                    playback.play(id, ANIMATION);
                    playback.tick(client);
                } catch (RuntimeException exception) {
                    fail("第 " + round + " 轮主线程 play/tick 出错（断线回调在别的线程改了播放表）", exception);
                }
            }
        } finally {
            running.set(false);
            netty.join(JOIN_MILLIS);
            playback.clear();
        }
        // 计数被改成负数后，这一次复制就会抛 NegativeArraySizeException。
        playback.play(id, ANIMATION);
        playback.tick(client);
        playback.clear();
    }

    private static void runOnOtherThread(Runnable action) throws Exception {
        // 模拟 Netty IO 线程：在独立线程里跑完再回到主线程断言，异常原样带回。
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            try {
                action.run();
            } catch (Throwable throwable) {
                failure.set(throwable);
            }
        }, "Netty Local Client IO (test)");
        thread.start();
        thread.join(JOIN_MILLIS);
        if (failure.get() != null) {
            throw new AssertionError("模拟 Netty 线程里出错", failure.get());
        }
    }
}
