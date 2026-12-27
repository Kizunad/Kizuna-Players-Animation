package dev.kizuna.playeranimation.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.kizuna.playeranimation.model.BoneId;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.SwingAnimationType;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

/** 出手后剪辑的进度还没到时，手臂留在原处等剪辑，不能先露出原版挥臂。 */
final class LateSwingClientTest {
    private static final float EARLY = 0.25f;
    private static final float EPSILON = 0.0001f;

    @Test
    void armWaitsForTheClipInsteadOfShowingTheVanillaSwing() {
        Minecraft client = Minecraft.getInstance();
        var renderer = client.getEntityRenderDispatcher().getPlayerRenderer(client.player);
        AvatarRenderState state = renderer.createRenderState(client.player, 1);
        state.attackArm = HumanoidArm.RIGHT;
        state.swingAnimationType = SwingAnimationType.WHACK;

        state.attackTime = 0;
        renderer.getModel().setupAnim(state);
        float resting = renderer.getModel().rightArm.xRot;
        Matrix4f still = arm(client, state);
        state.attackTime = EARLY;
        renderer.getModel().setupAnim(state);
        assertNotEquals(resting, renderer.getModel().rightArm.xRot, EPSILON, "原版这一刻确实在挥臂，对照才有意义");

        assertTrue(still.equals(arm(client, state), EPSILON), "剪辑没到就先挥了");
        assertEquals(EARLY, state.attackTime, "渲染状态要原样还回去，别的模组还要读");
    }

    private static Matrix4f arm(Minecraft client, AvatarRenderState state) {
        var renderer = client.getEntityRenderDispatcher().getPlayerRenderer(client.player);
        var frame = PlayerMeshRenderer.extract(client.player, state, renderer.getModel(), 1 /* tickDelta */);
        return frame.pose().matrices()[BoneId.R_UPPER_ARM.ordinal()];
    }
}
