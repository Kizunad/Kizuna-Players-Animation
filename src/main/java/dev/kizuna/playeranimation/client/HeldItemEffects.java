package dev.kizuna.playeranimation.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

/**
 * 手持物画出来的那一刻给别的模组的口子：手里这件东西在哪、怎么摆，跟着它再画点什么。
 *
 * <p>分两步，和原版的取帧、提交一致：{@link Source#prepare} 在取帧时调用，能读实体和物品；它返回的
 * {@link Drawing} 在物品提交之后紧接着提交，那时只能用取帧时算好的数据。</p>
 *
 * <p>挂点矩阵就是这件东西这一帧真正用来画的那个矩阵，风痕的样式也取它。以后动作让兵器离手（道具骨带着走），
 * 只要改挂点的算法，这里和风痕自动跟过去。物品自己的 display 变换不含在内。</p>
 *
 * <p>没有 PA 帧的实体（没登记动作的生物、出错退回原版的实体）不调用。物品栏里的人像也会走这条路。</p>
 *
 * <p>这里出错只丢掉附加的画面，物品和身体照画；正式包同类错误警告一次，开发和测试环境照旧抛。
 * {@code submitCustomGeometry} 里的绘制回调在这之后才跑，不在这层兜底之内，由写回调的一方自己保证。</p>
 */
public final class HeldItemEffects {
    /** 这件东西是在哪种画面里画的。 */
    public enum View {
        /** 从外面看到的整个人或生物。 */
        BODY,
        /** 第一人称，画的是完整身体。 */
        FIRST_PERSON_BODY,
        /** 第一人称，只画手臂（PA 的手臂剪辑或原版的手）。 */
        FIRST_PERSON_HANDS
    }

    /**
     * 正要画的一件手持物。
     *
     * @param mount 挂点矩阵。{@code BODY} 和 {@code FIRST_PERSON_BODY} 在实体模型坐标里；
     *              {@code FIRST_PERSON_HANDS} 在手臂绘制坐标里，走原版的手时是单位矩阵。
     * @param display 物品是按哪种 display 变换画的，附加的一方照它叠
     * @param seconds 动画时钟，秒，含帧间小数。
     */
    public record Held(LivingEntity entity, HumanoidArm arm, ItemStack stack, Matrix4f mount,
                       ItemDisplayContext display, View view, double seconds) { }

    /** 取帧时调用，每只手每帧一次；这件东西不归它管就返回 null。 */
    @FunctionalInterface
    public interface Source {
        Drawing prepare(Held held);
    }

    /** 提交时调用：PoseStack 已经在挂点上，用完要还原层数。 */
    @FunctionalInterface
    public interface Drawing {
        void submit(PoseStack matrices, SubmitNodeCollector collector, int light);
    }

    private static final List<Source> SOURCES = new CopyOnWriteArrayList<>();

    private HeldItemEffects() {
        // 只有静态入口。
    }

    /** 客户端初始化时登记一次。 */
    public static void register(Source source) {
        SOURCES.add(Objects.requireNonNull(source, "source"));
    }

    /** 只给测试用：撤掉登记。 */
    static void unregister(Source source) {
        SOURCES.remove(source);
    }

    static List<Drawing> prepare(LivingEntity entity, HumanoidArm arm, ItemStack stack, Matrix4f mount,
                                 ItemDisplayContext display, View view) {
        if (SOURCES.isEmpty() || stack.isEmpty()) {
            return List.of();
        }
        float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
        double seconds = PlayerPlayback.now(partial);
        List<Drawing> drawings = new ArrayList<>();
        for (Source source : SOURCES) {
            RenderGuard.aside("held_item_effect", null, () -> {
                // 每家给一份矩阵的副本，改坏了不影响物品本身。
                Drawing drawing = source.prepare(new Held(entity, arm, stack, new Matrix4f(mount), display,
                        view, seconds));
                if (drawing != null) {
                    drawings.add(drawing);
                }
            });
        }
        return drawings;
    }

    static void submit(List<Drawing> drawings, PoseStack matrices, SubmitNodeCollector collector, int light) {
        for (Drawing drawing : drawings) {
            RenderGuard.aside("held_item_effect", matrices, () -> drawing.submit(matrices, collector, light));
        }
    }

    /** 第一人称走原版的手时，由持物渲染的钩子在物品提交之后调用：PoseStack 就在挂点上。 */
    public static void vanillaHand(LivingEntity entity, ItemStack stack, ItemDisplayContext display,
                                   PoseStack matrices, SubmitNodeCollector collector, int light) {
        HumanoidArm arm = display.leftHand() ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
        submit(prepare(entity, arm, stack, new Matrix4f(), display, View.FIRST_PERSON_HANDS), matrices, collector, light);
    }
}
