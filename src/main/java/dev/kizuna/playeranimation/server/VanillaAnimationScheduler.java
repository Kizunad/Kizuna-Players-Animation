package dev.kizuna.playeranimation.server;

import dev.kizuna.playeranimation.animation.AnimationPlayer;
import dev.kizuna.playeranimation.animation.PlayerAnimationAction;

import dev.kizuna.playeranimation.mixin.LivingEntityAccessor;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.SwingAnimationType;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 把原版实体状态转换成动作 ID 和归一化 scrub 进度。进度每 tick 从实体真实字段计算，
 * 客户端只采样该位置；未接入自定义资源的状态继续使用原版姿态和渲染。
 */
final class VanillaAnimationScheduler {
    enum Transition { NONE, START, STOP }
    private final Map<UUID, JumpState> jumps = new HashMap<>();
    private final Map<UUID, ArmorSnapshot> armor = new HashMap<>();
    private final Map<UUID, Set<String>> scrubbed = new HashMap<>();
    private final Map<UUID, AttackState> attacks = new HashMap<>();
    private final Map<UUID, HoldState> crossbowHolds = new HashMap<>();
    private final Map<UUID, Vec3> previousPositions = new HashMap<>();
    private final Map<UUID, ReleaseTail> releases = new HashMap<>();
    /** 通用使用剪辑上一次被物品自己的剪辑盖着是哪一刻。 */
    private final Map<UUID, Long> genericUseCovered = new HashMap<>();
    private final Map<UUID, ClimbState> climbs = new HashMap<>();
    private final Map<UUID, SwimState> swims = new HashMap<>();

    private static final int LANDING_BUFFER_TICKS = 6;
    private static final float TOOL_PLAYBACK_SPEED = 0.8f;
    private static final double MINING_LOOP_PROGRESS = 0.40;
    // 进食剪辑 0.80 秒，0.40–0.80 秒的两次咬下对应已使用 8、12 tick 的原版进食音效并循环。
    private static final float EAT_CLIP_SECONDS = 0.80f;
    private static final float EAT_LOOP_START_SECONDS = 0.40f;
    // 饮用剪辑 1.60 秒对应 32 tick 药水；更长的蜂蜜瓶停在仰头末姿。
    private static final float DRINK_CLIP_SECONDS = 1.60f;
    // 持盾剪辑 1.95 秒，0.35 秒稳住后在 [0.35, 1.95] 呼吸回绕。
    private static final float SHIELD_CLIP_SECONDS = 1.95f;
    private static final float SHIELD_LOOP_START_SECONDS = 0.35f;
    // 拉弓剪辑：0–1.0 秒按原版拉弓进度（20 tick 满弓），满弓后 1.0–1.6 秒回绕，1.6–1.9 秒撒放尾段。
    private static final float BOW_CLIP_SECONDS = 1.9f;
    private static final float BOW_FULL_SECONDS = 1.0f;
    private static final float BOW_HOLD_END_SECONDS = 1.6f;
    // 原版拉弓进度低于 0.1 松手不发射，此时不播撒放尾段。
    private static final float BOW_MIN_RELEASE_PULL = 0.1f;
    private static final float TAIL_END_EPSILON_SECONDS = 0.001f;
    // 三叉戟剪辑：原版已使用 10 tick 才能投掷，0.50 秒后引到位并在 [0.50, 1.70] 回绕；1.70–2.15 秒投掷跟随。
    private static final float TRIDENT_CLIP_SECONDS = 2.15f;
    private static final float TRIDENT_READY_SECONDS = 0.50f;
    private static final float TRIDENT_HOLD_END_SECONDS = 1.70f;
    private static final int TRIDENT_MIN_THROW_TICKS = 10;
    // 原版 HumanoidModel 在滑翔超过 4 tick 后切换滑翔头部姿态，鞘翅动作使用同一阈值。
    private static final int ELYTRA_POSE_TICKS = 4;
    // 原版 LivingEntity.calculateEntityAnimation：肢体速度 = min(位移 × 4, 1)；泳姿划臂周期 limbAngle % 26。
    static final double SWIM_LIMB_SCALE = 4.0;
    static final double SWIM_STROKE_LIMB_UNITS = 26.0;
    // 每 tick 位移不超过 0.02 方块视作静止；比较水平位移平方（方块²/tick²）。
    private static final double STATIONARY_SPEED_SQUARED = 0.0004;

    static final class JumpState {
        private boolean airborne;
        private double vy0 = 0.42;
        private long landingStart = -1;

        Float progress(boolean allowed, boolean grounded, double velocity, long tick) {
            // 非陆地运动必须清掉整个周期，不能把骑乘/飞行的结束误当成落地。
            if (!allowed) {
                airborne = false;
                landingStart = -1;
                return null;
            }
            if (!grounded) {
                if (!airborne) {
                    vy0 = initialJumpVelocity(velocity);
                }
                airborne = true;
                landingStart = -1;
                return jumpVelocityProgress(velocity, vy0);
            }
            if (airborne) {
                airborne = false;
                landingStart = tick;
            }
            if (landingStart < 0) {
                return null;
            }
            long elapsed = tick - landingStart;
            if (elapsed >= LANDING_BUFFER_TICKS) {
                landingStart = -1;
                return null;
            }
            return jumpLandingProgress(elapsed);
        }
    }

    /** 物品自己的剪辑一段接一段时，中间空这么多刻以内仍算盖着。 */
    private static final int COVER_GAP_TICKS = 3;

    private static final class AttackState {
        String action;
        boolean swinging;
        long tailStart;
        int durationTicks = 6;
        ToolSwingState tool;
        /** 这一下挥手起手时已被式的剪辑盖住：整下不画，剪辑收掉以后也不补尾巴。 */
        boolean covered;
        float previousSwing;
        /** 长兵器：这一下算哪一类、送远的那段占几成，起手时定；不是长兵器时 kind 为 null。 */
        LongSwings.Kind kind;
        boolean offHand;
        float share;

        boolean begins(String next, float swing) {
            // 没在挥、换了动作，或原版进度回退（挥到一半重挥）都算新的一下。
            return !swinging || !next.equals(action) || swing < previousSwing;
        }
    }

    static final class ToolSwingState {
        private long previousTick = -1;
        private double progress;
        private float previousSwing;
        private boolean repeatRequested;

        float progress(boolean swinging, float swingProgress, long tick, int durationTicks) {
            // 工具使用独立视觉游标；原版重挥不能截断 0.20 秒的完整砸击循环。
            if (swinging && swingProgress < previousSwing) {
                repeatRequested = true;
            }
            previousSwing = swingProgress;
            if (previousTick >= 0) {
                progress += Math.max(0, tick - previousTick) * 0.60 * TOOL_PLAYBACK_SPEED
                        / Math.max(1, durationTicks);
            }
            previousTick = tick;
            // 只有原版确实重挥才续播一轮；单次点击超过循环长度时直接进入收势。
            if (swinging && repeatRequested && progress >= MINING_LOOP_PROGRESS) {
                progress %= MINING_LOOP_PROGRESS;
                repeatRequested = false;
            } else if (!swinging) {
                repeatRequested = false;
            }
            // 松手后继续向剪辑末端前进，不跳到固定的收势起点。
            return clampProgress((float) progress);
        }
    }

    /** 拉弓/投掷松手后的尾段：停止使用且原版确实发射时，按真实时间从起点推进到终点后结束。 */
    static final class ReleaseTail {
        private String action;
        private boolean armed;
        private long startTick = -1;
        private float fromSeconds;
        private float endSeconds;
        private float clipSeconds;

        void using(String action, boolean qualifies, float fromSeconds, float endSeconds, float clipSeconds) {
            // 每个使用 tick 刷新，松手那一刻的条件决定是否播放尾段。
            this.action = action;
            this.armed = qualifies;
            this.startTick = -1;
            this.fromSeconds = fromSeconds;
            this.endSeconds = endSeconds;
            this.clipSeconds = clipSeconds;
        }

        String action() {
            return action;
        }

        Float released(long tick) {
            if (!armed) {
                return null;
            }
            if (startTick < 0) {
                startTick = tick;
            }
            float seconds = fromSeconds + Math.max(0, tick - startTick) / 20f;
            // 尾段播完即解除，下一 tick 由统一停止逻辑淡出；容差吸收 tick 换算的浮点误差。
            if (seconds > endSeconds + TAIL_END_EPSILON_SECONDS) {
                armed = false;
                return null;
            }
            return clampProgress(seconds / clipSeconds);
        }
    }

    /** 攀爬相位：累计竖直位移（格），一个循环对应爬升 1 格，下滑时反向，挂住不动时相位不变。 */
    static final class ClimbState {
        private double previousY = Double.NaN;
        private double blocks;

        float progress(double y) {
            // 非有限坐标那一 tick 不前进也不记作上一次位置，免得累计值被 NaN 永久污染。
            if (Double.isFinite(y)) {
                if (!Double.isNaN(previousY)) {
                    blocks += y - previousY;
                }
                previousY = y;
            }
            // 坐标非有限时 x − floor(x) 是 NaN；双精度取小数再转单精度也可能舍入到 1。和别的进度一样过 clampProgress。
            return clampProgress((float) (blocks - Math.floor(blocks)));
        }
    }

    /**
     * 游泳相位：与原版 WalkAnimationState 同一公式，每 tick 前进 min(位移 × 4, 1) 个肢体单位，
     * 原版划臂一周期 26 单位，因此划臂节奏随实际速度变化，停下时停在当前姿态。
     */
    static final class SwimState {
        private Vec3 previous;
        private double phase;

        float progress(Vec3 position) {
            // 同攀爬：非有限坐标那一 tick 不前进、不记位置。
            if (Double.isFinite(position.x) && Double.isFinite(position.y) && Double.isFinite(position.z)) {
                if (previous != null) {
                    double limbSpeed = Math.min(position.distanceTo(previous) * SWIM_LIMB_SCALE, 1.0);
                    phase += limbSpeed / SWIM_STROKE_LIMB_UNITS;
                }
                previous = position;
            }
            // 同攀爬：非有限坐标会把相位变成 NaN，过 clampProgress 当作起点。
            return clampProgress((float) (phase - Math.floor(phase)));
        }
    }

    private static final class HoldState {
        String action;
        long startTick;
    }

    void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            UUID id = player.getUUID();
            ArmorSnapshot previousArmor = armor.put(id, ArmorSnapshot.capture(player));
            playArmorEquip(player, previousArmor);
            Set<String> desired = new HashSet<>();
            boolean stationary = updateStationary(player);
            scheduleJump(player, desired);
            scheduleOriginalProgress(player, desired);
            scheduleCrouchWork(player, desired, stationary);
            scheduleSneak(player, desired, stationary);
            scheduleSpecialPose(player, desired);
            scheduleClimb(player, desired);
            scheduleSwim(player, desired);
            Set<String> previous = scrubbed.put(id, desired);
            if (previous != null) {
                for (String action : previous) {
                    if (!desired.contains(action)) {
                        ServerPlayerAnimations.stop(player, action);
                    }
                }
            }
        }
        jumps.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        attacks.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        crossbowHolds.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        armor.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        scrubbed.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        previousPositions.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        releases.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        climbs.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        swims.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        genericUseCovered.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
    }

    void clear(UUID player) {
        jumps.remove(player);
        attacks.remove(player);
        crossbowHolds.remove(player);
        armor.remove(player);
        scrubbed.remove(player);
        previousPositions.remove(player);
        releases.remove(player);
        climbs.remove(player);
        swims.remove(player);
        genericUseCovered.remove(player);
    }

    void clear() {
        jumps.clear();
        attacks.clear();
        crossbowHolds.clear();
        armor.clear();
        scrubbed.clear();
        previousPositions.clear();
        releases.clear();
        climbs.clear();
        swims.clear();
        genericUseCovered.clear();
    }

    static float clampProgress(float value) {
        if (!Float.isFinite(value)) {
            return 0;
        }
        return Math.max(0, Math.min(1, value));
    }

    static float useProgress(int useTimeLeft, int maxUseTime) {
        if (maxUseTime <= 0) {
            return 0;
        }
        return clampProgress(1f - useTimeLeft / (float) maxUseTime);
    }

    static float phase(long tick, int periodTicks) {
        if (periodTicks <= 0) {
            throw new IllegalArgumentException("动作循环周期必须为正数");
        }
        return ((tick % periodTicks + periodTicks) % periodTicks) / (float) periodTicks;
    }

    static String handAction(String main, String off, InteractionHand hand) {
        return hand == InteractionHand.OFF_HAND ? off : main;
    }

    static Transition armorTransition(boolean previousEquipped, boolean equipped) {
        return !previousEquipped && equipped ? Transition.START : Transition.NONE;
    }

    static float jumpAirProgress(double verticalVelocity) {
        // 速度从上升到下降映射到 [0,1]，不把实体位移交给动画 root。
        return clampProgress((float) (0.5 - verticalVelocity));
    }

    static float jumpVelocityProgress(double verticalVelocity, double initialVelocity) {
        double vy0 = initialVelocity > 0.2 ? initialVelocity : 0.42;
        double t = Math.max(0, Math.min(0.60, 0.30 * (1.0 - verticalVelocity / vy0)));
        // 速度是 NaN 时 min/max 都传 NaN，服务端 scrub 会抛；夹成起点。
        return clampProgress((float) (t / 0.90));
    }

    static float jumpLandingProgress(long elapsedTicks) {
        return clampProgress((float) ((0.60 + Math.min(0.30, Math.max(0, elapsedTicks) / 20d)) / 0.90));
    }

    static float attackTailProgress(long elapsedTicks, int swingDurationTicks) {
        int duration = Math.max(1, swingDurationTicks);
        return clampProgress(0.60f + Math.max(0, elapsedTicks) * 0.60f / duration);
    }

    private void scheduleJump(ServerPlayer player, Set<String> desired) {
        // 着地仅表示碰撞结果；骑乘、飞行、流体和攀爬有各自的姿态与支撑来源。
        boolean allowed = player.isAlive() && !player.isSpectator() && !player.isPassenger()
                && !player.isFallFlying() && !player.getAbilities().flying && !player.isSleeping()
                && !player.isSwimming() && !player.isInWater() && !player.isInLava() && !player.onClimbable();
        JumpState state = jumps.computeIfAbsent(player.getUUID(), ignored -> new JumpState());
        Float progress = state.progress(allowed, player.onGround(), player.getDeltaMovement().y,
                player.level().getGameTime());
        if (progress != null) {
            syncScrub(player, "jump", progress, desired);
        }
    }

    private boolean updateStationary(ServerPlayer player) {
        // 静止判断取服务端相邻 tick 的实际水平位置差；首个 tick 没有上一位置，按移动处理。
        Vec3 position = player.position();
        Vec3 previousPosition = previousPositions.put(player.getUUID(), position);
        return previousPosition != null
                && position.subtract(previousPosition).horizontalDistanceSqr() <= STATIONARY_SPEED_SQUARED;
    }

    private static boolean groundedSneak(ServerPlayer player) {
        // 潜行底层只在着地的普通潜行中使用；骑乘、入水和攀爬有各自的姿态来源。
        return player.isCrouching() && player.onGround() && !player.isPassenger()
                && !player.isInWater() && !player.onClimbable();
    }

    private void scheduleCrouchWork(ServerPlayer player, Set<String> desired, boolean stationary) {
        // 只在已制作的工具动作下提供静止支撑；移动时交回潜行步态，避免锁脚滑行。
        boolean working = desired.stream().anyMatch(action -> action.startsWith("attack_")
                || action.startsWith("mine_") || action.startsWith("place_block")
                || action.startsWith("use_item") || action.startsWith("spyglass")
                || action.startsWith("toot_horn") || action.startsWith("crossbow_") || action.startsWith("brush")
                || action.startsWith("eat") || action.startsWith("drink") || action.startsWith("block_shield")
                || action.startsWith("bow_draw") || action.startsWith("trident_charge"));
        if (!working || !groundedSneak(player) || !stationary) {
            return;
        }
        playLoop(player, "crouch_work", desired);
    }

    private void scheduleSneak(ServerPlayer player, Set<String> desired, boolean stationary) {
        // sneak、sneak_walk、crouch_work 三选一：操作支撑已接管时不再叠加通用潜行。
        if (desired.contains("crouch_work") || !groundedSneak(player)) {
            return;
        }
        String action = stationary ? "sneak" : "sneak_walk";
        playLoop(player, action, desired);
    }

    private void scheduleSpecialPose(ServerPlayer player, Set<String> desired) {
        // 原版特殊姿态各自独占全身：睡眠、鞘翅滑翔（与原版头部切换同为滑翔超过 4 tick）、骑乘。
        // 26.2 原版类人渲染按 isPassenger 坐下，服务端采用同一条件。
        if (!player.isAlive() || player.isSpectator()) {
            return;
        }
        if (player.isSleeping()) {
            playLoop(player, "sleep", desired);
        } else if (player.isFallFlying() && player.getFallFlyingTicks() > ELYTRA_POSE_TICKS) {
            playLoop(player, "elytra", desired);
        } else if (player.isPassenger()) {
            playLoop(player, "ride", desired);
        }
    }

    private void scheduleClimb(ServerPlayer player, Set<String> desired) {
        // 只在攀爬且未站在地面时接管；着地站在梯子底部交回站立/步态，并重置相位起点。
        if (!player.isAlive() || player.isSpectator() || !player.onClimbable() || player.onGround()
                || player.isPassenger()) {
            climbs.remove(player.getUUID());
            return;
        }
        ClimbState state = climbs.computeIfAbsent(player.getUUID(), ignored -> new ClimbState());
        // 别的附属（轻功）可以换成自己的攀爬剪辑；相位仍按攀爬高度推进。
        syncScrub(player, ClimbAnimationOverrides.clip(player), state.progress(player.getY()), desired);
    }

    private void scheduleSwim(ServerPlayer player, Set<String> desired) {
        // 只在水中泳姿使用；陆地爬行同为 SWIMMING 姿态但不在水中，保持原版。
        if (!player.isAlive() || player.isSpectator() || !player.isVisuallySwimming() || !player.isInWater()) {
            swims.remove(player.getUUID());
            return;
        }
        SwimState state = swims.computeIfAbsent(player.getUUID(), ignored -> new SwimState());
        syncScrub(player, "swim", state.progress(player.position()), desired);
    }

    private void playLoop(ServerPlayer player, String action, Set<String> desired) {
        // 循环动作按自由时钟播放，只在本 tick 新进入时发送一次；离开状态由 tick 末尾统一停止。
        desired.add(action);
        Set<String> previous = scrubbed.get(player.getUUID());
        if (previous == null || !previous.contains(action)) {
            ServerPlayerAnimations.play(player, action);
        }
    }

    private static double initialJumpVelocity(double velocity) {
        return velocity > 0.2 ? velocity : 0.42;
    }

    private void scheduleOriginalProgress(ServerPlayer player, Set<String> desired) {
        UUID id = player.getUUID();
        if (player.isUsingItem()) {
            crossbowHolds.remove(id);
            attacks.remove(id);
            ItemStack stack = player.getUseItem();
            InteractionHand hand = player.getUsedItemHand();
            String action = armPoseAction(stack.getUseAnimation(), hand);
            if (action != null && !coversGenericUse(player, action)) {
                float progress = armPoseProgress(player, stack, action);
                syncScrub(player, action, progress, desired);
            }
            armReleaseTail(player, stack, action);
        } else if (player.swinging) {
            crossbowHolds.remove(id);
            scheduleReleaseTail(player, desired);
            scheduleHandSwing(player, desired);
        } else {
            scheduleReleaseTail(player, desired);
            AttackState state = attacks.get(id);
            if (state != null) {
                state.swinging = false;
            }
            scheduleHandSwingTail(player, desired);
            scheduleCrossbowHold(player, desired);
        }
    }

    /**
     * 物品没有专属使用姿势时才用的通用剪辑，让位给物品自己那段。客户端把循环段一律垫在非循环段底下，
     * 不让位的话，按住右键瞄准的循环会整段被「使用物品」盖住。
     */
    private boolean coversGenericUse(ServerPlayer player, String action) {
        if (!action.startsWith("use_item")) {
            return false;
        }
        UUID id = player.getUUID();
        long now = player.level().getGameTime();
        if (ServerPlayerAnimations.coversSwing(player, action)) {
            genericUseCovered.put(id, now);
            return true;
        }
        // 出手段到期、瞄准循环再接上，中间会空一两刻，这时露出通用剪辑手臂会抽一下。
        Long covered = genericUseCovered.get(id);
        return covered != null && now - covered <= COVER_GAP_TICKS;
    }

    private void armReleaseTail(ServerPlayer player, ItemStack stack, String action) {
        // 只有拉弓与投掷有松手尾段；其他使用动作清掉旧状态，避免换物品后误播。
        String base = action == null ? "" : action.replace("_off", "");
        int used = usedTicks(player, stack);
        if (base.equals("bow_draw")) {
            boolean fires = BowItem.getPowerForTime(used) >= BOW_MIN_RELEASE_PULL;
            releases.computeIfAbsent(player.getUUID(), ignored -> new ReleaseTail())
                    .using(action, fires, BOW_HOLD_END_SECONDS, BOW_CLIP_SECONDS, BOW_CLIP_SECONDS);
            return;
        }
        if (base.equals("trident_charge")) {
            // 激流在水中或雨中发动时原版旋转整身，不播投掷跟随；不足 10 tick 原版不投掷。
            boolean riptide = EnchantmentHelper.getTridentSpinAttackStrength(stack, player) > 0
                    && player.isInWaterOrRain();
            boolean throwsTrident = used >= TRIDENT_MIN_THROW_TICKS && !riptide;
            releases.computeIfAbsent(player.getUUID(), ignored -> new ReleaseTail())
                    .using(action, throwsTrident, TRIDENT_HOLD_END_SECONDS, TRIDENT_CLIP_SECONDS, TRIDENT_CLIP_SECONDS);
            return;
        }
        releases.remove(player.getUUID());
    }

    private void scheduleReleaseTail(ServerPlayer player, Set<String> desired) {
        ReleaseTail tail = releases.get(player.getUUID());
        if (tail == null) {
            return;
        }
        Float progress = tail.released(player.level().getGameTime());
        if (progress == null) {
            releases.remove(player.getUUID());
            return;
        }
        syncScrub(player, tail.action(), progress, desired);
    }

    static float bowProgress(float pull, int usedTicks) {
        // 拉弦段直接用原版拉弓进度作剪辑秒数；满弓（20 tick）后已使用秒数恰好从 1.0 起，在保持段回绕。
        if (pull < 1) {
            return clipSecondsProgress(BOW_FULL_SECONDS * pull, BOW_CLIP_SECONDS);
        }
        return loopedSecondsProgress(usedTicks, BOW_CLIP_SECONDS, BOW_FULL_SECONDS, BOW_HOLD_END_SECONDS);
    }

    private void scheduleHandSwing(ServerPlayer player, Set<String> desired) {
        UUID id = player.getUUID();
        // 挥动手独立于持续使用物品的手，由原版 swing 更新。
        InteractionHand hand = player.swingingArm;
        ItemStack swung = player.getItemInHand(hand);
        boolean mining = isDigger(swung);
        boolean placing = swung.getItem() instanceof BlockItem;
        LongSwings.Kind kind = LongSwings.of(swung);
        boolean offHand = hand == InteractionHand.OFF_HAND;
        String action = kind != null ? kind.near(offHand)
                : swingAction(swung.getSwingAnimation().type(), placing, mining, hand);
        if (action == null) {
            // 交还原版挥臂时丢掉上一次挥手的状态，刺完或换到矛后不再补播旧剪辑的收势。
            attacks.remove(id);
            return;
        }
        AttackState state = attacks.computeIfAbsent(id, ignored -> new AttackState());
        state.durationTicks = Math.max(1, ((LivingEntityAccessor) (Object) player).kpa$getHandSwingDuration());
        float swing = player.getAttackAnim(1f);
        if (state.begins(action, swing)) {
            // 只在起手时定一次：普攻挥到一半才起式，照旧由式的剪辑在上层盖住，不从中间掐断。
            state.covered = ServerPlayerAnimations.coversSwing(player, action);
            state.kind = kind;
            state.offHand = offHand;
            state.share = kind == null || state.covered ? 0 : LongSwings.share(player, swung, kind);
        }
        state.previousSwing = swing;
        if (state.covered) {
            // 原版挥手本身照常（攻击冷却、别人看见出手都靠它），只是不登记动画；旧的挥砍由 tick 末尾统一停掉。
            state.action = action;
            state.tool = null;
            state.tailStart = -1;
            state.swinging = true;
            return;
        }
        boolean digging = mining && kind == null;
        if (!action.equals(state.action) || digging && state.tool == null) {
            state.tool = digging ? new ToolSwingState() : null;
        }
        if (!state.swinging || !action.equals(state.action)) {
            state.action = action;
            state.tailStart = -1;
        }
        state.swinging = true;
        if (kind != null) {
            drawLong(player, state, kind.whole ? clampProgress(swing) : 0.60f * clampProgress(swing), desired);
            return;
        }
        desired.add(action);
        float progress = state.tool == null ? 0.60f * clampProgress(swing)
                : state.tool.progress(true, swing,
                        player.level().getGameTime(), state.durationTicks);
        syncScrub(player, action, progress, desired);
    }

    /** 近身的一段打底，送远的一段按比例叠在上面；两段走同一个进度。先发打底的，客户端按先后叠层。 */
    private static void drawLong(ServerPlayer player, AttackState state, float progress, Set<String> desired) {
        syncScrub(player, state.kind.near(state.offHand), progress, desired);
        String far = state.kind.far(state.offHand);
        if (state.share > 0 && playable(far)) {
            desired.add(far);
            ServerPlayerAnimations.scrub(player, far, progress, state.share);
        }
    }

    private void scheduleHandSwingTail(ServerPlayer player, Set<String> desired) {
        AttackState state = attacks.get(player.getUUID());
        if (state == null || state.swinging || state.action == null) {
            return;
        }
        if (state.covered || state.kind != null && state.kind.whole) {
            // 刺完就收，没有尾段；被盖住的那一下没有画过，也就没有收势可播。
            attacks.remove(player.getUUID());
            return;
        }
        if (state.tailStart < 0) {
            state.tailStart = player.level().getGameTime();
        }
        long elapsed = Math.max(0, player.level().getGameTime() - state.tailStart);
        float progress = state.tool == null ? attackTailProgress(elapsed, state.durationTicks)
                : state.tool.progress(false, player.getAttackAnim(1f),
                        player.level().getGameTime(), state.durationTicks);
        if (progress >= 1) {
            ServerPlayerAnimations.stop(player, state.action);
            if (state.kind != null) {
                ServerPlayerAnimations.stop(player, state.kind.far(state.offHand));
            }
            attacks.remove(player.getUUID());
            return;
        }
        if (state.kind != null) {
            drawLong(player, state, progress, desired);
            return;
        }
        desired.add(state.action);
        ServerPlayerAnimations.scrub(player, state.action, progress);
    }

    private void scheduleCrossbowHold(ServerPlayer player, Set<String> desired) {
        ItemStack stack;
        InteractionHand hand;
        if (player.getMainHandItem().getItem() instanceof CrossbowItem
                && CrossbowItem.isCharged(player.getMainHandItem())) {
            stack = player.getMainHandItem();
            hand = InteractionHand.MAIN_HAND;
        } else if (player.getOffhandItem().getItem() instanceof CrossbowItem
                && CrossbowItem.isCharged(player.getOffhandItem())) {
            stack = player.getOffhandItem();
            hand = InteractionHand.OFF_HAND;
        } else {
            crossbowHolds.remove(player.getUUID());
            return;
        }
        String action = handAction("crossbow_hold", "crossbow_hold_off", hand);
        HoldState state = crossbowHolds.computeIfAbsent(player.getUUID(), ignored -> new HoldState());
        if (!action.equals(state.action)) {
            state.action = action;
            state.startTick = player.level().getGameTime();
        }
        long elapsed = Math.max(0, player.level().getGameTime() - state.startTick);
        syncScrub(player, action, clampProgress(elapsed / (20f * 0.40f)), desired);
    }

    private static int usedTicks(ServerPlayer player, ItemStack stack) {
        return Math.max(0, stack.getUseDuration(player) - player.getUseItemRemainingTicks());
    }

    static float clipSecondsProgress(float seconds, float duration) {
        return clampProgress(seconds / duration);
    }

    static float loopedSecondsProgress(float usedTicks, float duration, float loopStart, float loopEnd) {
        float seconds = usedTicks / 20f;
        if (seconds >= loopStart) {
            float length = loopEnd - loopStart;
            seconds = loopStart + ((seconds - loopStart) % length + length) % length;
        }
        return clipSecondsProgress(seconds, duration);
    }

    private static float armPoseProgress(ServerPlayer player, ItemStack stack, String action) {
        int used = usedTicks(player, stack);
        String base = action.endsWith("_off") ? action.substring(0, action.length() - 4) : action;
        return switch (base) {
            case "spyglass" -> loopedSecondsProgress(used, 2.35f, 0.35f, 2.35f);
            case "toot_horn" -> clipSecondsProgress(Math.min(used / 20f, 2.60f), 2.60f);
            case "crossbow_charge" -> {
                int pullTime = Math.max(1, CrossbowItem.getChargeDuration(stack, player));
                yield clipSecondsProgress(1.25f * clampProgress(used / (float) pullTime), 1.25f);
            }
            case "brush" -> loopedSecondsProgress(used * TOOL_PLAYBACK_SPEED, 0.925f, 0.30f, 0.80f);
            case "use_item" -> clipSecondsProgress(used / 20f * TOOL_PLAYBACK_SPEED, 0.40f);
            case "eat" -> loopedSecondsProgress(used, EAT_CLIP_SECONDS, EAT_LOOP_START_SECONDS, EAT_CLIP_SECONDS);
            case "bow_draw" -> bowProgress(BowItem.getPowerForTime(used), used);
            case "trident_charge" -> loopedSecondsProgress(used, TRIDENT_CLIP_SECONDS, TRIDENT_READY_SECONDS,
                    TRIDENT_HOLD_END_SECONDS);
            case "block_shield" -> loopedSecondsProgress(used, SHIELD_CLIP_SECONDS, SHIELD_LOOP_START_SECONDS,
                    SHIELD_CLIP_SECONDS);
            case "drink" -> clipSecondsProgress(Math.min(used / 20f, DRINK_CLIP_SECONDS), DRINK_CLIP_SECONDS);
            default -> useProgress(player.getUseItemRemainingTicks(), stack.getUseDuration(player));
        };
    }

    static String armPoseAction(ItemUseAnimation useAction, InteractionHand hand) {
        // 每个原版使用动画都显式决定、不设 default：升级 Minecraft 新增的值在编译期暴露，不再静默落到通用剪辑。
        // 返回 null 表示不请求自定义动作，保留原版姿态。
        return switch (useAction) {
            case SPYGLASS -> handAction("spyglass", "spyglass_off", hand);
            case TOOT_HORN -> handAction("toot_horn", "toot_horn_off", hand);
            case BRUSH -> handAction("brush", "brush_off", hand);
            case EAT -> handAction("eat", "eat_off", hand);
            case DRINK -> handAction("drink", "drink_off", hand);
            case BLOCK -> handAction("block_shield", "block_shield_off", hand);
            case BOW -> handAction("bow_draw", "bow_draw_off", hand);
            case TRIDENT -> handAction("trident_charge", "trident_charge_off", hand);
            // 原版按使用动画给弩装填姿态，弩物品恒为 CROSSBOW。
            case CROSSBOW -> handAction("crossbow_charge", "crossbow_charge_off", hand);
            // NONE 与 26.2 新增的 BUNDLE（收纳袋按住倒出物品）在原版第三人称都没有专属 ArmPose，用通用剪辑。
            case NONE, BUNDLE -> handAction("use_item", "use_item_off", hand);
            // 矛由客户端按本帧原版使用状态采样专属剪辑，服务端不再发送相同进度。
            case SPEAR -> null;
        };
    }

    static String swingAction(SwingAnimationType swing, boolean placing, boolean mining, InteractionHand hand) {
        // 按物品的挥手类型显式决定；返回 null 表示保留原版挥臂。
        return switch (swing) {
            case WHACK -> handAction(placing ? "place_block" : mining ? "mine_main" : "attack_main",
                    placing ? "place_block_off" : mining ? "mine_off" : "attack_off", hand);
            // 数据组件声明不摆臂时原版只扭身体，PA 不叠挥臂剪辑。
            case NONE -> null;
            // 戳刺由客户端按本帧挥手进度取样，不套普通挥砍的收势尾段。
            case STAB -> null;
        };
    }

    private static void syncScrub(ServerPlayer player, String action, float progress, Set<String> desired) {
        if (!playable(action)) {
            return;
        }
        desired.add(action);
        ServerPlayerAnimations.scrub(player, action, progress);
    }

    private static final Logger LOG = LoggerFactory.getLogger("kizuna_players_animation");
    private static final Set<String> WARNED_UNKNOWN = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /**
     * 调度要请求的动作能不能发：尚未交付资源的不发（避免接收端逐 tick 报 ANIMATION_NOT_FOUND，该状态保留原版姿态）；
     * 动作目录里查不到的 ID（例如别的附属经覆盖口给了一个没登记的剪辑）开发和测试里照抛，正式包（专用服务器同样）
     * 不播、每个 ID 只带栈警告一次，不让一段动画弄崩服务器。
     */
    static boolean playable(String action) {
        PlayerAnimationAction known = PlayerAnimationAction.find(action);
        if (known == null) {
            IllegalStateException failure = new IllegalStateException("动作目录 PlayerAnimationAction 里没有 " + action);
            if (AnimationPlayer.strict()) {
                throw failure;
            }
            if (WARNED_UNKNOWN.add(action)) {
                LOG.warn("调度请求的动作 {} 不在动作目录里，已跳过、保留原版姿态；同一个动作只提示这一次", action, failure);
            }
            return false;
        }
        return known.delivered();
    }

    private static void playArmorEquip(ServerPlayer player, ArmorSnapshot previous) {
        if (previous == null) {
            return;
        }
        for (int slot = 0; slot < 4; slot++) {
            if (armorTransition(previous.equipped(slot), !armor(player, slot).isEmpty()) != Transition.START) {
                continue;
            }
            String part = switch (slot) {
                case 0 -> "boots";
                case 1 -> "leggings";
                case 2 -> "chestplate";
                case 3 -> "helmet";
                default -> throw new IllegalStateException("未知盔甲槽: " + slot);
            };
            // 记录上一 tick 手持的盔甲，右键从副手装备时选择对应左臂模板。
            String suffix = previous.offHandArmor() && !previous.mainHandArmor() ? "_off" : "";
            ServerPlayerAnimations.play(player, "equip_" + part + suffix);
        }
    }

    private static ItemStack armor(ServerPlayer player, int slot) {
        // 槽序沿用旧背包盔甲数组：0 靴、1 护腿、2 胸甲、3 头盔（26.2 去掉了按类型与序号取槽的方法）。
        EquipmentSlot equipment = switch (slot) {
            case 0 -> EquipmentSlot.FEET;
            case 1 -> EquipmentSlot.LEGS;
            case 2 -> EquipmentSlot.CHEST;
            case 3 -> EquipmentSlot.HEAD;
            default -> throw new IllegalArgumentException("未知盔甲槽: " + slot);
        };
        return player.getItemBySlot(equipment);
    }

    private static boolean isArmor(ItemStack stack) {
        // 26.2 去掉了盔甲物品类，四个部位标签正是旧版盔甲物品的集合，鞘翅和南瓜头不算。
        return stack.is(ItemTags.HEAD_ARMOR) || stack.is(ItemTags.CHEST_ARMOR) || stack.is(ItemTags.LEG_ARMOR)
                || stack.is(ItemTags.FOOT_ARMOR);
    }

    private static boolean isDigger(ItemStack stack) {
        // 26.2 去掉了挖掘工具类，镐、斧、锹、锄四个标签对应旧版挖掘工具，剑和剪刀不算。
        return stack.is(ItemTags.PICKAXES) || stack.is(ItemTags.AXES) || stack.is(ItemTags.SHOVELS)
                || stack.is(ItemTags.HOES);
    }

    private record ArmorSnapshot(boolean[] slots, boolean mainHandArmor, boolean offHandArmor) {
        static ArmorSnapshot capture(ServerPlayer player) {
            boolean[] slots = new boolean[4];
            for (int slot = 0; slot < slots.length; slot++) {
                slots[slot] = !armor(player, slot).isEmpty();
            }
            ItemStack main = player.getMainHandItem();
            ItemStack off = player.getOffhandItem();
            return new ArmorSnapshot(slots, isArmor(main), isArmor(off));
        }

        boolean equipped(int slot) {
            return slots[slot];
        }
    }
}
