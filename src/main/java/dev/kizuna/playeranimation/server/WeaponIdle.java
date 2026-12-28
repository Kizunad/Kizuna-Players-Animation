package dev.kizuna.playeranimation.server;

import dev.kizuna.playeranimation.network.AnimationPackets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * 神兵待机：拿着登记过的兵器站定 6 秒，随机播一段把玩、练功或有灵；一动、一出手、一挨打就停，靠剪辑自己的淡出收住。
 * 哪件兵器算哪一类由物品标签 {@code kizuna_players_animation:weapon_idle/<类>} 定，标签缺省是空的，由出兵器的附属往里填。
 * 剪辑按索引里 {@code weaponidle_<类>_} 的前缀归类，新导入一段不用改这里。
 */
public final class WeaponIdle {
    /** 这段能不能播、播多快：返回 0 或负数不播，1 是原速。伤势、身体素质、认主、玩家的开关都从这里进来。 */
    @FunctionalInterface
    public interface Gate {
        float rate(ServerPlayer player, ItemStack weapon, String clip, boolean usesOffHand);
    }

    /** 各家的速率相乘；有一家不让播就不播。 */
    public static final Event<Gate> GATE = EventFactory.createArrayBacked(Gate.class,
            gates -> (player, weapon, clip, usesOffHand) -> {
                float rate = 1;
                for (Gate gate : gates) {
                    float own = gate.rate(player, weapon, clip, usesOffHand);
                    if (own <= 0) {
                        return 0;
                    }
                    rate *= own;
                }
                return rate;
            });

    static final int STILL_TICKS = 20 * 6;
    static final int COMBAT_TICKS = 20 * 10;
    /** 播完一段以后，除了 6 秒再多歇这么久以内的一段随机时间，免得一段接一段。 */
    private static final int EXTRA_REST_TICKS = 20 * 6;
    private static final String PREFIX = "weaponidle_";
    /** 有灵：兵器自己动，只有另外进了这个标签的兵器才播。 */
    private static final String SPIRITED = "spirit";
    private static final List<String> CLASSES = List.of("sword", "saber", "dagger", "heavy", "pole", "bow", SPIRITED);
    /** 要用到另一只手的段；那只手伤了、占着东西就挑别的。 */
    private static final Set<String> OFF_HAND = Set.of("weaponidle_sword_listen", "weaponidle_saber_thumb",
            "weaponidle_dagger_swap", "weaponidle_dagger_nails", "weaponidle_heavy_heft", "weaponidle_heavy_rest",
            "weaponidle_pole_orbit", "weaponidle_pole_spin", "weaponidle_bow_pluck", "weaponidle_bow_smooth");
    private static final double STILL_DISTANCE_SQUARED = 0.0004;
    private static final int CLIP_PRIORITY = 6;

    private static final class Watch {
        private Vec3 position;
        private Item weapon;
        private int still;
        private int rest;
        private int combat;
        private String playing;
        private String last;
    }

    private final Map<UUID, Watch> watches = new HashMap<>();
    private Map<String, List<String>> clips;

    void tick(MinecraftServer server) {
        for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
            tick(player);
        }
    }

    void tick(ServerPlayer player) {
        Watch watch = watches.computeIfAbsent(player.getUUID(), ignored -> new Watch());
        ItemStack weapon = player.getMainHandItem();
        boolean fighting = player.swinging || player.hurtTime > 0;
        watch.combat = fighting ? COMBAT_TICKS : Math.max(0, watch.combat - 1);
        boolean moved = watch.position == null
                || watch.position.distanceToSqr(player.position()) > STILL_DISTANCE_SQUARED;
        watch.position = player.position();
        boolean swapped = watch.weapon != weapon.getItem();
        watch.weapon = weapon.getItem();
        if (moved || swapped || fighting || disturbed(player) || ServerPlayerStances.standing(player)
                || ServerPlayerAnimations.playsOver(player, CLIP_PRIORITY, watch.playing)) {
            interrupt(player, watch);
            return;
        }
        if (watch.playing != null) {
            if (ServerPlayerAnimations.isPlaying(player, watch.playing)) {
                return;
            }
            // 自己播完了：重新数 6 秒，再多歇一会儿。
            watch.playing = null;
            watch.still = 0;
            watch.rest = player.getRandom().nextInt(EXTRA_REST_TICKS + 1);
        }
        watch.still++;
        if (watch.still < STILL_TICKS + watch.rest || watch.combat > 0) {
            return;
        }
        start(player, weapon, watch);
    }

    private static boolean disturbed(ServerPlayer player) {
        return !player.isAlive() || player.isSpectator() || player.isSleeping() || player.isPassenger()
                || player.isUsingItem() || player.isCrouching() || player.isInWater() || !player.onGround()
                || player.isFallFlying() || player.containerMenu != player.inventoryMenu;
    }

    private static void interrupt(ServerPlayer player, Watch watch) {
        if (watch.playing != null) {
            // 先于原版挥手的调度停掉，那一下挥手才画得出来。
            if (ServerPlayerAnimations.isPlaying(player, watch.playing)) {
                ServerPlayerAnimations.stop(player, watch.playing);
            }
            watch.playing = null;
        }
        watch.still = 0;
        watch.rest = 0;
    }

    private void start(ServerPlayer player, ItemStack weapon, Watch watch) {
        Map<String, Float> choices = new HashMap<>();
        for (String kind : CLASSES) {
            if (!weapon.is(tag(kind))) {
                continue;
            }
            for (String clip : clips().getOrDefault(kind, List.of())) {
                boolean offHand = OFF_HAND.contains(clip);
                if (offHand && !player.getOffhandItem().isEmpty()) {
                    continue;
                }
                float rate = GATE.invoker().rate(player, weapon, clip, offHand);
                if (rate > 0) {
                    choices.put(clip, rate);
                }
            }
        }
        if (choices.size() > 1) {
            // 不连着播同一段。
            choices.remove(watch.last);
        }
        if (choices.isEmpty()) {
            watch.still = 0;
            return;
        }
        List<String> order = choices.keySet().stream().sorted().toList();
        String chosen = order.get(player.getRandom().nextInt(order.size()));
        ServerPlayerAnimations.playFrom(player, chosen, player.level().getGameTime(), choices.get(chosen));
        watch.playing = chosen;
        watch.last = chosen;
    }

    static TagKey<Item> tag(String kind) {
        return TagKey.create(Registries.ITEM,
                Identifier.fromNamespaceAndPath(AnimationPackets.MOD_ID, "weapon_idle/" + kind));
    }

    private Map<String, List<String>> clips() {
        if (clips == null) {
            clips = byClass(ServerPlayerAnimations.animationIds());
        }
        return clips;
    }

    /** 按前缀分类；带前缀却对不上任何一类的是写错了名字，直接报错。 */
    static Map<String, List<String>> byClass(List<String> ids) {
        Map<String, List<String>> result = new HashMap<>();
        for (String id : ids) {
            if (!id.startsWith(PREFIX)) {
                continue;
            }
            String kind = CLASSES.stream().filter(name -> id.startsWith(PREFIX + name + "_")).findFirst()
                    .orElseThrow(() -> new IllegalStateException("神兵待机剪辑对不上兵器类别: " + id));
            result.computeIfAbsent(kind, ignored -> new ArrayList<>()).add(id);
        }
        return Map.copyOf(result);
    }

    void clear(UUID player) {
        watches.remove(player);
    }

    void clear() {
        watches.clear();
    }
}
