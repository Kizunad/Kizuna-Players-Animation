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
}
