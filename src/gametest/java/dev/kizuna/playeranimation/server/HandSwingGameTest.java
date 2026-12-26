package dev.kizuna.playeranimation.server;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

public final class HandSwingGameTest {
    @GameTest
    public void offHandBlockSwingMustSelectOffHandPlacement(GameTestHelper context) throws ReflectiveOperationException {
        // 主手剑不能把副手方块的挥动误判成攻击。
        assertScheduledSwing(context, InteractionHand.OFF_HAND, Items.DIAMOND_SWORD, Items.STONE, "place_block_off");
    }

    @GameTest
    public void mainHandBlockSwingMustSelectMainHandPlacement(GameTestHelper context) throws ReflectiveOperationException {
        // 上次使用过副手物品，不应影响随后主手方块的挥动。
        assertScheduledSwing(context, InteractionHand.MAIN_HAND, Items.STONE, Items.DIAMOND_SWORD, "place_block");
    }

    @GameTest
    public void mainHandAttackMustSelectMainHandAttack(GameTestHelper context) throws ReflectiveOperationException {
        // 副手方块不能改变主手剑的动作分类。
        assertScheduledSwing(context, InteractionHand.MAIN_HAND, Items.DIAMOND_SWORD, Items.STONE, "attack_main");
    }

    @GameTest
    public void offHandAttackMustSelectOffHandAttack(GameTestHelper context) throws ReflectiveOperationException {
        // 主手方块不能改变副手剑的动作分类。
        assertScheduledSwing(context, InteractionHand.OFF_HAND, Items.STONE, Items.DIAMOND_SWORD, "attack_off");
    }

    @GameTest
    public void swingInsideTechniqueClipIsNeverDrawn(GameTestHelper context) throws ReflectiveOperationException {
        // 式的剪辑盖着时命中另调的挥手不登记动画；剪辑先收掉、挥手还没完，也不能补出后半截。
        assertCovered(context, InteractionHand.MAIN_HAND, Items.DIAMOND_SWORD, "wj_chuanwei");
    }

    @GameTest
    public void offHandSwingInsideTechniqueClipIsNeverDrawn(GameTestHelper context)
            throws ReflectiveOperationException {
        // 副手出式挥的是副手，盖住的规则两只手一样。
        assertCovered(context, InteractionHand.OFF_HAND, Items.DIAMOND_SWORD, "wj_chuanwei_off");
    }

    @GameTest
    public void toolSwingInsideTechniqueClipIsNeverDrawn(GameTestHelper context) throws ReflectiveOperationException {
        // 斧按挖掘剪辑挥，走的是独立游标，同样要盖住。
        assertCovered(context, InteractionHand.MAIN_HAND, Items.DIAMOND_AXE, "door_breaker_knock");
    }

    @GameTest
    public void swingOverLowerClipIsStillDrawn(GameTestHelper context) throws ReflectiveOperationException {
        // 优先级更低的剪辑本来就盖不住挥手，普攻照旧播。
        var server = context.getLevel().getServer();
        var player = context.makeMockServerPlayerInLevel();
        try {
            player.setGameMode(GameType.SURVIVAL);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
            ServerPlayerAnimations.play(player, "guard_weapon_lower");
            player.swing(InteractionHand.MAIN_HAND);
            new VanillaAnimationScheduler().tick(server);
            List<String> actions = actions(player);
            context.assertTrue(actions.equals(List.of("guard_weapon_lower", "attack_main")), "实际 " + actions);
        } finally {
            ServerPlayerAnimations.stopAll(player);
            server.getPlayerList().remove(player);
        }
        context.succeed();
    }

    @GameTest
    public void heldUseYieldsToTheItemsOwnLoop(GameTestHelper context) throws ReflectiveOperationException {
        // 按住右键瞄暗器：瞄准是循环段，客户端把它垫在非循环段底下，通用的「使用物品」一登记就整段盖住它。
        var server = context.getLevel().getServer();
        var player = context.makeMockServerPlayerInLevel();
        var scheduler = new VanillaAnimationScheduler();
        try {
            player.setGameMode(GameType.SURVIVAL);
            // 收纳袋和暗器一样没有专属使用姿势，走通用剪辑。
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUNDLE));
            player.startUsingItem(InteractionHand.MAIN_HAND);
            context.assertTrue(player.isUsingItem(), "没有在按住使用");
            scheduler.tick(server);
            context.assertTrue(actions(player).equals(List.of("use_item")), "没有专属剪辑时实际 " + actions(player));
            for (String clip : List.of("sleeve_arrow_aim", "plum_dart_cock")) {
                ServerPlayerAnimations.play(player, clip);
                scheduler.tick(server);
                context.assertTrue(actions(player).equals(List.of(clip)), "瞄着时实际 " + actions(player));
                ServerPlayerAnimations.stop(player, clip);
                scheduler.tick(server);
                context.assertTrue(actions(player).isEmpty(), "换段的空档露出 " + actions(player));
            }
        } finally {
            ServerPlayerAnimations.stopAll(player);
            server.getPlayerList().remove(player);
        }
        context.succeed();
    }

    private static void assertCovered(GameTestHelper context, InteractionHand hand, Item weapon, String clip)
            throws ReflectiveOperationException {
        // 同一个调度器连跑：剪辑在播时挥、剪辑停掉后同一下还没挥完、挥完以后再挥一下。
        var server = context.getLevel().getServer();
        var player = context.makeMockServerPlayerInLevel();
        var scheduler = new VanillaAnimationScheduler();
        try {
            player.setGameMode(GameType.SURVIVAL);
            player.setItemInHand(hand, new ItemStack(weapon));
            ServerPlayerAnimations.play(player, clip);
            player.swing(hand);
            context.assertTrue(player.swinging, "原版挥手本身必须照常发生");
            scheduler.tick(server);
            context.assertTrue(actions(player).equals(List.of(clip)), "盖住时实际 " + actions(player));
            ServerPlayerAnimations.stop(player, clip);
            scheduler.tick(server);
            context.assertTrue(actions(player).isEmpty(), "剪辑收掉后补出 " + actions(player));
            player.swinging = false;
            scheduler.tick(server);
            context.assertTrue(actions(player).isEmpty(), "挥完后补出收势 " + actions(player));
            player.swing(hand);
            scheduler.tick(server);
            context.assertTrue(actions(player).size() == 1, "下一记普攻没有动画 " + actions(player));
        } finally {
            ServerPlayerAnimations.stopAll(player);
            server.getPlayerList().remove(player);
        }
        context.succeed();
    }

    private static List<String> actions(ServerPlayer player) throws ReflectiveOperationException {
        // 登记表就是客户端收到的全部动作；假玩家悬空产生的跳跃不参与比较。
        var field = ServerPlayerAnimations.class.getDeclaredField("STATE");
        field.setAccessible(true /* flag */);
        var state = (AnimationSyncState) field.get(null);
        return state.snapshot(player.getUUID()).stream()
                .map(request -> request.getAnimationId())
                .filter(action -> !action.equals("jump"))
                .toList();
    }

    private static void assertScheduledSwing(GameTestHelper context, InteractionHand hand, Item main, Item off, String expected)
            throws ReflectiveOperationException {
        // 使用真实实体与原版物品使用、挥手入口，断言完整调度入口登记的动作。
        var server = context.getLevel().getServer();
        var player = context.makeMockServerPlayerInLevel();
        try {
            swingWithDifferentUseHand(player, hand, main, off);
            context.assertFalse(player.isUsingItem(), "挥手场景不得仍在持续使用物品");
            context.assertTrue(player.swinging && player.swingingArm == hand, "原版必须使用指定的手挥动");
            context.assertTrue(player.getUsedItemHand() != hand, "物品使用手与挥动手必须不同");

            new VanillaAnimationScheduler().tick(server);
            List<String> actions = actions(player);
            context.assertTrue(actions.equals(List.of(expected)), "预期 " + expected + "，实际 " + actions);
        } finally {
            // 假连接不能留到后续人体同步 tick。
            ServerPlayerAnimations.stopAll(player);
            server.getPlayerList().remove(player);
        }
        context.succeed();
    }

    private static void swingWithDifferentUseHand(ServerPlayer player, InteractionHand hand, Item main, Item off) {
        // 保留另一只手的物品使用标志，再通过原版入口开始挥手。
        player.setGameMode(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(main));
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(off));
        InteractionHand previousUseHand;
        if (hand == InteractionHand.MAIN_HAND) {
            previousUseHand = InteractionHand.OFF_HAND;
        } else {
            previousUseHand = InteractionHand.MAIN_HAND;
        }
        player.startUsingItem(previousUseHand);
        player.releaseUsingItem();
        player.swing(hand);
    }
}
