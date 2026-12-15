package dev.kizuna.playeranimation.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.kizuna.playeranimation.client.EntityFrame;
import dev.kizuna.playeranimation.client.RenderGuard;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.LivingEntityEmissiveLayer;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 发光层（铜傀儡的眼睛这类）用自己另烘的一份原版模型提交，不经过 renderColoredCutoutModel；同样换成本帧的蒙皮几何，否则眼睛停在原版姿势上。 */
@Mixin(LivingEntityEmissiveLayer.class)
public abstract class MobEmissiveLayerMixin {
    @WrapOperation(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;"
            + "ILnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;FF)V",
            at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/OrderedSubmitNodeCollector;submitModel("
                    + "Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/"
                    + "TextureAtlasSprite;I"
                    + "Lnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;)V"))
    private void kpa$emissive(OrderedSubmitNodeCollector collector, Model<?> model, Object state,
                              PoseStack matrices, RenderType type, int light, int overlay, int tint,
                              TextureAtlasSprite sprite, int outlineColor,
                              ModelFeatureRenderer.CrumblingOverlay crumbling, Operation<Void> original) {
        // 发光贴图和本体同一套 UV，按覆盖层登记：没有外层几何的生物落到本体网格上。
        // 兜底：登记出错时这一层按原版几何提交，生物从下一帧起整只按原版画（RenderGuard 类说明）。
        EntityFrame frame = RenderGuard.liveFrame(state);
        if (frame != null) {
            RenderGuard.submitFrame("mob_emissive", frame.entityId(), matrices, () -> {
                frame.registerOverlay(model, type);
                return true;
            });
        }
        original.call(collector, model, state, matrices, type, light, overlay, tint, sprite, outlineColor, crumbling);
    }
}
