package dev.kizuna.playeranimation.client;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.arguments.BoolArgumentType;
import dev.kizuna.playeranimation.api.PlayerAnimationHostImpl;
import dev.kizuna.playeranimation.animation.AnimationPlayer;
import java.util.concurrent.atomic.AtomicBoolean;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class PlayerAnimationClient implements ClientModInitializer {
    public static final String ID = "kizuna_players_animation";
    public static final Logger LOG = LoggerFactory.getLogger(ID);
    private static final AtomicBoolean WARNED_SCRUB_RANGE = new AtomicBoolean();
    public static final PlayerPlayback PLAYBACK = new PlayerPlayback();
    public static final PlayerAssets ASSETS = new PlayerAssets();

    @Override
    public void onInitializeClient() {
        // 资源和时钟使用 Fabric 生命周期，渲染入口只负责取样与提交顶点。
        PlayerAnimationHostImpl.bind(EntityAnimationApi::exchange);
        // 正式包里取样进度越界不能在渲染线程崩游戏：夹进 [0,1] 照画，只提示一次；开发和测试照旧抛（同 RenderGuard 的开关）。
        AnimationPlayer.outOfRangeProgress((animationId, progress) -> RenderGuard.strict()
                ? AnimationPlayer.REJECT_OUT_OF_RANGE.accept(animationId, progress)
                : clampOutOfRange(animationId, progress));
        ClientTickEvents.END_CLIENT_TICK.register(client -> LocalAnimationClock.tick(client.level, client.isPaused()));
        ClientAnimationNetworking.register();
        AnimationArrowProperty.register();
        AnimationItemStateProperty.register();
        // 全身第一人称这一趟出错时这一帧不画身体，手臂入口随之放出原版手臂。
        LevelRenderEvents.COLLECT_SUBMITS.register(context -> RenderGuard.submit("first_person_body",
                FirstPersonBody.cameraEntityId(), context.poseStack(), () -> {
                    FirstPersonBody.render(context);
                    return true;
                }));
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(PlayerAssets.id("player_assets"), ASSETS);
        ClientTickEvents.END_CLIENT_TICK.register(PLAYBACK::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> onDisconnect(client));
        ClientEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            PLAYBACK.remove(entity.getUUID());
            PLAYBACK.remove(entity.getId());
            RenderGuard.forget(entity.getId());
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registry) -> dispatcher.register(
                ClientCommands.literal("kpa")
                        .then(ClientCommands.literal("firstperson")
                                .then(ClientCommands.argument("enabled", BoolArgumentType.bool())
                                        .executes(context -> {
                                            // 开关只影响当前客户端会话，便于对比身体与原版视角。
                                            boolean enabled = BoolArgumentType.getBool(context, "enabled");
                                            FirstPersonBody.setEnabled(enabled);
                                            context.getSource().sendFeedback(Component.literal(
                                                    enabled ? "已开启第一人称身体" : "已关闭第一人称身体"));
                                            return 1;
                                        })))
                        .then(ClientCommands.literal("play")
                                .then(ClientCommands.argument("animation", StringArgumentType.word())
                                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(ASSETS.animations().keySet(), builder))
                                        .executes(context -> {
                                            // 调试命令只影响本地玩家，不伪造联网广播或服务端动作。
                                            String id = StringArgumentType.getString(context, "animation");
                                            try {
                                                PlayerAnimations.play(context.getSource().getPlayer().getUUID(), id);
                                                context.getSource().sendFeedback(Component.literal("播放动画: " + id));
                                                return 1;
                                            } catch (IllegalArgumentException exception) {
                                                context.getSource().sendError(Component.literal(exception.getMessage()));
                                                return 0;
                                            }
                                        })))
                        .then(ClientCommands.literal("stop").executes(context -> {
                            PlayerAnimations.stopAll(context.getSource().getPlayer().getUUID());
                            context.getSource().sendFeedback(Component.literal("已停止玩家动画"));
                            return 1;
                        }))
                        .then(ClientCommands.literal("list").executes(context -> {
                            context.getSource().sendFeedback(Component.literal("已加载动画: " + String.join(", ", ASSETS.animations().keySet())));
                            return 1;
                        }))));
        LOG.info("玩家多关节动画运行时已初始化");
    }

    /** 断线时清掉本次连接的播放状态和单实体绑定。 */
    static void onDisconnect(Minecraft client) {
        // Fabric 会在 Netty 线程上（连接 channelInactive 时）发断线事件；播放表只许主线程动，转回主线程再清。
        client.execute(() -> {
            PLAYBACK.clear();
            MobAnimationRegistry.clearBindings();
        });
    }

    static float clampOutOfRange(String animationId, float progress) {
        if (WARNED_SCRUB_RANGE.compareAndSet(false, true)) {
            LOG.warn("动画 {} 的取样进度 {} 不在 [0,1]，已夹到范围内照常播放；同类情况只提示这一次", animationId, progress,
                    new IllegalArgumentException("scrub 进度越界"));
        }
        return AnimationPlayer.clampProgress(progress);
    }
}
