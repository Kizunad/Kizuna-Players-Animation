package dev.kizuna.playeranimation.server;

import com.google.protobuf.InvalidProtocolBufferException;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.serialization.Codec;
import dev.kizuna.playeranimation.animation.StanceCatalog;
import dev.kizuna.playeranimation.animation.StanceCatalog.StanceClass;
import dev.kizuna.playeranimation.network.AnimationPackets;
import dev.kizuna.playeranimation.protocol.pb.PlayerAnimationProtocol.StanceChoice;
import dev.kizuna.playeranimation.protocol.pb.PlayerAnimationProtocol.StanceRequest;
import dev.kizuna.playeranimation.protocol.pb.PlayerAnimationProtocol.StanceState;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 玩家的战斗架势：谁摆着、按手里东西该摆哪一种，只在服务端定，看得见他的客户端照着播。
 * 类别由物品标签 {@code kizuna_players_animation:stance/<类>} 定，认不出的按空手；只在进架势、换了手里的东西、
 * 换了选择时重新认一次。
 */
public final class ServerPlayerStances {
    private static final Logger LOG = LoggerFactory.getLogger(AnimationPackets.MOD_ID);
    /** 单手拿的几类：主手认哪一类就是哪一类，先后只在一件东西进了两类标签时有用。 */
    private static final Map<StanceClass, TagKey<Item>> TAGS = tags();
    /** 杂物每种东西一种拿法，变体名对标签。 */
    private static final Map<String, TagKey<Item>> PROPS = props();
    /** 不比锤子长、拄得住地的重兵；更长的头会扎进地里。 */
    private static final TagKey<Item> PLANTABLE = tag("heavy_plantable");
    /** 每一类选了哪一种；没选过的不在表里，按缺省。 */
    private static final AttachmentType<Map<String, String>> CHOICES = AttachmentRegistry.create(
            Identifier.fromNamespaceAndPath(AnimationPackets.MOD_ID, "stance_choices"),
            builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.STRING)).copyOnDeath()
                    // 设置页要显示现在选的是哪一种，只发给本人。
                    .syncWith(ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.STRING_UTF8,
                            StanceClass.values().length), AttachmentSyncPredicate.targetOnly()));
    private static final Map<UUID, Standing> STANDING = new HashMap<>();
    /** 刚开始看见的人，tick 末尾再补发：追踪回调早于实体生成包。 */
    private static final Set<Sight> SIGHTS = new HashSet<>();

    private record Sight(UUID target, UUID viewer) { }

    private static final class Standing {
        private Item main;
        private Item off;
        private String variant = "";
    }

    private ServerPlayerStances() { }

    static void register() {
        ServerPlayNetworking.registerGlobalReceiver(AnimationPackets.STANCE_REQUEST, (payload, context) -> {
            try {
                receive(context.player(), AnimationPackets.read(payload, StanceRequest.parser()));
            } catch (InvalidProtocolBufferException | IllegalArgumentException exception) {
                LOG.warn("客户端 {} 的架势请求无效: {}", context.player().getUUID(), exception.getMessage());
            }
        });
        EntityTrackingEvents.START_TRACKING.register((entity, viewer) -> {
            if (entity instanceof ServerPlayer target && standing(target)) {
                SIGHTS.add(new Sight(target.getUUID(), viewer.getUUID()));
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(ServerPlayerStances::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> server.execute(() ->
                STANDING.remove(handler.player.getUUID())));
        // 死亡、换维度由客户端的战斗界面重新请求；这里先收掉，不让旧架势带到新身体上。
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> leave(newPlayer));
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, origin, destination) -> {
            if (standing(player)) {
                SIGHTS.add(new Sight(player.getUUID(), player.getUUID()));
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            STANDING.clear();
            SIGHTS.clear();
        });
    }

    private static Map<StanceClass, TagKey<Item>> tags() {
        Map<StanceClass, TagKey<Item>> result = new java.util.EnumMap<>(StanceClass.class);
        for (StanceClass value : StanceClass.values()) {
            if (value != StanceClass.UNARMED && value != StanceClass.PROP) {
                result.put(value, tag(value.key()));
            }
        }
        return result;
    }

    private static Map<String, TagKey<Item>> props() {
        Map<String, TagKey<Item>> result = new LinkedHashMap<>();
        StanceClass.PROP.variants().forEach(variant -> result.put(variant, tag(variant)));
        return result;
    }

    /** 哪些东西算这一类；空手和杂物没有单独的一张标签，是 null。 */
    public static TagKey<Item> items(StanceClass kind) {
        return TAGS.get(kind);
    }

    private static TagKey<Item> tag(String name) {
        return TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(AnimationPackets.MOD_ID, "stance/" + name));
    }

    static void receive(ServerPlayer player, StanceRequest request) {
        switch (request.getActionCase()) {
            case STANDING -> {
                if (request.getStanding()) {
                    enter(player);
                } else {
                    leave(player);
                }
            }
            case CHOICE -> choose(player, request.getChoice());
            case ACTION_NOT_SET -> throw new IllegalArgumentException("架势请求没有内容");
        }
    }

    public static void enter(ServerPlayer player) {
        if (player.isAlive() && !player.isSpectator()) {
            STANDING.computeIfAbsent(player.getUUID(), ignored -> new Standing());
            refresh(player);
        }
    }

    public static void leave(ServerPlayer player) {
        if (STANDING.remove(player.getUUID()) != null) {
            broadcast(player, "");
        }
    }

    /** 此刻摆着架势。 */
    public static boolean standing(ServerPlayer player) {
        return STANDING.containsKey(player.getUUID());
    }

    /** 此刻摆着的变体，没有摆是空串。 */
    public static String variant(ServerPlayer player) {
        Standing standing = STANDING.get(player.getUUID());
        return standing == null ? "" : standing.variant;
    }

    private static void choose(ServerPlayer player, StanceChoice choice) {
        choose(player, StanceClass.find(choice.getStanceClass()).orElseThrow(() ->
                new IllegalArgumentException("没有这一类架势")), choice.getVariant());
    }

    /** 这一类以后摆这一种；正摆着的话当场换过去。 */
    public static void choose(ServerPlayer player, StanceClass kind, String variant) {
        if (!kind.selectable() || !kind.variants().contains(variant)) {
            throw new IllegalArgumentException(kind.key() + " 没有这种架势");
        }
        Map<String, String> choices = new HashMap<>(player.getAttachedOrElse(CHOICES, Map.of()));
        choices.put(kind.key(), variant);
        player.setAttached(CHOICES, Map.copyOf(choices));
        if (standing(player)) {
            refresh(player);
        }
    }

    /** 这一类选的是哪一种；没选过、或存档里的名字已经没有了，按缺省。 */
    public static String chosen(Player player, StanceClass kind) {
        String variant = player.getAttachedOrElse(CHOICES, Map.of()).get(kind.key());
        return variant != null && kind.variants().contains(variant) ? variant : kind.fallback();
    }

    /** 两只手里的东西算哪一类：先看副手的盾和成对的短兵，再看主手，都认不出按空手。 */
    public static StanceClass classOf(ItemStack main, ItemStack off) {
        if (off.is(TAGS.get(StanceClass.SHIELD))) {
            return StanceClass.SHIELD;
        }
        TagKey<Item> pair = TAGS.get(StanceClass.DUAL);
        if (main.is(pair)) {
            // 成对的只拿了一把，当单手剑使。
            return off.is(pair) ? StanceClass.DUAL : StanceClass.SWORD;
        }
        for (var entry : TAGS.entrySet()) {
            if (entry.getKey() != StanceClass.SHIELD && entry.getKey() != StanceClass.DUAL
                    && main.is(entry.getValue())) {
                return entry.getKey();
            }
        }
        return prop(main) == null ? StanceClass.UNARMED : StanceClass.PROP;
    }

    private static String prop(ItemStack main) {
        for (var entry : PROPS.entrySet()) {
            if (main.is(entry.getValue())) {
                return entry.getKey();
            }
        }
        return null;
    }

    /** 手里拿着这两样时该摆哪一种：按选择，杂物按东西，拄不住地的长兵器改扛肩。 */
    public static String fitting(Player player, ItemStack main, ItemStack off) {
        StanceClass kind = classOf(main, off);
        if (kind == StanceClass.PROP) {
            return prop(main);
        }
        String variant = chosen(player, kind);
        return variant.equals(StanceCatalog.PLANTED) && !main.is(PLANTABLE) ? StanceCatalog.SHOULDERED : variant;
    }

    private static void refresh(ServerPlayer player) {
        Standing standing = STANDING.get(player.getUUID());
        ItemStack main = player.getMainHandItem();
        ItemStack off = player.getOffhandItem();
        standing.main = main.getItem();
        standing.off = off.getItem();
        String variant = fitting(player, main, off);
        if (!variant.equals(standing.variant)) {
            standing.variant = variant;
            broadcast(player, variant);
        }
    }

    static void tick(MinecraftServer server) {
        for (UUID id : List.copyOf(STANDING.keySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null) {
                continue;
            }
            Standing standing = STANDING.get(id);
            if (!player.isAlive() || player.isSpectator()) {
                leave(player);
            } else if (standing.main != player.getMainHandItem().getItem()
                    || standing.off != player.getOffhandItem().getItem()) {
                refresh(player);
            }
        }
        for (Sight sight : SIGHTS) {
            ServerPlayer target = server.getPlayerList().getPlayer(sight.target);
            ServerPlayer viewer = server.getPlayerList().getPlayer(sight.viewer);
            if (target != null && viewer != null && standing(target)) {
                send(viewer, state(target, variant(target)).setAlreadyStanding(true).build());
            }
        }
        SIGHTS.clear();
    }

    private static StanceState.Builder state(ServerPlayer player, String variant) {
        return StanceState.newBuilder().setPlayerUuid(player.getStringUUID()).setVariant(variant);
    }

    private static void broadcast(ServerPlayer target, String variant) {
        StanceState state = state(target, variant).build();
        Set<ServerPlayer> viewers = new HashSet<>(PlayerLookup.tracking(target));
        viewers.add(target);
        for (ServerPlayer viewer : viewers) {
            send(viewer, state);
        }
    }

    private static void send(ServerPlayer viewer, StanceState state) {
        if (viewer.connection.isAcceptingMessages() && ServerPlayNetworking.canSend(viewer, AnimationPackets.STANCE)) {
            ServerPlayNetworking.send(viewer, AnimationPackets.write(AnimationPackets.STANCE, state));
        }
    }

    /** 调试用：{@code /kpa_server stance <玩家> enter|leave|<变体>}。 */
    static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("stance").then(Commands.argument("player", EntityArgument.player())
                .then(Commands.literal("enter").executes(context -> {
                    enter(EntityArgument.getPlayer(context, "player"));
                    return 1;
                }))
                .then(Commands.literal("leave").executes(context -> {
                    leave(EntityArgument.getPlayer(context, "player"));
                    return 1;
                }))
                .then(Commands.argument("variant", StringArgumentType.word())
                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                List.of(StanceClass.values()).stream()
                                        .filter(StanceClass::selectable).flatMap(kind -> kind.variants().stream()),
                                builder))
                        .executes(context -> {
                            String variant = StringArgumentType.getString(context, "variant");
                            Optional<StanceClass> kind = List.of(StanceClass.values()).stream()
                                    .filter(value -> value.selectable() && value.variants().contains(variant))
                                    .findFirst();
                            if (kind.isEmpty()) {
                                context.getSource().sendFailure(Component.literal("没有这种架势: " + variant));
                                return 0;
                            }
                            choose(EntityArgument.getPlayer(context, "player"), kind.get(), variant);
                            return 1;
                        })));
    }
}
