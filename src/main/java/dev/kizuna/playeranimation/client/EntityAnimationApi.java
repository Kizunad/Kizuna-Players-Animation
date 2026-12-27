package dev.kizuna.playeranimation.client;

import com.google.protobuf.InvalidProtocolBufferException;
import dev.kizuna.playeranimation.animation.AnimationClip;
import dev.kizuna.playeranimation.animation.AutomaticAnimationPlayer;
import dev.kizuna.playeranimation.model.RigLayout;
import dev.kizuna.playeranimation.protocol.pb.EntityAnimationProtocol.EntityAnimationRequest;
import dev.kizuna.playeranimation.protocol.pb.EntityAnimationProtocol.EntityAnimationResponse;
import dev.kizuna.playeranimation.protocol.pb.EntityAnimationProtocol.Play;
import dev.kizuna.playeranimation.protocol.pb.EntityAnimationProtocol.RegisterGeometry;
import dev.kizuna.playeranimation.protocol.pb.EntityAnimationProtocol.Stop;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** 处理附属发来的实体注册、播放和停止请求。 */
public final class EntityAnimationApi {
    private EntityAnimationApi() { }

    public static byte[] exchange(byte[] payload) {
        if (!Minecraft.getInstance().isSameThread()) {
            return response("", EntityAnimationResponse.Code.INVALID_REQUEST, "必须在客户端主线程调用").toByteArray();
        }
        try {
            EntityAnimationRequest request = EntityAnimationRequest.parseFrom(payload);
            EntityAnimationResponse response = handle(request);
            return response.toByteArray();
        } catch (InvalidProtocolBufferException | IllegalArgumentException exception) {
            return response("", EntityAnimationResponse.Code.INVALID_REQUEST, exception.getMessage()).toByteArray();
        }
    }

    private static EntityAnimationResponse handle(EntityAnimationRequest request) {
        // 所有实体操作共享主线程与 Protobuf 边界，自动层不走玩家网络协议。
        return switch (request.getOperationCase()) {
            case REGISTER_GEOMETRY -> register(request);
            case PLAY -> play(request);
            case STOP -> stop(request);
            case CLEAR -> clear(request);
            case AUTOMATIC -> automatic(request);
            case BIND_GEOMETRY -> bind(request);
            case REGISTER_LAYER -> registerLayer(request);
            case OPERATION_NOT_SET -> response(request.getRequestId(), EntityAnimationResponse.Code.INVALID_REQUEST,
                    "缺少操作");
        };
    }

    private static EntityAnimationResponse automatic(EntityAnimationRequest request) {
        // 本地状态也经过同一字节边界，禁止未知资源或非法进度污染正在播放的层。
        var automatic = request.getAutomatic();
        LivingEntity entity = loadedEntity(automatic.getEntityId());
        if (entity == null) {
            return response(request.getRequestId(), EntityAnimationResponse.Code.ENTITY_NOT_LOADED, "客户端未加载目标实体");
        }
        if (entity instanceof AbstractClientPlayer || MobAnimationRegistry.model(entity) == null) {
            return response(request.getRequestId(), EntityAnimationResponse.Code.INVALID_REQUEST, "自动层需要已注册生物");
        }
        float progress = automatic.getActionProgress();
        if (!Float.isFinite(progress) || progress < 0 || progress > 1) {
            return response(request.getRequestId(), EntityAnimationResponse.Code.INVALID_REQUEST, "自动动作进度必须在 [0,1]");
        }
        if (automatic.hasBaseRate() && !AutomaticAnimationPlayer.validRate(automatic.getBaseRate())) {
            return response(request.getRequestId(), EntityAnimationResponse.Code.INVALID_REQUEST, "底层倍率超出范围");
        }
        var animations = PlayerAnimationClient.ASSETS.animations();
        String action = automatic.getActionAnimationId();
        if (!animations.containsKey(automatic.getBaseAnimationId())
                || !action.isEmpty() && !animations.containsKey(action)) {
            return response(request.getRequestId(), EntityAnimationResponse.Code.ANIMATION_NOT_FOUND, "客户端未加载自动动画");
        }
        RigLayout rig = rigOf(entity);
        if (animations.get(automatic.getBaseAnimationId()).rig() != rig
                || !action.isEmpty() && animations.get(action).rig() != rig) {
            return response(request.getRequestId(), EntityAnimationResponse.Code.RIG_MISMATCH,
                    "自动动画的骨架与实体几何（" + rig + "）不同");
        }
        PlayerAnimationClient.PLAYBACK.automaticEntity(entity, automatic);
        return response(request.getRequestId(), EntityAnimationResponse.Code.OK, "");
    }

    private static EntityAnimationResponse bind(EntityAnimationRequest request) {
        // 只认已经注册过的几何；实体不必已加载，卸载和断线由调用方和断线清理负责。
        var bind = request.getBindGeometry();
        try {
            MobAnimationRegistry.bind(bind.getEntityId(), bind.getGeometryId());
            return response(request.getRequestId(), EntityAnimationResponse.Code.OK, "");
        } catch (IllegalArgumentException exception) {
            return response(request.getRequestId(), EntityAnimationResponse.Code.GEOMETRY_INVALID,
                    exception.getMessage());
        }
    }

    private static EntityAnimationResponse register(EntityAnimationRequest request) {
        RegisterGeometry geometry = request.getRegisterGeometry();
        try {
            MobAnimationRegistry.Registration registration = new MobAnimationRegistry.Registration(
                    geometry.getGeometryId(), geometry.getGeometryJson().toByteArray(), geometry.getEntityTypesList(),
                    geometry.getOverlayGeometryId(), RigLayout.of(geometry.getRig()));
            MobAnimationRegistry.register(registration);
            return response(request.getRequestId(), EntityAnimationResponse.Code.OK, "");
        } catch (RuntimeException exception) {
            return response(request.getRequestId(), EntityAnimationResponse.Code.GEOMETRY_INVALID,
                    exception.getMessage());
        }
    }

    private static EntityAnimationResponse registerLayer(EntityAnimationRequest request) {
        // 和本体登记一样：全部校验过才替换，几何有问题只回报错，不影响已有的层。
        var layer = request.getRegisterLayer();
        try {
            MobAnimationRegistry.registerLayer(layer.getTexture(), layer.getGeometryId(),
                    layer.getGeometryJson().toByteArray(), layer.getBodyGeometryIdList());
            return response(request.getRequestId(), EntityAnimationResponse.Code.OK, "");
        } catch (RuntimeException exception) {
            return response(request.getRequestId(), EntityAnimationResponse.Code.GEOMETRY_INVALID,
                    exception.getMessage());
        }
    }

    private static EntityAnimationResponse play(EntityAnimationRequest request) {
        Play play = request.getPlay();
        LivingEntity entity = loadedEntity(play.getEntityId());
        if (entity == null) {
            return response(request.getRequestId(), EntityAnimationResponse.Code.ENTITY_NOT_LOADED,
                    "客户端未加载目标实体");
        }
        if (!(entity instanceof AbstractClientPlayer) && MobAnimationRegistry.model(entity) == null) {
            return response(request.getRequestId(), EntityAnimationResponse.Code.INVALID_REQUEST,
                    "目标实体未注册几何");
        }
        float normalizedProgress = play.getNormalizedProgress();
        if (play.hasNormalizedProgress() && (!Float.isFinite(normalizedProgress)
                || normalizedProgress < 0 || normalizedProgress > 1)) {
            return response(request.getRequestId(), EntityAnimationResponse.Code.INVALID_REQUEST,
                    "动画进度必须在 [0,1]");
        }
        if (play.hasPlaybackRate() && (play.hasNormalizedProgress() || !validRate(play.getPlaybackRate()))) {
            return response(request.getRequestId(), EntityAnimationResponse.Code.INVALID_REQUEST,
                    "播放倍率必须在 (0,1]，且不能与动画进度同时设置");
        }
        if (play.hasLane() && (play.getLane().isBlank() || play.hasNormalizedProgress()
                || entity instanceof AbstractClientPlayer)) {
            return response(request.getRequestId(), EntityAnimationResponse.Code.INVALID_REQUEST,
                    "接力道要有名字，只用于生物，且不能与动画进度同时设置");
        }
        var entry = PlayerAnimationClient.ASSETS.animations().get(play.getAnimationId());
        if (entry == null) {
            return response(request.getRequestId(), EntityAnimationResponse.Code.ANIMATION_NOT_FOUND,
                    "客户端未加载动画");
        }
        if (entry.rig() != rigOf(entity)) {
            return response(request.getRequestId(), EntityAnimationResponse.Code.RIG_MISMATCH,
                    "剪辑骨架 " + entry.rig() + " 与实体几何骨架 " + rigOf(entity) + " 不同");
        }
        startPlayback(entity, request);
        return response(request.getRequestId(), EntityAnimationResponse.Code.OK, "");
    }

    private static void startPlayback(LivingEntity entity, EntityAnimationRequest request) {
        // 玩家沿用装备与事件语义，生物只进入独立的实体播放器。
        Play play = request.getPlay();
        AnimationClip.Loop loop = loopOverride(play);
        Long startTick = null;
        if (play.hasStartTick()) {
            startTick = play.getStartTick();
        }
        float rate = play.hasPlaybackRate() ? play.getPlaybackRate() : 1;
        if (entity instanceof AbstractClientPlayer player) {
            if (play.hasNormalizedProgress()) {
                PlayerAnimationClient.PLAYBACK.scrub(player.getUUID(), play.getAnimationId(),
                        play.getNormalizedProgress());
            } else {
                PlayerAnimationClient.PLAYBACK.play(player.getUUID(), play.getAnimationId(), startTick,
                        request.getRequestId(), loop, rate);
            }
            return;
        }
        if (play.hasNormalizedProgress()) {
            PlayerAnimationClient.PLAYBACK.scrubEntity(play.getEntityId(), play.getAnimationId(),
                    play.getNormalizedProgress());
        } else {
            PlayerAnimationClient.PLAYBACK.playEntity(play.getEntityId(), play.getAnimationId(), startTick,
                    request.getRequestId(), loop, rate, play.hasLane() ? play.getLane() : null);
        }
    }

    private static EntityAnimationResponse stop(EntityAnimationRequest request) {
        Stop stop = request.getStop();
        if (stop.getTargetCase() == Stop.TargetCase.TARGET_NOT_SET
                || stop.getTargetCase() == Stop.TargetCase.ALL && !stop.getAll()
                || stop.getTargetCase() == Stop.TargetCase.ANIMATION_ID && stop.getAnimationId().isBlank()) {
            return response(request.getRequestId(), EntityAnimationResponse.Code.INVALID_REQUEST, "缺少停止范围");
        }
        String animation = null;
        if (stop.getTargetCase() == Stop.TargetCase.ANIMATION_ID) {
            animation = stop.getAnimationId();
        }
        LivingEntity entity = loadedEntity(stop.getEntityId());
        if (entity instanceof AbstractClientPlayer player) {
            PlayerAnimationClient.PLAYBACK.stop(player.getUUID(), animation);
        } else {
            PlayerAnimationClient.PLAYBACK.stopEntity(stop.getEntityId(), animation);
        }
        return response(request.getRequestId(), EntityAnimationResponse.Code.OK, "");
    }

    private static EntityAnimationResponse clear(EntityAnimationRequest request) {
        LivingEntity entity = loadedEntity(request.getClear().getEntityId());
        if (entity instanceof AbstractClientPlayer player) {
            PlayerAnimationClient.PLAYBACK.remove(player.getUUID());
        }
        PlayerAnimationClient.PLAYBACK.remove(request.getClear().getEntityId());
        return response(request.getRequestId(), EntityAnimationResponse.Code.OK, "");
    }

    /** 实体几何的骨架：玩家和没注册几何的实体是人形。 */
    static RigLayout rigOf(LivingEntity entity) {
        if (entity instanceof AbstractClientPlayer) {
            return RigLayout.HUMANOID;
        }
        MobAnimationRegistry.Model model = MobAnimationRegistry.model(entity);
        return model == null ? RigLayout.HUMANOID : model.rig();
    }

    private static boolean validRate(float rate) {
        // 和玩家播放请求同一条约束：只允许放慢。
        return Float.isFinite(rate) && rate > 0 && rate <= 1;
    }

    private static AnimationClip.Loop loopOverride(Play play) {
        if (!play.hasLoop()) {
            return null;
        }
        return play.getLoop() ? AnimationClip.Loop.REPEAT : AnimationClip.Loop.ONCE;
    }

    private static LivingEntity living(Entity entity) {
        return entity instanceof LivingEntity value ? value : null;
    }

    private static LivingEntity loadedEntity(int id) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null) {
            return null;
        }
        return living(client.level.getEntity(id));
    }

    private static EntityAnimationResponse response(String requestId, EntityAnimationResponse.Code code,
                                                    String detail) {
        return EntityAnimationResponse.newBuilder()
                .setRequestId(requestId)
                .setCode(code)
                .setDetail(detail == null ? "" : detail)
                .build();
    }
}
