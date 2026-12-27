package dev.kizuna.playeranimation.server;

import dev.kizuna.playeranimation.network.AnimationPackets;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 玩家拿长兵器左键：兵器往前送到够得着的地方，前面有东西就只送到那儿，不从背后穿出去。只管画面，判定还是原版那一下。
 * 哪件兵器算哪一类由物品标签 {@code kizuna_players_animation:left_click/<类>} 定，缺省是空的，由出兵器的附属往里填。
 * NPC 和怪物判得近，照旧播短的，不走这里。
 */
public final class LongSwings {
    /** 这个人此刻能送出去几成：0 只扎近身那一下，1 是全送到。伤势、力气、疲劳从这里进来。 */
    @FunctionalInterface
    public interface Extension {
        float share(ServerPlayer player, ItemStack weapon);
    }

    /** 各家报的成数相乘。 */
    public static final Event<Extension> EXTENSION = EventFactory.createArrayBacked(Extension.class,
            extensions -> (player, weapon) -> {
                float share = 1;
                for (Extension extension : extensions) {
                    share *= Math.clamp(extension.share(player, weapon), 0f, 1f);
                }
                return share;
            });

    /**
     * 一类长兵器：两段剪辑同长、同一套时刻，近身的打底，送远的按比例叠在上面。
     * nearGap、farGap 是两段的尖端伸到最远时离够得着的边还差几格：同一类里长短不一，尖端跟着这件兵器自己的攻击范围走，
     * 所以标签里的兵器都要带攻击范围组件。数照手持模型逐件量的，取一类的中间值。
     */
    public enum Kind {
        SPEAR("spear", "spear_lunge", 2.63, 0.58, true),
        STAFF("staff", "attack_staff", 2.92, 1.38, false),
        LONG_AXE("long_axe", "attack_longaxe", 2.64, 1.16, false);

        private final TagKey<Item> tag;
        private final String clip;
        private final double nearGap;
        private final double farGap;
        /** 整段对应一下挥手，挥完就收；否则和普通挥砍一样，挥完另有收势尾段。 */
        final boolean whole;

        Kind(String tag, String clip, double nearGap, double farGap, boolean whole) {
            this.tag = TagKey.create(Registries.ITEM,
                    Identifier.fromNamespaceAndPath(AnimationPackets.MOD_ID, "left_click/" + tag));
            this.clip = clip;
            this.nearGap = nearGap;
            this.farGap = farGap;
            this.whole = whole;
        }

        String far(boolean offHand) {
            return offHand ? clip + "_off" : clip;
        }

        String near(boolean offHand) {
            return offHand ? clip + "_near_off" : clip + "_near";
        }

        /** 够得着 reach 格的兵器，尖端要停在身前 distance 格，送远的那段占几成。 */
        float share(double distance, double reach) {
            return (float) Math.clamp((distance - reach + nearGap) / (nearGap - farGap), 0, 1);
        }
    }

    private LongSwings() { }

    /** 这件兵器算哪一类；不是长兵器返回 null。标签会同步，两端都能问。 */
    public static Kind of(ItemStack weapon) {
        for (Kind kind : Kind.values()) {
            if (weapon.is(kind.tag)) {
                return kind;
            }
        }
        return null;
    }

    /** 起手时问一次：前面多远有东西、这个人还使得上几成劲。 */
    static float share(ServerPlayer player, ItemStack weapon, Kind kind) {
        // 创造模式多出来的那截只算判定，兵器没有变长。
        double reach = player.getAttackRangeWith(weapon).maxReach();
        return kind.share(obstacle(player, reach - kind.farGap), reach) * EXTENSION.invoker().share(player, weapon);
    }

    /** 准星那条线上最近的东西离眼睛几格：活物算到身子中间，方块算到表面；够得着的范围里没有就是无穷远。 */
    private static double obstacle(ServerPlayer player, double reach) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getLookAngle().scale(reach));
        HitResult wall = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player));
        double nearest = Double.POSITIVE_INFINITY;
        if (wall.getType() != HitResult.Type.MISS) {
            end = wall.getLocation();
            nearest = end.distanceTo(eye);
        }
        var body = ProjectileUtil.getEntityHitResult(player, eye, end,
                player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1),
                other -> !other.isSpectator() && other.isPickable(), eye.distanceToSqr(end));
        if (body == null) {
            return nearest;
        }
        Entity target = body.getEntity();
        return Math.min(nearest, body.getLocation().distanceTo(eye) + target.getBbWidth() / 2);
    }
}
