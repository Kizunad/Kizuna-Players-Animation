package dev.kizuna.playeranimation.client;

import com.google.protobuf.InvalidProtocolBufferException;
import dev.kizuna.playeranimation.animation.AnimationPlayer.Handedness;
import dev.kizuna.playeranimation.animation.StanceCatalog.StanceClass;
import dev.kizuna.playeranimation.animation.StancePlayback;
import dev.kizuna.playeranimation.animation.StancePlayback.Motion;
import dev.kizuna.playeranimation.network.AnimationPackets;
import dev.kizuna.playeranimation.protocol.pb.PlayerAnimationProtocol.StanceChoice;
import dev.kizuna.playeranimation.protocol.pb.PlayerAnimationProtocol.StanceRequest;
import dev.kizuna.playeranimation.protocol.pb.PlayerAnimationProtocol.StanceState;
import dev.kizuna.playeranimation.server.ServerPlayerStances;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;

/**
 * 客户端的战斗架势：把自己的进出和选择报给服务端，再按服务端说的给每个看得见的玩家播。
 * 走还是站、往哪边走由各客户端看人物自己的位移定，不走网络。
 */
public final class PlayerStances {
    /** 每 tick 水平位移的平方，低于这个数算站着（约每秒 0.6 格）。 */
    private static final double MOVING_SQUARED = 0.0009;
    /** 站住的位移要连着这么多 tick，免得网络插值偶尔停一拍就收步。 */
    private static final int STILL_TICKS = 2;
    private static final Map<UUID, Shown> SHOWN = new HashMap<>();

    private static final class Shown {
        private final StancePlayback playback = new StancePlayback(
                // 资源重载会换掉整张表，每次现取。
                id -> PlayerAnimationClient.ASSETS.animations().get(id));
        private String variant = "";
        private Motion motion = Motion.STILL;
        private int still;
        private boolean showing;
    }

    private PlayerStances() { }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(AnimationPackets.STANCE, (payload, context) -> {
            try {
                receive(AnimationPackets.read(payload, StanceState.parser()));
            } catch (InvalidProtocolBufferException | IllegalArgumentException exception) {
                PlayerAnimationClient.LOG.error("架势包无法解码: {}", exception.getMessage());
            }
        });
        // 先于 PLAYBACK 的 tick：那边会丢掉没东西在播的播放器。
        ClientTickEvents.END_CLIENT_TICK.register(PlayerStances::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(SHOWN::clear));
    }

    /** 进出战斗架势。只在客户端主线程调用；服务端没有这条通道时什么也不做。 */
    public static void stand(boolean standing) {
        send(StanceRequest.newBuilder().setStanding(standing).build());
    }

    /** 这一类以后摆这一种，由服务端记住。 */
    public static void choose(StanceClass kind, String variant) {
        send(StanceRequest.newBuilder().setChoice(StanceChoice.newBuilder()
                .setStanceClass(kind.key()).setVariant(variant)).build());
    }

    /** 连着的服务端收不收架势请求。 */
    public static boolean available() {
        return Minecraft.getInstance().getConnection() != null
                && ClientPlayNetworking.canSend(AnimationPackets.STANCE_REQUEST);
    }

    /** 自己这一类现在选的是哪一种；服务端的还没到时按缺省。 */
    public static String chosen(StanceClass kind) {
        var player = Minecraft.getInstance().player;
        return player == null ? kind.fallback() : ServerPlayerStances.chosen(player, kind);
    }

    /** 这名玩家此刻摆着的变体，没有摆是空串。 */
    public static String variant(UUID player) {
        Shown shown = SHOWN.get(player);
        return shown == null ? "" : shown.variant;
    }

    private static void send(StanceRequest request) {
        if (available()) {
            ClientPlayNetworking.send(AnimationPackets.write(AnimationPackets.STANCE_REQUEST, request));
        }
    }

    private static void receive(StanceState state) {
        UUID id = UUID.fromString(state.getPlayerUuid());
        if (state.getVariant().isEmpty() && !SHOWN.containsKey(id)) {
            return;
        }
        Shown shown = SHOWN.computeIfAbsent(id, ignored -> new Shown());
        if (state.getAlreadyStanding()) {
            shown.playback.alreadyStanding();
        }
        shown.variant = state.getVariant();
    }

    static void forget(UUID player) {
        SHOWN.remove(player);
    }

    private static void tick(Minecraft client) {
        if (client.level == null || client.isPaused()) {
            return;
        }
        for (Iterator<Map.Entry<UUID, Shown>> entries = SHOWN.entrySet().iterator(); entries.hasNext();) {
            var entry = entries.next();
            if (!(client.level.getPlayerByUUID(entry.getKey()) instanceof AbstractClientPlayer player)) {
                // 状态包可能比人先到，留着等他出现；离开视野由实体卸载清掉。
                continue;
            }
            Shown shown = entry.getValue();
            shown.motion = motion(player, shown);
            // 潜行、游泳、骑乘这些有自己的全身姿势，这时把架势收起来，站直了再摆回去。
            String wanted = upright(player) ? shown.variant : "";
            if (wanted.isEmpty() && !shown.showing) {
                if (shown.variant.isEmpty()) {
                    entries.remove();
                }
                continue;
            }
            Handedness hand = player.getMainArm() == HumanoidArm.LEFT ? Handedness.LEFT : Handedness.RIGHT;
            shown.showing = shown.playback.update(PlayerAnimationClient.PLAYBACK.playerForStance(entry.getKey()),
                    wanted, shown.motion, hand, PlayerPlayback.now(0));
        }
    }

    private static boolean upright(AbstractClientPlayer player) {
        return player.isAlive() && !player.isSpectator() && player.getPose() == Pose.STANDING && !player.isPassenger()
                && !player.isInWater() && !player.onClimbable() && !player.getAbilities().flying;
    }

    private static Motion motion(AbstractClientPlayer player, Shown shown) {
        double x = player.getX() - player.xOld;
        double z = player.getZ() - player.zOld;
        if (x * x + z * z < MOVING_SQUARED) {
            shown.still++;
            return shown.still >= STILL_TICKS ? Motion.STILL : shown.motion;
        }
        shown.still = 0;
        if (player.isSprinting()) {
            return Motion.RUN;
        }
        // Minecraft 偏航零度朝 +Z、顺时针为正；这里左为正。
        double heading = Math.toDegrees(Math.atan2(-x, z));
        return StancePlayback.direction(player.yBodyRot - heading, shown.motion);
    }
}
