package dev.kizuna.playeranimation.client;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** 渲染入口总兜底：正式行为下取样出错不崩、这一帧退回原版、同类只警告一次；开发行为照旧抛。 */
final class RenderGuardClientTest {
    private static final int FRAMES = 50;
    // 中间三分之一里玩家至少占这么多像素才算「还在画面上」。
    private static final double MIN_VISIBLE = 0.01;

    @AfterEach
    void restore() {
        RenderGuard.faultForTest(null);
        RenderGuard.submitFaultForTest(null);
        RenderGuard.strictOverride(null);
        RenderGuard.resetForTest();
    }

    @Test
    void releaseFallsBackToVanillaAndWarnsOnce() {
        var client = Minecraft.getInstance();
        var player = client.player;
        var renderer = client.getEntityRenderDispatcher().getPlayerRenderer(player);
        assertNotNull(EntityFrame.of(renderer.createRenderState(player, 0.5f)), "正常时本地玩家应有 PA 帧");

        RenderGuard.resetForTest();
        RenderGuard.strictOverride(false);
        RenderGuard.faultForTest(() -> new IllegalStateException("测试注入的取样故障"));
        for (int frame = 0; frame < FRAMES; frame++) {
            var state = assertDoesNotThrow(() -> renderer.createRenderState(player, 0.5f));
            assertNull(EntityFrame.of(state), "出错的这一帧不能挂半截帧数据");
        }
        assertEquals(1, RenderGuard.warnedKinds(), "连续出错只警告一次");
        assertTrue(RenderGuard.fellBackRecently(player.getId()));

        RenderGuard.faultForTest(null);
        assertNotNull(EntityFrame.of(renderer.createRenderState(player, 0.5f)), "故障消失后下一帧恢复 PA");
    }

    @Test
    void developmentStillThrows() {
        var client = Minecraft.getInstance();
        var player = client.player;
        var renderer = client.getEntityRenderDispatcher().getPlayerRenderer(player);
        RenderGuard.strictOverride(true);
        RenderGuard.faultForTest(() -> new IllegalStateException("测试注入的取样故障"));
        assertThrows(IllegalStateException.class, () -> renderer.createRenderState(player, 0.5f));
    }

    @Test
    void submitFailureRestoresThePoseStack() {
        RenderGuard.strictOverride(false);
        PoseStack stack = new PoseStack();
        stack.pushPose();
        PoseStack.Pose entered = stack.last();
        boolean handled = RenderGuard.submit("test", -1, stack, () -> {
            stack.pushPose();
            stack.pushPose();
            throw new IllegalStateException("提交到一半");
        });
        assertFalse(handled, "出错时交还原版");
        assertSame(entered, stack.last(), "PoseStack 要弹回进入时的层");
    }

    @Test
    void outOfRangeScrubClampsInReleaseAndThrowsInDevelopment() {
        var entry = PlayerAnimationClient.ASSETS.animations().get("spear_stab");
        RenderGuard.strictOverride(false);
        var release = new dev.kizuna.playeranimation.animation.AnimationPlayer();
        assertDoesNotThrow(() -> release.scrub(entry, 0, 1.13f, false));
        RenderGuard.strictOverride(true);
        var development = new dev.kizuna.playeranimation.animation.AnimationPlayer();
        assertThrows(IllegalArgumentException.class, () -> development.scrub(entry, 0, 1.13f, false));
    }

    @Test
    void realFramesKeepThePlayerOnScreen() {
        // 进测试前 RenderGuardProbe 在真实渲染里注入故障拍的图：玩家没从画面上消失，只警告了一类。
        System.out.println("[render-guard-probe] 中间区域与隐身底片不同的比例：" + RenderGuardProbe.VISIBLE
                + "，警告类数 " + RenderGuardProbe.warnedKinds);
        assertTrue(RenderGuardProbe.VISIBLE.getOrDefault("normal", 0d) > MIN_VISIBLE, "正常画面里看不到玩家");
        assertTrue(RenderGuardProbe.VISIBLE.getOrDefault("fallback", 0d) > MIN_VISIBLE, "兜底后玩家从画面上消失了");
        assertTrue(RenderGuardProbe.fellBack, "实拍时没有走兜底");
        assertEquals(1, RenderGuardProbe.warnedKinds, "实拍期间连续出错应只警告一类");
    }

    @Test
    void submitStageFailureSticksToVanillaWithoutFlicker() {
        // RenderGuardProbe 第二段：提交段出一次错后，玩家整只按原版画，不在 PA 和原版之间来回跳。
        System.out.println("[render-guard-probe] 提交段：黏住用了 " + RenderGuardProbe.stuckAfterTicks
                + " tick，之后挂回 PA 帧 " + RenderGuardProbe.attachedWhileStuck + " 次，警告类数 "
                + RenderGuardProbe.submitWarnedKinds + "，放开后恢复 " + RenderGuardProbe.recovered);
        assertTrue(RenderGuardProbe.stuckAfterTicks >= 0, "提交段故障没有让玩家退回原版");
        assertEquals(0, RenderGuardProbe.attachedWhileStuck, "退回原版后又挂回了 PA 帧（会闪）");
        assertEquals(1, RenderGuardProbe.submitWarnedKinds, "提交段连续出错应只警告一类");
        assertTrue(RenderGuardProbe.recovered, "资源重载放开后应恢复 PA");
        assertTrue(RenderGuardProbe.VISIBLE.getOrDefault("submit-fallback", 0d) > MIN_VISIBLE,
                "提交段兜底后玩家从画面上消失了");
        assertTrue(RenderGuardProbe.VISIBLE.getOrDefault("submit-fallback-later", 0d) > MIN_VISIBLE,
                "提交段兜底一秒后玩家从画面上消失了");
    }

    @Test
    void submitFrameStaysStrictInDevelopment() {
        RenderGuard.strictOverride(true);
        RenderGuard.submitFaultForTest(() -> new IllegalStateException("测试注入的提交段故障"));
        PoseStack stack = new PoseStack();
        assertThrows(IllegalStateException.class, () -> RenderGuard.submitFrame("test", -1, stack, () -> true));
        assertFalse(RenderGuard.stuckToVanilla(-1), "开发环境抛出，不黏住");
    }

    @Test
    void mobSubmitStageFailuresStickToVanillaWithoutFlicker() {
        // MobRenderGuardProbe：四只生物各在自己的提交入口出一次错，各自黏在原版上、不闪、仍在画面上。
        System.out.println("[render-guard-probe] 生物：挂帧 " + MobRenderGuardProbe.ATTACHED_BEFORE
                + "，黏住用时 " + MobRenderGuardProbe.STUCK_AFTER + "，之后挂回 PA " + MobRenderGuardProbe.ATTACHED_WHILE_STUCK
                + "，打到 " + MobRenderGuardProbe.faulted + "，警告类数 " + MobRenderGuardProbe.warnedKinds
                + "，画面比例 " + MobRenderGuardProbe.VISIBLE + "，玩家被连累 " + MobRenderGuardProbe.playerStuck);
        assertTrue(MobRenderGuardProbe.done, "生物兜底实拍没有跑完");
        for (MobRenderGuardProbe.Target target : MobRenderGuardProbe.TARGETS) {
            String type = target.type();
            assertEquals(Boolean.TRUE, MobRenderGuardProbe.ATTACHED_BEFORE.get(type), type + " 注入前没挂 PA 帧，测不到提交段");
            assertTrue(MobRenderGuardProbe.faulted.contains(target.entry() + "#" + target.id()),
                    type + " 的 " + target.entry() + " 入口没被打到");
            assertTrue(MobRenderGuardProbe.STUCK_AFTER.get(type) >= 0, type + " 提交段出错后没有退回原版");
            assertEquals(0, MobRenderGuardProbe.ATTACHED_WHILE_STUCK.get(type), type + " 退回原版后又挂回了 PA 帧（会闪）");
            assertTrue(MobRenderGuardProbe.VISIBLE.getOrDefault("mob-" + target.entry() + "-fallback", 0d) > MIN_VISIBLE,
                    type + " 兜底后生物从画面上消失了");
        }
        assertTrue(MobRenderGuardProbe.VISIBLE.getOrDefault("mob-later", 0d) > MIN_VISIBLE, "兜底一秒后生物从画面上消失了");
        assertFalse(MobRenderGuardProbe.playerStuck, "生物的故障不该连累玩家");
        assertEquals(1, MobRenderGuardProbe.warnedKinds, "同一类注入故障应只警告一次");
    }
}
