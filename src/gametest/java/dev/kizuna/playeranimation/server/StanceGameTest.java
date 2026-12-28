package dev.kizuna.playeranimation.server;

import dev.kizuna.playeranimation.animation.StanceCatalog.StanceClass;
import dev.kizuna.playeranimation.protocol.pb.PlayerAnimationProtocol.StanceChoice;
import dev.kizuna.playeranimation.protocol.pb.PlayerAnimationProtocol.StanceRequest;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/** 玩家摆哪种架势：按手里的东西认类别、按自己的选择挑变体，换了东西当场换。 */
public final class StanceGameTest {
    @GameTest
    public void heldItemDecidesTheClass(GameTestHelper context) {
        with(context, player -> {
            check(context, player, "");
            stand(player, true);
            check(context, player, "unarmed_santi");
            hold(player, Items.IRON_SWORD);
            check(context, player, "sword_level");
            // 认不出类别的按空手。
            hold(player, Items.BREAD);
            check(context, player, "unarmed_santi");
            stand(player, false);
            check(context, player, "");
            hold(player, Items.IRON_SWORD);
            check(context, player, "");
        });
    }

    @GameTest
    public void choicesAreKeptPerClass(GameTestHelper context) {
        with(context, player -> {
            choose(player, "unarmed", "unarmed_crane");
            stand(player, true);
            check(context, player, "unarmed_crane");
            choose(player, "sword", "sword_back");
            check(context, player, "unarmed_crane");
            hold(player, Items.IRON_SWORD);
            check(context, player, "sword_back");
            choose(player, "sword", "sword_high");
            check(context, player, "sword_high");
            hold(player, Items.AIR);
            check(context, player, "unarmed_crane");
        });
    }

    @GameTest
    public void everyVanillaKindHasItsClass(GameTestHelper context) {
        with(context, player -> {
            stand(player, true);
            var expected = java.util.Map.of(Items.IRON_AXE, "heavy_shoulder", Items.MACE, "heavy_shoulder",
                    Items.IRON_SPEAR, "spear_level", Items.TRIDENT, "spear_level", Items.BOW, "bow_low",
                    Items.CROSSBOW, "crossbow_aim", Items.TORCH, "prop_lantern", Items.IRON_HOE, "prop_hoe");
            expected.forEach((item, variant) -> {
                hold(player, item);
                check(context, player, variant);
            });
            // 副手有盾就是盾架，主手拿什么都一样。
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
            hold(player, Items.IRON_SWORD);
            check(context, player, "shield_front");
        });
    }

    @GameTest
    public void onlyHammerLengthWeaponsStandOnTheGround(GameTestHelper context) {
        with(context, player -> {
            choose(player, "heavy", "heavy_planted");
            stand(player, true);
            hold(player, Items.IRON_AXE);
            check(context, player, "heavy_planted");
            // 重锤比拄地那段的锤子长，扛着。
            hold(player, Items.MACE);
            check(context, player, "heavy_shoulder");
        });
    }

    @GameTest
    public void unknownChoicesAreRefused(GameTestHelper context) {
        with(context, player -> {
            refused(context, player, "sword", "unarmed_crane");
            refused(context, player, "sword", "sword_none");
            refused(context, player, "lance", "sword_high");
            // 杂物按手里的东西定，不收选择。
            refused(context, player, "prop", "prop_hoe");
            context.assertTrue(ServerPlayerStances.chosen(player, StanceClass.SWORD).equals("sword_level"),
                    "拒绝以后选择应当没变");
        });
    }

    @GameTest
    public void weaponIdleStaysAwayWhileStanding(GameTestHelper context) {
        with(context, player -> {
            // 金剑在测试资源里算神兵待机的剑。
            hold(player, Items.GOLDEN_SWORD);
            stand(player, true);
            WeaponIdle idle = new WeaponIdle();
            for (int tick = 0; tick < WeaponIdle.STILL_TICKS * 3; tick++) {
                idle.tick(player);
            }
            context.assertTrue(ServerPlayerAnimations.activeAnimations(player).stream()
                    .noneMatch(id -> id.startsWith("weaponidle_")), "摆着架势还耍起了兵器");
        });
    }

    private static void refused(GameTestHelper context, ServerPlayer player, String kind, String variant) {
        try {
            choose(player, kind, variant);
        } catch (IllegalArgumentException expected) {
            return;
        }
        context.fail("应当拒绝 " + kind + " / " + variant);
    }

    private static void check(GameTestHelper context, ServerPlayer player, String expected) {
        String actual = ServerPlayerStances.variant(player);
        context.assertTrue(actual.equals(expected), "应当是「" + expected + "」，实际「" + actual + "」");
    }

    private static void hold(ServerPlayer player, Item item) {
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
        ServerPlayerStances.tick(player.level().getServer());
    }

    private static void stand(ServerPlayer player, boolean standing) {
        ServerPlayerStances.receive(player, StanceRequest.newBuilder().setStanding(standing).build());
    }

    private static void choose(ServerPlayer player, String kind, String variant) {
        ServerPlayerStances.receive(player, StanceRequest.newBuilder().setChoice(
                StanceChoice.newBuilder().setStanceClass(kind).setVariant(variant)).build());
    }

    private static void with(GameTestHelper context, Consumer<ServerPlayer> body) {
        ServerPlayer player = context.makeMockServerPlayerInLevel();
        try {
            player.setGameMode(GameType.SURVIVAL);
            body.accept(player);
        } finally {
            ServerPlayerStances.leave(player);
            context.getLevel().getServer().getPlayerList().remove(player);
        }
        context.succeed();
    }
}
