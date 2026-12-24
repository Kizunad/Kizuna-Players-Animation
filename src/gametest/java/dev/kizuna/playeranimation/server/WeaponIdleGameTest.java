package dev.kizuna.playeranimation.server;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/** 神兵待机：站定 6 秒起播，一动、一出手、一挨打就停。标签由测试资源给：金剑算剑，金斧算刀又算有灵。 */
public final class WeaponIdleGameTest {
    @GameTest
    public void standingStillStartsAClipOfTheWeaponClass(GameTestHelper context) {
        with(context, Items.GOLDEN_SWORD, (player, idle) -> {
            run(idle, player, WeaponIdle.STILL_TICKS - 1);
            context.assertTrue(playing(player).isEmpty(), "还没站满 6 秒就播了 " + playing(player));
            run(idle, player, 1);
            context.assertTrue(playing(player).size() == 1 && playing(player).get(0).startsWith("weaponidle_sword_"),
                    "站满 6 秒实际 " + playing(player));
        });
    }

    @GameTest
    public void untaggedWeaponNeverPlays(GameTestHelper context) {
        with(context, Items.IRON_SWORD, (player, idle) -> {
            run(idle, player, WeaponIdle.STILL_TICKS * 3);
            context.assertTrue(playing(player).isEmpty(), "寻常铁剑不该播 " + playing(player));
        });
    }

    @GameTest
    public void spiritedWeaponAlsoDrawsSpiritClips(GameTestHelper context) {
        with(context, Items.GOLDEN_AXE, (player, idle) -> {
            Set<String> seen = new HashSet<>();
            for (int round = 0; round < 60; round++) {
                run(idle, player, WeaponIdle.STILL_TICKS);
                seen.addAll(playing(player));
                interrupt(player, idle);
            }
            context.assertTrue(seen.stream().anyMatch(clip -> clip.startsWith("weaponidle_spirit_"))
                    && seen.stream().anyMatch(clip -> clip.startsWith("weaponidle_saber_")), "60 轮只见到 " + seen);
        });
    }

    @GameTest
    public void movingStopsTheClip(GameTestHelper context) {
        with(context, Items.GOLDEN_SWORD, (player, idle) -> {
            run(idle, player, WeaponIdle.STILL_TICKS);
            context.assertTrue(playing(player).size() == 1, "前提：待机在播");
            interrupt(player, idle);
            context.assertTrue(playing(player).isEmpty(), "走动以后还在播 " + playing(player));
        });
    }

    @GameTest
    public void swingStopsTheClipAndIsDrawn(GameTestHelper context) {
        with(context, Items.GOLDEN_SWORD, (player, idle) -> {
            run(idle, player, WeaponIdle.STILL_TICKS);
            player.swing(InteractionHand.MAIN_HAND);
            idle.tick(player);
            new VanillaAnimationScheduler().tick(context.getLevel().getServer());
            List<String> actions = ServerPlayerAnimations.activeAnimations(player);
            context.assertTrue(actions.equals(List.of("attack_main")), "出手那一刻实际 " + actions);
            // 出手以后 10 秒内算在打，站定满 6 秒也不播。
            player.swinging = false;
            run(idle, player, WeaponIdle.COMBAT_TICKS - 1);
            context.assertTrue(playing(player).isEmpty(), "刚出过手就耍起来了 " + playing(player));
            run(idle, player, 1);
            context.assertTrue(playing(player).size() == 1, "过了 10 秒应当播");
        });
    }

    @GameTest
    public void hurtStopsTheClip(GameTestHelper context) {
        with(context, Items.GOLDEN_SWORD, (player, idle) -> {
            run(idle, player, WeaponIdle.STILL_TICKS);
            player.hurtTime = 10;
            idle.tick(player);
            context.assertTrue(playing(player).isEmpty(), "挨打以后还在播 " + playing(player));
        });
    }

    @GameTest
    public void otherFullBodyClipKeepsItAway(GameTestHelper context) {
        with(context, Items.GOLDEN_SWORD, (player, idle) -> {
            ServerPlayerAnimations.play(player, "guard_arms");
            run(idle, player, WeaponIdle.STILL_TICKS * 2);
            context.assertTrue(playing(player).isEmpty(), "架着势还耍 " + playing(player));
        });
    }

    private static void with(GameTestHelper context, Item weapon, BiConsumer<ServerPlayer, WeaponIdle> body) {
        // 自己的一份计时器，在一刻之内跑完，不和服务端那份互相数。
        ServerPlayer player = context.makeMockServerPlayerInLevel();
        try {
            player.setGameMode(GameType.SURVIVAL);
            player.setOnGround(true);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(weapon));
            WeaponIdle idle = new WeaponIdle();
            // 第一刻只记位置和兵器。
            idle.tick(player);
            body.accept(player, idle);
        } finally {
            ServerPlayerAnimations.stopAll(player);
            context.getLevel().getServer().getPlayerList().remove(player);
        }
        context.succeed();
    }

    private static void run(WeaponIdle idle, ServerPlayer player, int ticks) {
        for (int tick = 0; tick < ticks; tick++) {
            idle.tick(player);
        }
    }

    private static void interrupt(ServerPlayer player, WeaponIdle idle) {
        player.setPos(player.position().add(0.1, 0, 0));
        idle.tick(player);
    }

    private static List<String> playing(ServerPlayer player) {
        return ServerPlayerAnimations.activeAnimations(player).stream()
                .filter(id -> id.startsWith("weaponidle_")).toList();
    }
}
