package dev.kizuna.playeranimation.client;

import com.google.protobuf.InvalidProtocolBufferException;
import dev.kizuna.playeranimation.network.AnimationPackets;
import dev.kizuna.playeranimation.network.AnimationRequests;
import dev.kizuna.playeranimation.network.RequiredAnimationChannels;
import dev.kizuna.playeranimation.protocol.pb.PlayerAnimationProtocol.PlayRequest;
import dev.kizuna.playeranimation.protocol.pb.PlayerAnimationProtocol.Result;
import dev.kizuna.playeranimation.protocol.pb.PlayerAnimationProtocol.StopRequest;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** 网络线程只解码；实体查询、资源查询和播放全部安排到客户端主线程。 */
public final class ClientAnimationNetworking {
    private static final List<Result> REPLIES = new ArrayList<>();
    /** 缺剪辑的 scrub 记过日志的动画 ID；只是防刷屏，记满就不再记新的。 */
    private static final Set<String> MISSING_SCRUBS = new HashSet<>();
    private static final int MAX_MISSING_SCRUBS_LOGGED = 64;
    private static RequiredAnimationChannels channels;
    private static long ticks;
    private ClientAnimationNetworking() { }

    public static void register() {
        // 握手中的回执在主线程等待 result 通道，断开连接时不能带入下一服务器。
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            channels = new RequiredAnimationChannels(ticks);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            // 断线事件可能在 Netty 线程上发；回执队列和通道状态都由主线程的 tick 读写，转回主线程再清。
            client.execute(() -> {
                channels = null;
                REPLIES.clear();
                MISSING_SCRUBS.clear();
            });
        });
        ClientTickEvents.END_CLIENT_TICK.register(ClientAnimationNetworking::tick);
        // 26.2 的收包回调已在客户端主线程、且属于当前连接，解码后直接处理，不再排队。
        ClientPlayNetworking.registerGlobalReceiver(AnimationPackets.PLAY, (payload, context) -> {
            try {
                PlayRequest request = AnimationPackets.read(payload, PlayRequest.parser());
                Result result = play(context.client(), request);
                if (acknowledged(request, result)) {
                    reply(result);
                } else if (result.getCode() == Result.Code.ANIMATION_NOT_FOUND
                        && MISSING_SCRUBS.size() < MAX_MISSING_SCRUBS_LOGGED
                        && MISSING_SCRUBS.add(request.getAnimationId())) {
                    // 不回执的缺剪辑只在本地记一次，资源和服务端对不上时有据可查。
                    PlayerAnimationClient.LOG.warn("服务端要摆的动画 {} 客户端没有加载", request.getAnimationId());
                }
            } catch (InvalidProtocolBufferException | IllegalArgumentException exception) {
                PlayerAnimationClient.LOG.error("动画播放包无法解码: {}", exception.getMessage());
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(AnimationPackets.STOP, (payload, context) -> {
            try {
                StopRequest request = AnimationPackets.read(payload, StopRequest.parser());
                reply(stop(request));
            } catch (InvalidProtocolBufferException | IllegalArgumentException exception) {
                PlayerAnimationClient.LOG.error("动画停止包无法解码: {}", exception.getMessage());
            }
        });
    }

    /**
     * 这条播放请求要不要回执。scrub 每 tick 都可能来，摆上了不回；
     * 没摆上才回失败，服务端收到后立即重发，不等它的刷新间隔。其余请求一律回执。
     * 例外：客户端没有这段剪辑时重发也摆不上，回了只会让服务端每 tick 重发一遍；
     * 不回，服务端照常按刷新间隔补发，资源重载补上剪辑后自然恢复。
     */
    static boolean acknowledged(PlayRequest request, Result result) {
        if (!request.hasNormalizedProgress()) {
            return true;
        }
        return result.getCode() != Result.Code.OK && result.getCode() != Result.Code.ANIMATION_NOT_FOUND;
    }

    private static Result play(Minecraft client, PlayRequest request) {
        UUID player;
        try {
            player = AnimationRequests.validate(request);
        } catch (IllegalArgumentException exception) {
            return result(request.getRequestId(), Result.Code.INVALID_REQUEST, exception.getMessage());
        }
        // 在边界区分业务错误，不靠异常文字推断返回码。
        if (!PlayerAnimationClient.ASSETS.animations().containsKey(request.getAnimationId())) {
            return result(request.getRequestId(), Result.Code.ANIMATION_NOT_FOUND,
                    "客户端未加载动画 " + request.getAnimationId());
        }
        if (client.level == null || client.level.getPlayerByUUID(player) == null) {
            return result(request.getRequestId(), Result.Code.PLAYER_NOT_LOADED, "客户端未加载玩家");
        }
        float strength = 1;
        if (request.hasPlaybackStrength()) {
            strength = request.getPlaybackStrength();
        }
        if (request.hasNormalizedProgress()) {
            PlayerAnimationClient.PLAYBACK.scrub(player, request.getAnimationId(), request.getNormalizedProgress(),
                    strength);
        } else {
            Long startTick = null;
            if (request.hasStartTick()) {
                startTick = request.getStartTick();
            }
            float rate = 1;
            if (request.hasPlaybackRate()) {
                rate = request.getPlaybackRate();
            }
            PlayerAnimationClient.PLAYBACK.play(player, request.getAnimationId(),
                    startTick, request.getRequestId(), rate, strength);
        }
        return result(request.getRequestId(), Result.Code.OK, "");
    }

    private static Result stop(StopRequest request) {
        UUID player;
        try {
            player = AnimationRequests.validate(request);
        } catch (IllegalArgumentException exception) {
            return result(request.getRequestId(), Result.Code.INVALID_REQUEST, exception.getMessage());
        }
        // 校验后只剩明确的两种停止范围，未播放的玩家也成功。
        PlayerAnimationClient.PLAYBACK.stop(player,
                request.getTargetCase() == StopRequest.TargetCase.ALL ? null : request.getAnimationId());
        return result(request.getRequestId(), Result.Code.OK, "");
    }

    private static Result result(String requestId, Result.Code code, String detail) {
        // 过长的请求 ID 无法在 32 KiB 回执中原样携带，按不可关联请求返回空 ID。
        if (requestId.length() > AnimationRequests.MAX_REQUEST_ID_LENGTH) {
            requestId = "";
        }
        return Result.newBuilder().setRequestId(requestId).setCode(code).setDetail(detail).build();
    }

    private static void reply(Result result) {
        // 诊断与发送分开；正在协商的回执排队，不丢弃也不承担身体授权。
        logFailure(result);
        REPLIES.add(result);
    }

    private static void logFailure(Result result) {
        if (result.getCode() != Result.Code.OK) {
            PlayerAnimationClient.LOG.error("动画请求 {} 返回 {}: {}", result.getRequestId(), result.getCode(), result.getDetail());
        }
    }

    private static void tick(Minecraft client) {
        // 各端只检查自己要发送的通道，双方共同要求 play、stop 和 result 完整接通。
        ticks++;
        if (channels == null || client.getConnection() == null) {
            return;
        }
        try {
            if (!channels.ready(ticks, ClientPlayNetworking.canSend(AnimationPackets.RESULT))) {
                return;
            }
            for (Result result : REPLIES) {
                ClientPlayNetworking.send(AnimationPackets.write(AnimationPackets.RESULT, result));
            }
            REPLIES.clear();
        } catch (IllegalStateException missingChannels) {
            PlayerAnimationClient.LOG.error("动画接线失败", missingChannels);
            client.getConnection().getConnection().disconnect(Component.literal(missingChannels.getMessage()));
        }
    }
}
