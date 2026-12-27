package dev.kizuna.playeranimation.server;

import dev.kizuna.playeranimation.protocol.pb.PlayerAnimationProtocol.PlayRequest;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** 长兵器左键：前面空着送到头，有东西就少送，贴身只扎近的；都从正式调度走，看登记出去的剪辑和权重。 */
public final class LongSwingsGameTest {
    private static final Vec3 ORIGIN = new Vec3(3.5, 1, 1.5);
    private static final float TOLERANCE = 0.02f;
    /** 测试标签里拿烈焰棒当棍、旋风棒当长柄斧，攻击范围现配：寻常棍、最长的禅杖、长柄斧。 */
    private static final double STAFF_REACH = 4.26;
    private static final double CROZIER_REACH = 4.83;
    private static final double AXE_REACH = 4.5;
    /** 事件登记了就撤不掉，按人开关，别的用例不受影响。 */
    private static final ConcurrentHashMap<UUID, Float> WEAK = new ConcurrentHashMap<>();

    static {
        LongSwings.EXTENSION.register((player, weapon) -> WEAK.getOrDefault(player.getUUID(), 1f));
    }

    @GameTest
    public void nothingAheadThrustsAllTheWay(GameTestHelper context) throws ReflectiveOperationException {
        assertShare(context, Items.IRON_SPEAR, InteractionHand.MAIN_HAND, player -> { }, "spear_lunge", 1);
    }

    @GameTest
    public void offHandUsesTheOffHandClips(GameTestHelper context) throws ReflectiveOperationException {
        assertShare(context, Items.IRON_SPEAR, InteractionHand.OFF_HAND, player -> { }, "spear_lunge", 1);
    }

    @GameTest
    public void aBodyAtArmsLengthGetsTheNearThrustOnly(GameTestHelper context) throws ReflectiveOperationException {
        // 盔甲架中心在 1.6 格：近身那段的尖端已经到 1.9 格，再送就从背后穿出去了。
        assertShare(context, Items.IRON_SPEAR, InteractionHand.MAIN_HAND, player -> stand(context, 1.6),
                "spear_lunge", 0);
    }

    @GameTest
    public void aBodyHalfwayStopsTheTipInsideIt(GameTestHelper context) throws ReflectiveOperationException {
        assertShare(context, Items.IRON_SPEAR, InteractionHand.MAIN_HAND, player -> stand(context, 3),
                "spear_lunge", LongSwings.Kind.SPEAR.share(3, spearReach()));
    }

    @GameTest
    public void aWallStopsTheTipAtItsFace(GameTestHelper context) throws ReflectiveOperationException {
        // 墙面在身前 2.5 格。
        assertShare(context, Items.IRON_SPEAR, InteractionHand.MAIN_HAND,
                player -> context.setBlock(new BlockPos(3, 2, 4), Blocks.STONE), "spear_lunge",
                LongSwings.Kind.SPEAR.share(2.5, spearReach()));
    }

    @GameTest
    public void aWeakBodyThrustsShorter(GameTestHelper context) throws ReflectiveOperationException {
        assertShare(context, Items.IRON_SPEAR, InteractionHand.MAIN_HAND,
                player -> WEAK.put(player.getUUID(), 0.4f), "spear_lunge", 0.4f);
    }

    @GameTest
    public void staffSweepsAllTheWay(GameTestHelper context) throws ReflectiveOperationException {
        assertShare(context, reaching(Items.BLAZE_ROD, STAFF_REACH), InteractionHand.MAIN_HAND, player -> { },
                "attack_staff", 1);
    }

    @GameTest
    public void longAxeChopsAllTheWay(GameTestHelper context) throws ReflectiveOperationException {
        assertShare(context, reaching(Items.BREEZE_ROD, AXE_REACH), InteractionHand.MAIN_HAND, player -> { },
                "attack_longaxe", 1);
    }

    @GameTest
    public void longAxeStaysShortAtArmsLength(GameTestHelper context) throws ReflectiveOperationException {
        assertShare(context, reaching(Items.BREEZE_ROD, AXE_REACH), InteractionHand.MAIN_HAND,
                player -> stand(context, 1.6), "attack_longaxe", 0);
    }

    @GameTest
    public void aLongerStaffIsHeldBackMore(GameTestHelper context) throws ReflectiveOperationException {
        // 靶子同在 2.4 格：禅杖本来就长，少送一些，尖端才停在同一处。
        float share = LongSwings.Kind.STAFF.share(2.4, CROZIER_REACH);
        context.assertTrue(share > 0 && share < LongSwings.Kind.STAFF.share(2.4, STAFF_REACH), "禅杖没少送：" + share);
        assertShare(context, reaching(Items.BLAZE_ROD, CROZIER_REACH), InteractionHand.MAIN_HAND,
                player -> stand(context, 2.4), "attack_staff", share);
    }

    @GameTest
    public void shortWeaponsKeepTheCommonSwing(GameTestHelper context) throws ReflectiveOperationException {
        var player = player(context, new ItemStack(Items.IRON_SWORD), InteractionHand.MAIN_HAND);
        try {
            player.swing(InteractionHand.MAIN_HAND);
            new VanillaAnimationScheduler().tick(context.getLevel().getServer());
            var clips = requests(player).stream().map(PlayRequest::getAnimationId).toList();
            context.assertTrue(clips.equals(List.of("attack_main")), "剑播了 " + clips);
        } finally {
            remove(player);
        }
        context.succeed();
    }

    private interface Setup {
        void run(ServerPlayer player);
    }

    private static void stand(GameTestHelper context, double distance) {
        var stand = EntityTypes.ARMOR_STAND.create(context.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        Vec3 at = context.absoluteVec(ORIGIN.add(0, 0, distance));
        stand.snapTo(at.x, at.y, at.z);
        stand.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        context.getLevel().addFreshEntity(stand);
    }

    /** 原版铁矛自带的攻击范围；类加载时物品组件还没就绪，用到再取。 */
    private static double spearReach() {
        return new ItemStack(Items.IRON_SPEAR).get(DataComponents.ATTACK_RANGE).maxReach();
    }

    private static ItemStack reaching(Item item, double reach) {
        var stack = new ItemStack(item);
        stack.set(DataComponents.ATTACK_RANGE, new AttackRange(0, (float) reach, 0, (float) reach + 2, 0, 1));
        return stack;
    }

    private static void assertShare(GameTestHelper context, Item weapon, InteractionHand hand, Setup setup, String clip,
                                    float share) throws ReflectiveOperationException {
        assertShare(context, new ItemStack(weapon), hand, setup, clip, share);
    }

    private static void assertShare(GameTestHelper context, ItemStack weapon, InteractionHand hand, Setup setup,
                                    String clip, float share) throws ReflectiveOperationException {
        var player = player(context, weapon, hand);
        var scheduler = new VanillaAnimationScheduler();
        var server = context.getLevel().getServer();
        String suffix = hand == InteractionHand.OFF_HAND ? "_off" : "";
        try {
            setup.run(player);
            player.swing(hand);
            scheduler.tick(server);
            var sent = requests(player);
            var clips = sent.stream().map(PlayRequest::getAnimationId).toList();
            var expected = share == 0 ? List.of(clip + "_near" + suffix)
                    : List.of(clip + "_near" + suffix, clip + suffix);
            context.assertTrue(clips.equals(expected), "预期 " + expected + "，实际 " + clips);
            if (share > 0) {
                float actual = sent.get(1).hasPlaybackStrength() ? sent.get(1).getPlaybackStrength() : 1;
                context.assertTrue(Math.abs(actual - share) < TOLERANCE, "送出去 " + actual + " 成，应为 " + share);
                context.assertTrue(sent.get(0).getNormalizedProgress() == sent.get(1).getNormalizedProgress(),
                        "两段进度不一样");
            }
            player.swinging = false;
            scheduler.tick(server);
            var after = requests(player).stream().map(PlayRequest::getAnimationId).toList();
            if (clip.startsWith("spear_")) {
                context.assertTrue(after.isEmpty(), "刺完没收 " + after);
            } else {
                context.assertTrue(after.equals(expected), "收势尾段预期 " + expected + "，实际 " + after);
            }
        } finally {
            WEAK.remove(player.getUUID());
            remove(player);
        }
        context.succeed();
    }

    private static ServerPlayer player(GameTestHelper context, ItemStack weapon, InteractionHand hand) {
        ServerPlayer player = context.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        Vec3 at = context.absoluteVec(ORIGIN);
        player.snapTo(at.x, at.y, at.z, 0, 0);
        player.setItemInHand(hand, weapon);
        return player;
    }

    private static void remove(ServerPlayer player) {
        ServerPlayerAnimations.stopAll(player);
        player.level().getServer().getPlayerList().remove(player);
    }

    private static List<PlayRequest> requests(ServerPlayer player) throws ReflectiveOperationException {
        // 登记表就是客户端收到的全部动作；假玩家悬空产生的跳跃不参与比较。
        var field = ServerPlayerAnimations.class.getDeclaredField("STATE");
        field.setAccessible(true /* flag */);
        var state = (AnimationSyncState) field.get(null);
        return state.snapshot(player.getUUID()).stream()
                .filter(request -> !request.getAnimationId().equals("jump")).toList();
    }
}
