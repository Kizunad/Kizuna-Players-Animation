package dev.kizuna.playeranimation.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.kizuna.playeranimation.client.EntityFrame;
import dev.kizuna.playeranimation.client.RenderGuard;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 保留原版职业、群系、等级和覆盖层的纹理选择，只替换其几何；附属登记过附加层的贴图画那一件。 */
@Mixin(RenderLayer.class)
public abstract class MobFeatureRendererMixin {
    @WrapOperation(method = "renderColoredCutoutModel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/OrderedSubmitNodeCollector;submitModel("
                    + "Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/"
                    + "TextureAtlasSprite;I"
                    + "Lnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;)V"))
    private static void kpa$overlay(OrderedSubmitNodeCollector collector, Model<?> model, Object state,
                                    PoseStack matrices, RenderType type, int light, int overlay, int tint,
                                    TextureAtlasSprite sprite, int outlineColor,
                                    ModelFeatureRenderer.CrumblingOverlay crumbling, Operation<Void> original,
                                    @Local(argsOnly = true) Identifier texture) {
        // 覆盖层与本体共享同一次采样矩阵；职业层可能复用本体模型实例，登记时带上渲染类型区分。
        // 兜底：登记出错时这一层按原版几何提交，生物从下一帧起整只按原版画（RenderGuard 类说明）。
        EntityFrame frame = RenderGuard.liveFrame(state);
        if (frame != null) {
            RenderGuard.submitFrame("mob_overlay", frame.entityId(), matrices, () -> {
                frame.registerOverlay(model, type, texture);
                return true;
            });
        }
        original.call(collector, model, state, matrices, type, light, overlay, tint, sprite, outlineColor, crumbling);
    }
}
