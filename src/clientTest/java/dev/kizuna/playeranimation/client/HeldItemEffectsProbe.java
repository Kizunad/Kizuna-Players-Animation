package dev.kizuna.playeranimation.client;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Vector3f;

/**
 * 手持物附加画面和兵器风痕样式两个口子的实拍取样：真实玩家拿钻石剑反复播一段有挥击的剪辑，
 * 逐段换登记和镜头，记下真实取帧交出来的带子、真实提交时回调到的画面。断言在 {@link HeldItemEffectsClientTest}。
 */
final class HeldItemEffectsProbe {
    enum Phase { PLAIN, STYLED, TWIN, HIDDEN, HIDDEN_EVERYONE, STYLE_FAULT, SOURCE_FAULT, BODY, FIRST_BODY, FIRST_HANDS }

    /** 一段里看到的东西。 */
    static final class Seen {
        final List<SwingTrails.Ribbon> ribbons = new ArrayList<>();
        final Map<HeldItemEffects.View, Integer> submitted = new EnumMap<>(HeldItemEffects.View.class);
        boolean finiteMounts = true;
        int framesWithoutPa;
        boolean fellBack;
    }

    static final Map<Phase, Seen> SEEN = new EnumMap<>(Phase.class);
    /** 比通用的长一截，一量就分得开。 */
    static final SwingTrails.Style LONG = style(false /* everyone */);
    static final SwingTrails.Style LONG_EVERYONE = style(true /* everyone */);
    static final SwingTrails.Style SHORT = new SwingTrails.Style(new Vector3f(0.1f, 0.5f, 0),
            new Vector3f(0.1f, 1, 0), 0x00FF00, 0, 0.2, false /* everyone */);
    private static final String CLIP = "wj_chuanwei";
    private static final int PHASE_TICKS = 40;
    private static final int REPLAY_TICKS = 20;

    private final HeldItemEffects.Source source = this::prepare;
    private ItemStack oldItem;
    private CameraType oldCamera;
    /** 正在取样的这一段，只在 begin 里换：两刻之间也会画帧，按 tick 算会提前跳到还没开始的下一段。 */
    private Phase current;
    private int tick;
    private boolean done;

    private static SwingTrails.Style style(boolean everyone) {
        return new SwingTrails.Style(new Vector3f(0, 0.5f, 0), new Vector3f(0, 2, 0), 0xFF0000, 0x0000FF, 0.4,
                everyone);
    }

    boolean tick(Minecraft client) {
        if (done) {
            return true;
        }
        if (client.gui.screen() != null) {
            return false;
        }
        Phase phase = Phase.values()[tick / PHASE_TICKS];
        int at = tick % PHASE_TICKS;
        if (tick == 0) {
            oldItem = client.player.getMainHandItem().copy();
            oldCamera = client.options.getCameraType();
            RenderGuard.resetForTest();
        }
        if (at == 0) {
            begin(client, phase);
        }
        // 服务端会把背包同步回来，每刻都放一次。
        client.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
        if (phase != Phase.FIRST_HANDS && at % REPLAY_TICKS == 0) {
            PlayerAnimationClient.PLAYBACK.play(client.player.getUUID(), CLIP);
        }
        sample(client, SEEN.get(phase));
        tick++;
        if (tick == PHASE_TICKS * Phase.values().length) {
            finish(client);
            return true;
        }
        return false;
    }

    private void begin(Minecraft client, Phase phase) {
        SEEN.put(phase, new Seen());
        current = phase;
        PlayerAnimationClient.PLAYBACK.remove(client.player.getUUID());
        SwingTrails.clear();
        HeldItemEffects.unregister(source);
        RenderGuard.strictOverride(phase == Phase.STYLE_FAULT || phase == Phase.SOURCE_FAULT ? false : null);
        SwingTrails.drawFor(entity -> phase != Phase.HIDDEN && phase != Phase.HIDDEN_EVERYONE);
        SwingTrails.styleBy(switch (phase) {
            case STYLED, HIDDEN -> (entity, arm, stack) -> stack.is(Items.DIAMOND_SWORD) ? List.of(LONG) : List.of();
            case TWIN -> (entity, arm, stack) -> List.of(LONG, SHORT);
            case HIDDEN_EVERYONE -> (entity, arm, stack) -> List.of(LONG_EVERYONE);
            case STYLE_FAULT -> (entity, arm, stack) -> {
                throw new IllegalStateException("测试注入的风痕样式故障");
            };
            default -> null;
        });
        FirstPersonBody.setEnabled(phase != Phase.FIRST_HANDS);
        boolean first = phase == Phase.FIRST_BODY || phase == Phase.FIRST_HANDS;
        client.options.setCameraType(first ? CameraType.FIRST_PERSON : CameraType.THIRD_PERSON_BACK);
        if (phase.ordinal() >= Phase.SOURCE_FAULT.ordinal()) {
            HeldItemEffects.register(source);
        }
    }

    private HeldItemEffects.Drawing prepare(HeldItemEffects.Held held) {
        if (!(held.entity() instanceof AbstractClientPlayer) || !held.stack().is(Items.DIAMOND_SWORD)) {
            return null;
        }
        Phase phase = current;
        Seen seen = SEEN.get(phase);
        seen.finiteMounts &= held.mount().isFinite();
        return (matrices, collector, light) -> {
            seen.submitted.merge(held.view(), 1, Integer::sum);
            if (phase == Phase.SOURCE_FAULT) {
                matrices.pushPose();
                throw new IllegalStateException("测试注入的附加画面故障");
            }
        };
    }

    private static void sample(Minecraft client, Seen seen) {
        // 走真实的取帧入口，和画面上那一帧同一条路。
        AvatarRenderer<AbstractClientPlayer> renderer =
                client.getEntityRenderDispatcher().getPlayerRenderer(client.player);
        AvatarRenderState state = renderer.createRenderState(client.player, 1);
        EntityFrame frame = RenderGuard.liveFrame(state);
        if (frame == null) {
            seen.framesWithoutPa++;
        } else {
            seen.ribbons.addAll(frame.trails().stream().filter(SwingTrails.Ribbon::weapon).toList());
        }
        seen.fellBack |= RenderGuard.fellBackSinceReset(client.player.getId());
    }

    private void finish(Minecraft client) {
        HeldItemEffects.unregister(source);
        SwingTrails.styleBy(null);
        SwingTrails.drawFor(entity -> true);
        SwingTrails.clear();
        FirstPersonBody.setEnabled(true);
        RenderGuard.strictOverride(null);
        RenderGuard.resetForTest();
        PlayerAnimationClient.PLAYBACK.remove(client.player.getUUID());
        client.player.setItemInHand(InteractionHand.MAIN_HAND, oldItem);
        client.options.setCameraType(oldCamera);
        done = true;
    }

    /** 一条带子最新那一处的宽。 */
    static float width(SwingTrails.Ribbon ribbon) {
        SwingTrails.Edge edge = ribbon.edges().getLast();
        return edge.inner().distance(edge.outer());
    }
}
