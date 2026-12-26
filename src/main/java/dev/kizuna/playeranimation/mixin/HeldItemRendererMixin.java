package dev.kizuna.playeranimation.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.kizuna.playeranimation.client.FirstPersonBody;
import dev.kizuna.playeranimation.client.HeldItemEffects;
import dev.kizuna.playeranimation.client.PlayerMeshRenderer;
import dev.kizuna.playeranimation.client.RenderGuard;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
public abstract class HeldItemRendererMixin {
    @Inject(method = "renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;"
            + "Lnet/minecraft/world/item/ItemDisplayContext;Lcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V", at = @At("TAIL"))
    private void kpa$heldEffects(LivingEntity entity, ItemStack stack, ItemDisplayContext context, PoseStack matrices,
                                 SubmitNodeCollector collector, int light, CallbackInfo callback) {
        // 原版的第一人称手：物品刚提交完，PoseStack 还在挂点上。
        if (context.firstPerson()) {
            HeldItemEffects.vanillaHand(entity, stack, context, matrices, collector, light);
        }
    }

    @Inject(method = "submitHandsWithItems(FLcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/player/LocalPlayer;I)V",
            at = @At("HEAD"), cancellable = true)
    private void kpa$firstPerson(float delta, PoseStack matrices, SubmitNodeCollector collector,
                                 LocalPlayer player, int light, CallbackInfo callback) {
        // 全身通道已经绘制了手和物品；地图等专用显示保留原版入口。
        if (FirstPersonBody.active(player)) {
            // 身体这一趟刚退回原版（没画），手臂就交给原版画，免得第一人称没手。
            if (!FirstPersonBody.vanillaHands(player) && !RenderGuard.fellBackRecently(player.getId())) {
                callback.cancel();
            }
            return;
        }
        // 关闭全身通道时仍保留原有 fpv 手臂动画契约；提交后由原版紧接着统一绘制。
        if (RenderGuard.submit("first_person_hands", player.getId(), matrices,
                () -> PlayerMeshRenderer.firstPerson(player, delta, matrices, collector, light))) {
            callback.cancel();
        }
    }
}
