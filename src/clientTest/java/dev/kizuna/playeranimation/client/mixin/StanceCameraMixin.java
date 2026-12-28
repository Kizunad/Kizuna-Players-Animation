package dev.kizuna.playeranimation.client.mixin;

import dev.kizuna.playeranimation.client.StanceDuoRecording;
import dev.kizuna.playeranimation.client.StanceReviewRecording;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 架势实拍：镜头跟着本机玩家，从录像给的角度取景；画的是玩家自己，不是替身。 */
@Mixin(Camera.class)
abstract class StanceCameraMixin {
    private static final double DISTANCE = 3.4;
    private static final double HEIGHT = 1.05;

    @Shadow private boolean detached;
    @Shadow protected abstract void setRotation(float yaw, float pitch);
    @Shadow protected abstract void setPosition(Vec3 position);

    @Inject(method = "alignWithEntity", at = @At("HEAD"), cancellable = true)
    private void film(CallbackInfo callback) {
        Vec3 side = StanceDuoRecording.sideCamera();
        if (side != null) {
            setRotation(-90, 0);
            setPosition(side);
            detached = true;
            callback.cancel();
            return;
        }
        Float angle = StanceReviewRecording.angle();
        if (angle != null) {
            var player = Minecraft.getInstance().player;
            float yaw = player.getYRot() + angle;
            setRotation(yaw + 180, 0);
            setPosition(player.position().add(Vec3.directionFromRotation(0, yaw).scale(DISTANCE)).add(0, HEIGHT, 0));
            detached = true;
            callback.cancel();
        }
    }
}
