package dev.kizuna.playeranimation.animation;

import dev.kizuna.playeranimation.model.BoneId;
import dev.kizuna.playeranimation.model.Joint;
import dev.kizuna.playeranimation.model.Pose;
import dev.kizuna.playeranimation.model.RigLayout;
import dev.kizuna.playeranimation.model.Vec3;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class AnimationPlayer {
    private static final double SCRUB_RESTART_BLEND_SECONDS = 0.05;
    private static final double SCRUB_INTERPOLATION_SECONDS = 0.05;
    private static final float SCRUB_REWIND_THRESHOLD = 0.25f;
    private static final float MINING_LOOP_SECONDS = 0.20f;
    // 循环段边界判断的归一化容差，吸收 tick 取样与浮点误差。
    private static final float LOOP_REGION_EPSILON = 0.001f;
    private static final float ITEM_STATE_MIN_WEIGHT = 0.5f;
    private static final BoneId[] SOCKETS = {BoneId.R_ITEM, BoneId.L_ITEM};
    private static final Set<BoneId> TORSO = EnumSet.of(BoneId.PELVIS, BoneId.WAIST, BoneId.CHEST, BoneId.HEAD);
    /** 全身第一人称里不往前移的骨：整身的根。 */
    private static final Set<BoneId> FORWARD_CLAMPED = EnumSet.of(BoneId.ROOT, BoneId.PELVIS);
    /** 实体刚进视野时，服务端会把它正在播的动作连同原起点一并补发；这段时间里收到的算补发。 */
    private static final double CATCH_UP_SECONDS = 0.25;
    /** 循环在下、其余在上，再按优先级；架势的上身层总压在架势的步子上面，步子换得再晚也一样。 */
    private static final Comparator<Playback> LAYER_ORDER =
            Comparator.comparingInt((Playback p) -> p.loop() == AnimationClip.Loop.REPEAT ? 0 : 1)
                    .thenComparingInt(p -> p.entry.priority())
                    .thenComparingInt(p -> p.stance == StancePart.UPPER ? 1 : 0)
                    .thenComparingLong(p -> p.sequence);
    private final List<Playback> playing = new ArrayList<>();
    private final Map<String, Swing> swings = new HashMap<>();
    private long sequence;
    /** 这个播放器第一次收到播放的时刻；还没收到过是 NaN。 */
    private double firstPlayAt = Double.NaN;

    /** 接力道上的一次性剪辑播完以后停在末帧等下一段，最多这么多秒。 */
    public static final double LANE_HOLD_SECONDS = 2;

    public enum Handedness { RIGHT, LEFT }
    private enum PlaybackMode { FREE, SCRUB }
    /** 架势的三层：站姿或步子、走跑时压在步子上的上身、进入和退出段。由 {@link StancePlayback} 起停。 */
    enum StancePart { BASE, UPPER, PASS }
    /**
     * lane 是接力道，null 表示不接力。同一条道上一次只有一段：新的一段从上一段当时的姿势淡入，盖满以前上一段不退，
     * 底层不会从两段之间透出来；一次性剪辑播完停在末帧等下一段或停止，最多等 {@link #LANE_HOLD_SECONDS} 秒，
     * 再没人接就淡回底层，不会一直僵着。
     * strength 是这段剪辑的混合权重 (0,1]，乘在淡入淡出上，只管画面：1 是整段生效，0.5 停在下层姿势和剪辑姿势的正中间。
     */
    public record PlaybackRequest(double start, Handedness handedness, String playId,
                                  AnimationClip.Loop loopOverride, double rate, String lane, double strength) {
        public PlaybackRequest {
            // 本地 API 也可直接创建请求，在进入时钟之前校验倍率。
            validatePlaybackRate(rate);
            validatePlaybackStrength(strength);
        }

        public PlaybackRequest(double start, Handedness handedness, String playId,
                               AnimationClip.Loop loopOverride, double rate, String lane) {
            this(start, handedness, playId, loopOverride, rate, lane, 1);
        }

        public PlaybackRequest(double start, Handedness handedness, String playId,
                               AnimationClip.Loop loopOverride) {
            this(start, handedness, playId, loopOverride, 1);
        }

        public PlaybackRequest(double start, Handedness handedness, String playId,
                               AnimationClip.Loop loopOverride, double rate) {
            this(start, handedness, playId, loopOverride, rate, null);
        }
    }
    /** 仍有权重的播放实例：剪辑秒与淡入淡出权重。 */
    public record ActivePlayback(AnimationEntry entry, float time, float weight, boolean mirrored) { }

    /** scrub 收到 [0,1] 以外的进度时怎么办：返回夹好的进度，或者抛。 */
    @FunctionalInterface
    public interface OutOfRangeProgress {
        float accept(String animationId, float progress);
    }

    private static final Logger LOG = LoggerFactory.getLogger("kizuna_players_animation");
    private static final AtomicBoolean WARNED_OUT_OF_RANGE = new AtomicBoolean();

    /** 越界直接抛，崩溃报告里带动作 ID 和收到的值。 */
    public static final OutOfRangeProgress REJECT_OUT_OF_RANGE = (animationId, progress) -> {
        throw new IllegalArgumentException("动画 scrub 进度必须在 [0,1]：" + animationId + " 收到 " + progress);
    };

    /**
     * 默认处理：开发和测试里抛，好当场看到是谁算错了；正式包（客户端和专用服务器一样）夹进 [0,1] 照播，
     * 只带栈警告一次。不靠各入口自己装，新的入口默认就不会因为越界崩游戏。
     */
    public static final OutOfRangeProgress DEFAULT_OUT_OF_RANGE = (animationId, progress) -> {
        if (strict()) {
            return REJECT_OUT_OF_RANGE.accept(animationId, progress);
        }
        if (WARNED_OUT_OF_RANGE.compareAndSet(false, true)) {
            LOG.warn("动画 {} 的取样进度 {} 不在 [0,1]，已夹到范围内照常播放；同类情况只提示这一次", animationId, progress,
                    new IllegalArgumentException("scrub 进度越界"));
        }
        return clampProgress(progress);
    };

    private static volatile OutOfRangeProgress outOfRange = DEFAULT_OUT_OF_RANGE;
    private static volatile Boolean strictOverride;
    private static volatile Boolean developmentEnvironment;

    public static void outOfRangeProgress(OutOfRangeProgress handler) {
        outOfRange = java.util.Objects.requireNonNull(handler);
    }

    /**
     * 开发和测试环境照旧抛、正式包兜住的总开关；客户端渲染兜底 RenderGuard 用的也是这一个。
     * 没有 Fabric 加载器的纯单测当作开发环境。
     */
    public static boolean strict() {
        Boolean override = strictOverride;
        if (override != null) {
            return override;
        }
        Boolean development = developmentEnvironment;
        if (development == null) {
            development = detectDevelopmentEnvironment();
            developmentEnvironment = development;
        }
        return development;
    }

    /** 只给测试用：true/false 强制开发或正式行为，null 恢复按运行环境判断；同时重置「已警告」。 */
    public static void strictOverride(Boolean strict) {
        strictOverride = strict;
        WARNED_OUT_OF_RANGE.set(false);
    }

    /** 只给测试用：正式行为下是否已经警告过越界。 */
    static boolean outOfRangeWarned() {
        return WARNED_OUT_OF_RANGE.get();
    }

    private static boolean detectDevelopmentEnvironment() {
        try {
            return FabricLoader.getInstance().isDevelopmentEnvironment();
        } catch (RuntimeException | LinkageError noLoader) {
            return true;
        }
    }

    /** 夹进 [0,1]；NaN 当作起点。 */
    public static float clampProgress(float progress) {
        if (Float.isNaN(progress)) {
            return 0;
        }
        return Math.clamp(progress, 0f, 1f);
    }

    public static void validatePlaybackRate(double rate) {
        // 自由播放只允许放慢；所有入口共用这条时钟约束。
        if (!Double.isFinite(rate) || rate <= 0 || rate > 1) {
            throw new IllegalArgumentException("playback_rate 必须是 (0,1] 内的有限值");
        }
    }

    public static void validatePlaybackStrength(double strength) {
        // 混合权重不外推；要完全不显示就不播，所以 0 也拒绝。
        if (!Double.isFinite(strength) || strength <= 0 || strength > 1) {
            throw new IllegalArgumentException("playback_strength 必须是 (0,1] 内的有限值");
        }
    }

    public void play(AnimationEntry entry, double now, boolean leftHanded) {
        Handedness handedness = leftHanded ? Handedness.LEFT : Handedness.RIGHT;
        play(entry, now, new PlaybackRequest(now, handedness, null, null));
    }

    /**
     * 按原版动作的归一化进度取样。相同动作在连续 tick 中只更新游标，不重建播放实例，
     * 因而不会反复触发淡入或丢失当前的上层叠加。
     */
    public void scrub(AnimationEntry entry, double now, float normalizedProgress, boolean leftHanded) {
        scrub(entry, now, normalizedProgress, leftHanded, 1);
    }

    /** strength 是这段剪辑的混合权重 (0,1]，见 {@link PlaybackRequest}；同一段剪辑下一次取样可以换。 */
    public void scrub(AnimationEntry entry, double now, float normalizedProgress, boolean leftHanded,
                      double strength) {
        validatePlaybackStrength(strength);
        if (!Float.isFinite(normalizedProgress) || normalizedProgress < 0 || normalizedProgress > 1) {
            normalizedProgress = outOfRange.accept(entry.id(), normalizedProgress);
        }
        boolean mirror = leftHanded && entry.hand() != AnimationEntry.Hand.NONE;
        for (Playback playback : playing) {
            if (playback.scrub && playback.entry.id().equals(entry.id()) && playback.mirror == mirror
                    && Double.isNaN(playback.stopped)) {
                playback.updateScrub(now, normalizedProgress);
                playback.strength = strength;
                return;
            }
        }
        // 自由播放与 scrub 不能同时占用同一动作 ID；旧实例从当前姿态淡出。
        stop(entry.id(), now);
        Handedness handedness = leftHanded ? Handedness.LEFT : Handedness.RIGHT;
        PlaybackRequest request = new PlaybackRequest(now, handedness, null, null, 1, null, strength);
        Playback playback = new Playback(entry, request, sequence++, PlaybackMode.SCRUB, now, shownAt(now, now));
        playback.scrubFrom = normalizedProgress;
        playback.scrubTarget = normalizedProgress;
        playback.scrubUpdatedAt = now;
        playing.add(playback);
        playing.sort(LAYER_ORDER);
    }

    /** 原版一下挥手：上次取样的进度，以及起手时是否已被出招剪辑盖住。 */
    private record Swing(float progress, boolean covered) { }

    /**
     * 画原版的一下挥手（普攻挥砍、矛戳刺）。功法每次打击都会另调一次原版挥手；起手那一刻 {@code above} 里正播着管住双臂、
     * 优先级更高的剪辑，这一下从头到尾不画，剪辑先收掉也不会露出后半截。进度回退算新的一下，重新判断。
     */
    public void scrubSwing(AnimationEntry entry, double now, float progress, boolean leftHanded,
                           AnimationPlayer above) {
        // 只在起手时定一次：普攻挥到一半才起式，照旧由式的剪辑在上层盖住，不从中间掐断。
        Swing last = swings.get(entry.id());
        boolean covered;
        if (last != null && progress >= last.progress()) {
            covered = last.covered();
        } else {
            covered = above != null && above.coversArms(entry.priority(), now);
        }
        swings.put(entry.id(), new Swing(progress, covered));
        if (covered) {
            stop(entry.id(), now);
        } else {
            scrub(entry, now, progress, leftHanded);
        }
    }

    /** 这一下挥手结束：停掉动画，下次再挥重新判断有没有被盖住。 */
    public void endSwing(String id, double now) {
        swings.remove(id);
        stop(id, now);
    }

    private boolean coversArms(int priority, double now) {
        // 淡出中的不算；原版状态驱动的 scrub 不是出招。移动时只让出腿的剪辑照样管着双臂。
        for (Playback playback : playing) {
            var mask = playback.entry.mask();
            if (!playback.scrub && now < playback.fadeStart() && playback.entry.priority() > priority
                    && (mask == AnimationEntry.Mask.FULL || mask == AnimationEntry.Mask.UPPER)) {
                return true;
            }
        }
        return false;
    }

    /** 返回是否处理了新的播放请求；同一实例的补发返回 false，供调用方保留附属视觉状态。 */
    public boolean synchronize(AnimationEntry entry, double now, double start, boolean leftHanded, String playId) {
        Handedness handedness = leftHanded ? Handedness.LEFT : Handedness.RIGHT;
        return synchronize(entry, now, new PlaybackRequest(start, handedness, playId, null));
    }

    public boolean synchronize(AnimationEntry entry, double now, PlaybackRequest request) {
        return synchronize(entry, now, request, now - request.start());
    }

    public boolean synchronize(AnimationEntry entry, double now, PlaybackRequest request, double elapsedSeconds) {
        // 同一播放请求的补发不重置播放器；同 tick 的再次播放仍有不同请求 ID。
        for (Playback playback : playing) {
            if (playback.entry.id().equals(entry.id()) && request.playId().equals(playback.playId)
                    && playback.requestedStart == request.start()
                    && Double.isNaN(playback.stopped)) {
                return false;
            }
        }
        start(entry, now, request, now - elapsedSeconds);
        return true;
    }

    public void play(AnimationEntry entry, double now, PlaybackRequest request) {
        start(entry, now, request, request.start());
    }

    private void start(AnimationEntry entry, double now, PlaybackRequest request, double localStart) {
        // 接力道上的上一段先取下来垫在新的一段底下，再按同名停止，免得它跟着淡出。
        Playback from = takeOver(request.lane(), now);
        // 重播同名动画时旧实例从当前时刻淡出，新实例按指定起点取样。
        stop(entry.id(), now);
        double shown = from == null ? shownAt(localStart, now) : Math.max(localStart, now);
        Playback playback = new Playback(entry, request, sequence++, PlaybackMode.FREE, localStart, shown);
        playback.from = from;
        if (request.playId() != null && now > localStart) {
            playback.lastEventTime = (now - localStart) * request.rate();
        }
        if (playback.finished(now)) {
            return;
        }
        playing.add(playback);
        playing.sort(LAYER_ORDER);
    }

    /** 取下这条接力道上正在播的一段，冻在此刻；道是 null、或道上没有在播的（已经在淡出的不算），返回 null。 */
    private Playback takeOver(String lane, double now) {
        if (lane == null) {
            return null;
        }
        for (Playback playback : playing) {
            if (lane.equals(playback.lane) && now <= playback.fadeStart()) {
                playing.remove(playback);
                playback.stopped = now;
                playback.handedOver = true;
                return playback;
            }
        }
        return null;
    }

    /** 这条道上正在播的一段此刻走到剪辑的几分之几（循环的取一圈以内）；没有在播的返回 0。 */
    double lanePhase(String lane, double now) {
        Playback playback = onLane(lane, now);
        return playback == null ? 0 : playback.time(now) / playback.entry.clip().duration();
    }

    /** 改这条道上正在播的一段的倍率：已经播到的位置不变，从此刻起按新倍率走。 */
    void laneRate(String lane, double now, double rate) {
        Playback playback = onLane(lane, now);
        if (playback != null && playback.rate != rate) {
            playback.start = now - (now - playback.start) * playback.rate / rate;
            playback.rate = rate;
        }
    }

    private Playback onLane(String lane, double now) {
        for (Playback playback : playing) {
            if (lane.equals(playback.lane) && now <= playback.fadeStart()) {
                return playback;
            }
        }
        return null;
    }

    private double shownAt(double localStart, double now) {
        // 淡入从这个实例真正开始显示的那一刻算：承接时后一式从剪辑中间起播、效果迟到，时钟起点都早于现在，
        // 照时钟起点算淡入就是一出现就全权重，等于硬切。
        // 例外是实体刚进视野时的补发：那是早就在播的动作，照原进度直接显示，不该再从原版姿态淡入一遍。
        if (Double.isNaN(firstPlayAt)) {
            firstPlayAt = now;
        }
        if (now - firstPlayAt <= CATCH_UP_SECONDS) {
            return localStart;
        }
        return Math.max(localStart, now);
    }

    public void stop(String id, double now) {
        // 停止时冻结当前动画时间，淡出只改变它相对下层的权重。
        for (Playback playback : playing) {
            // 架势跟着「摆没摆架势」走，不受别处停全部、停同名的影响。
            if (playback.stance == null && (id == null || playback.entry.id().equals(id))
                    && Double.isNaN(playback.stopped)) {
                playback.stopped = now;
            }
        }
    }

    /** 起一层架势；start 是剪辑的零点，可以晚于 now（等进入段播完），也可以早于 now（接着原来的呼吸）。 */
    void playStance(StancePart part, AnimationEntry entry, double now, double start, Handedness handedness) {
        String lane = part == StancePart.PASS ? null : "stance_" + part;
        Playback from = takeOver(lane, now);
        PlaybackRequest request = new PlaybackRequest(start, handedness, null, null, 1, lane);
        Playback playback = new Playback(entry, request, sequence++, PlaybackMode.FREE, start,
                from == null ? shownAt(start, now) : now);
        playback.from = from;
        playback.stance = part;
        playing.add(playback);
        playing.sort(LAYER_ORDER);
    }

    /** 上身层不淡入，立刻满权重：它接的正是底下刚才那个姿势。 */
    void showStanceUpper() {
        for (Playback playback : playing) {
            if (playback.stance == StancePart.UPPER && Double.isNaN(playback.stopped)) {
                playback.shownAt = Double.NEGATIVE_INFINITY;
            }
        }
    }

    /** 收掉一层架势，part 为 null 是全部；immediately 为 true 时不淡出，底下已经是同一个姿势才能这样收。 */
    void endStance(StancePart part, double now, boolean immediately) {
        for (Playback playback : playing) {
            if (playback.stance != null && (part == null || playback.stance == part)
                    && Double.isNaN(playback.stopped)) {
                playback.stopped = immediately ? Double.NEGATIVE_INFINITY : now;
            }
        }
        if (immediately) {
            playing.removeIf(playback -> playback.stopped == Double.NEGATIVE_INFINITY);
        }
    }

    private boolean stanceShown(double now) {
        for (Playback playback : playing) {
            if (playback.stance != null && playback.weight(now) > 0) {
                return true;
            }
        }
        return false;
    }

    public boolean empty() {
        return playing.isEmpty();
    }

    public boolean hasActive(String id, double now) {
        // 渲染每帧要问十来次，不走 stream。
        for (Playback top : playing) {
            for (Playback playback = top; playback != null; playback = playback.from(now)) {
                if (playback.entry.id().equals(id) && !playback.finished(now) && playback.weight(now) > 0) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 当前仍有权重的播放实例，供渲染期读取索引里按剪辑时间生效的字段（如 aim_windows）。 */
    public List<ActivePlayback> active(double now) {
        List<ActivePlayback> result = new ArrayList<>();
        for (Playback playback : playing) {
            float weight = playback.weight(now);
            if (!playback.finished(now) && weight > 0) {
                result.add(new ActivePlayback(playback.entry, playback.time(now), weight, playback.mirror));
            }
        }
        return result;
    }

    public Float itemValue(AnimationEntry.Hand hand, ItemStates.Channel channel, double now) {
        // 从最高播放层选过半的持物轨道；一层都不过半时用最高一层还在淡入的，所以从原版淡入的剪辑首帧就用剪辑值。
        // 未声明的通道和淡出后的状态交还原版。
        Playback fadingIn = null;
        for (int index = playing.size() - 1; index >= 0; index--) {
            Playback playback = playing.get(index);
            AnimationEntry entry = playback.entry;
            if (entry.hand() != hand || entry.itemStates() == null || playback.finished(now)) {
                continue;
            }
            if (playback.weight(now) >= ITEM_STATE_MIN_WEIGHT) {
                return entry.itemStates().value(channel, playback.time(now));
            }
            if (fadingIn == null && playback.fadingIn(now)) {
                fadingIn = playback;
            }
        }
        if (fadingIn == null) {
            return null;
        }
        return fadingIn.entry.itemStates().value(channel, fadingIn.time(now));
    }

    public boolean hasTwoHandedAction(double now) {
        for (Playback playback : playing) {
            if (!playback.finished(now) && playback.weight(now) > 0
                    && playback.entry.hand() == AnimationEntry.Hand.BOTH) {
                return true;
            }
        }
        return false;
    }

    public float normalizedProgress(String id, double now) {
        for (Playback playback : playing) {
            if (playback.entry.id().equals(id) && !playback.finished(now)) {
                if (playback.scrub) {
                    return playback.foldedTarget();
                }
                return (float) Math.min(1, playback.time(now) / playback.entry.clip().duration());
            }
        }
        return 0;
    }

    public boolean hasFirstPerson(double now) {
        return playing.stream().anyMatch(p -> p.entry.firstPerson() && p.weight(now) > 0
                && p.entry.clip().tracks().keySet().stream().anyMatch(b -> b.arm() && p.entry.mask().includes(b)));
    }

    public void advance(double now, BiConsumer<String, String> events) {
        // 事件仅随逻辑时钟前进；多次渲染同一帧不会重复触发 hit 或 release。
        List<String[]> pending = new ArrayList<>();
        for (Playback playback : playing) {
            if (now < playback.start) {
                // 客户端世界时钟短暂落后于服务端起点时，不能提前发送零秒事件。
                continue;
            }
            for (Playback under = playback.from; under != null; under = under.from) {
                // 交出去的那段停在交接那刻，补上它到那时为止还没发的事件（例如正好落在末帧的）。
                under.collectEvents(now, pending);
            }
            playback.collectEvents(now, pending);
            playback.from = playback.from(now);
        }
        playing.removeIf(p -> p.finished(now));
        // 回调可能启动或停止动画，遍历结束后再交给外部调用方。
        for (String[] event : pending) {
            events.accept(event[0], event[1]);
        }
    }

    public Pose[] sample(Pose[] base, double now, boolean firstPerson) {
        return sample(base, now, firstPerson, false);
    }

    public Pose[] sample(Pose[] base, double now, boolean firstPerson, boolean crouching) {
        View view = View.WORLD;
        if (firstPerson) {
            view = View.FIRST_PERSON_ARMS;
        }
        return sample(base, now, view, crouching);
    }

    /** 全身第一人称：同第三人称取样，但索引写了 fpv_torso: false 的剪辑不取胯、腰、胸、头。 */
    public Pose[] sampleFirstPersonBody(Pose[] base, double now, boolean crouching) {
        return sample(base, now, View.FIRST_PERSON_BODY, crouching);
    }

    /** 取样视角：第三人称、独立第一人称手臂入口、全身第一人称。 */
    private enum View { WORLD, FIRST_PERSON_ARMS, FIRST_PERSON_BODY }

    private Pose[] sample(Pose[] base, double now, View view, boolean crouching) {
        Pose[] result = base.clone();
        // 从低层到高层混合；缺失的骨与通道直接保留下层已有结果。
        for (Playback playback : playing) {
            if (view == View.FIRST_PERSON_ARMS && !playback.entry.firstPerson()) {
                continue;
            }
            if (view == View.FIRST_PERSON_BODY && playback.stance != null) {
                // 架势只给别人和第三人称看：举在脸前的拳、横在胸前的刀会一直挡着自己的镜头。
                continue;
            }
            layer(result, playback, now, view, crouching);
        }
        return result;
    }

    /** 把一段叠到 result 上。接力道上的先从上一段（没有就从底层）转到这一段，整组再一起淡出。 */
    private void layer(Pose[] result, Playback playback, double now, View view, boolean crouching) {
        float fadeIn = (float) playback.fadeIn(now);
        float fadeOut = (float) playback.fadeOut(now);
        if (playback.lane == null || fadeIn == 1 && fadeOut == 1) {
            tracks(result, playback, playback.weight(now), now, view, crouching);
            return;
        }
        Pose[] shown = result.clone();
        Playback from = playback.from(now);
        if (from != null) {
            layer(shown, from, now, view, crouching);
        }
        Pose[] next = result.clone();
        tracks(next, playback, (float) playback.strength, now, view, crouching);
        for (int joint = 0; joint < result.length; joint++) {
            result[joint] = result[joint].turn(shown[joint].turn(next[joint], fadeIn), fadeOut);
        }
    }

    private void tracks(Pose[] result, Playback playback, float weight, double now, View view, boolean crouching) {
        AnimationEntry entry = playback.entry;
        float time = playback.time(now);
        AnimationEntry.Mask mask = effectiveMask(playback, now, crouching);
        // 只取上身的一层从腰起，胯听底下的；底下的胯转过多少要在腰上抵掉，不然侧身的架子走起来变正，
        // 站着侧身出手又会打偏。
        Vec3 hips = view != View.FIRST_PERSON_BODY && mask == AnimationEntry.Mask.UPPER && counterHips(playback, now)
                ? result[BoneId.PELVIS.index()].rotation() : null;
        for (var trackEntry : entry.clip().tracks().entrySet()) {
            Joint source = trackEntry.getKey();
            if (!mask.includes(source) || skipsTrack(view, entry, source)) {
                continue;
            }
            Joint target = playback.mirror ? source.mirrored() : source;
            AnimationClip.Track track = trackEntry.getValue();
            Pose lower = result[target.index()];
            Vec3 position = lower.position();
            Vec3 rotation = lower.rotation();
            // Bedrock 导出值先恢复到 Blockbench，随后才做解剖左右镜像。
            if (track.position() != null) {
                Vec3 raw = track.position().sample(time, playback.loop() == AnimationClip.Loop.REPEAT);
                position = new Vec3(playback.mirror ? raw.x() : -raw.x(), raw.y(), raw.z());
                if (view == View.FIRST_PERSON_BODY && FORWARD_CLAMPED.contains(source)) {
                    // 全身第一人称：镜头留在实体原位，根骨、胯往前移会把胸口推到镜头上（踏阶前移 0.56 格，
                    // 整屏是衣服）。只抵掉往前（Blockbench −Z）的那部分，取下层；往后、左右、竖直照旧——
                    // 往后坐胯、侧移不会顶到镜头，抵掉反而把前倾的胸口送到镜头前。四肢相对身体照旧走。
                    position = new Vec3(position.x(), position.y(), Math.max(position.z(), lower.position().z()));
                }
            }
            if (track.rotation() != null) {
                Vec3 raw = track.rotation().sample(time, playback.loop() == AnimationClip.Loop.REPEAT);
                rotation = blockbenchRotation(raw, playback.mirror);
                if (hips != null && source == BoneId.WAIST) {
                    rotation = Pose.overHips(hips, ownHips(playback, time), rotation);
                }
            }
            result[target.index()] = lower.blend(new Pose(position, rotation), weight);
        }
        if (entry.rig() == RigLayout.HUMANOID) {
            blendSockets(result, playback, mask, time, weight);
        }
    }

    private boolean counterHips(Playback playback, double now) {
        return playback.stance == StancePart.UPPER
                || playback.stance == null && upperOverlay(playback.entry.id()) && stanceShown(now);
    }

    /** 架势上身层自己的胯转角；叠在架势上的普通动作按胯朝前算，架势淡掉以后和原来的样子一致。 */
    private static Vec3 ownHips(Playback playback, float time) {
        AnimationClip.Track track = playback.entry.clip().tracks().get(BoneId.PELVIS);
        if (playback.stance == null || track == null || track.rotation() == null) {
            return Vec3.ZERO;
        }
        return blockbenchRotation(track.rotation().sample(time, playback.loop() == AnimationClip.Loop.REPEAT),
                playback.mirror);
    }

    private static boolean skipsTrack(View view, AnimationEntry entry, Joint bone) {
        // 独立手臂入口只取手臂；全身第一人称按索引去掉躯干前倾，手臂、腿和挂点仍跟剪辑。
        return switch (view) {
            case WORLD -> false;
            case FIRST_PERSON_ARMS -> !bone.arm();
            case FIRST_PERSON_BODY -> !entry.firstPersonTorso() && TORSO.contains(bone);
        };
    }

    private static Vec3 blockbenchRotation(Vec3 raw, boolean mirror) {
        if (mirror) {
            return new Vec3(-raw.x(), raw.y(), -raw.z());
        }
        return new Vec3(-raw.x(), -raw.y(), raw.z());
    }

    private static void blendSockets(Pose[] result, Playback playback, AnimationEntry.Mask mask, float time,
                                     float weight) {
        // 挂点旋转跟着手：哪一层接管这只手的手臂，挂点就用那一层的 item_rotation，
        // 没写就转回零，所以上层挥手不会带着下层转过的刀。
        // 遮罩本身不含挂点，这里按挂点所在的手判断。
        AnimationEntry entry = playback.entry;
        for (BoneId socket : SOCKETS) {
            BoneId hand = socket.parent;
            if (!mask.includes(hand) || !playback.drivesArm(socket)) {
                continue;
            }
            Vec3 rotation = Vec3.ZERO;
            if (entry.itemRotation() != null && socket == itemSocket(entry.hand())) {
                rotation = blockbenchRotation(entry.itemRotation().sample(time), playback.mirror);
            }
            BoneId target = socket;
            if (playback.mirror) {
                target = socket.mirrored();
            }
            Pose lower = result[target.ordinal()];
            // item_offset 平移挂点，和骨骼位移关键帧同一约定（Blockbench X 反号，镜像时不反）；
            // 没写这个字段的剪辑挂点位置照旧取下层。
            Vec3 position = lower.position();
            if (entry.itemOffset() != null && socket == itemSocket(entry.hand())) {
                Vec3 raw = entry.itemOffset().sample(time);
                position = new Vec3(playback.mirror ? raw.x() : -raw.x(), raw.y(), raw.z());
            }
            result[target.ordinal()] = lower.blend(new Pose(position, rotation), weight);
        }
    }

    private static BoneId itemSocket(AnimationEntry.Hand hand) {
        // main 模板按右主手、off 模板按左副手写，镜像在调用方处理。
        if (hand == AnimationEntry.Hand.OFF) {
            return BoneId.L_ITEM;
        }
        return BoneId.R_ITEM;
    }

    private AnimationEntry.Mask effectiveMask(Playback playback, double now, boolean crouching) {
        if (playback.stance != null) {
            return playback.stance == StancePart.UPPER ? AnimationEntry.Mask.UPPER : playback.entry.mask();
        }
        if (playback.entry.mask() == AnimationEntry.Mask.FULL
                && (stanceOverlay(playback.entry.id()) || playback.entry.upperWhileMoving())) {
            // 格挡、受击、调息、蓄力的腿锁在架势踝位：静止架势上整段生效，移动底层、闪避、轻步和跃步上只取上身。
            // 索引写了 upper_while_moving 的条目（流金剑三式）同样处理：施放不减速，走动中出剑腿听底层。
            boolean moving = crouching || playing.stream().anyMatch(lower -> !lower.finished(now) && lower.weight(now) > 0
                    && (lowerBase(lower.entry.id()) || movingStance(lower.entry.id())));
            return moving ? AnimationEntry.Mask.UPPER : AnimationEntry.Mask.FULL;
        }
        if (playback.entry.mask() != AnimationEntry.Mask.FULL || !upperOverlay(playback.entry.id())) {
            return playback.entry.mask();
        }
        // 潜行时工具动作只接管上身，腿部继续使用原版姿态；底层比工具动作晚开始同样有效。
        boolean climbing = playing.stream().anyMatch(lower -> !lower.finished(now) && lower.weight(now) > 0
                && (lower.entry.id().equals("climb") || lower.entry.id().equals("qinggong_wall_climb")));
        if (climbing && singleArmWhileClimbing(playback.entry.id())) {
            // 攀爬中攻击、挖掘、放置只接管动作手臂，另一只手和双脚继续抓梯。
            return playback.entry.id().endsWith("_off") ? AnimationEntry.Mask.L_ARM : AnimationEntry.Mask.R_ARM;
        }
        // 架势底层（含静止的 stance_idle）是错步站姿：原版剪辑的腿是并步零位，整段生效会拖动脚，只取上身。
        boolean movingBase = crouching || climbing || playing.stream().anyMatch(lower -> !lower.finished(now)
                && lower.weight(now) > 0 && (lowerBase(lower.entry.id()) || movingStance(lower.entry.id())
                || lower.stance != null || lower.entry.id().equals("stance_idle") || stanceOverlay(lower.entry.id())));
        return movingBase ? AnimationEntry.Mask.UPPER : AnimationEntry.Mask.FULL;
    }

    private static boolean upperOverlay(String id) {
        return id.startsWith("attack") || id.startsWith("mine")
                || id.startsWith("use_item") || id.startsWith("place_block")
                || id.startsWith("eat") || id.startsWith("drink") || id.startsWith("block_shield")
                || id.startsWith("bow_draw") || id.startsWith("trident_charge")
                || id.startsWith("equip_")
                || id.startsWith("spyglass") || id.startsWith("toot_horn")
                || id.startsWith("crossbow_") || id.startsWith("brush") || id.startsWith("herb_knife");
    }

    private static boolean stanceOverlay(String id) {
        return id.startsWith("block_one_hand") || id.startsWith("block_two_hand")
                || id.equals("guard_arms") || id.equals("guard_arms_hit") || id.equals("guard_arms_lower")
                || id.equals("guard_weapon") || id.equals("guard_weapon_hit") || id.equals("guard_weapon_lower")
                || id.equals("technique_breath") || id.equals("technique_charge") || id.equals("status_stagger");
    }

    private static boolean movingStance(String id) {
        // 跃步在列：怪物下层没有 jump，跃步中出上身动作时腿仍须是跃步。
        // 架势除了站着的 _idle，进、退、走、跑都在动腿。
        return id.startsWith("stance_") && !id.endsWith("_idle") || id.startsWith("dodge_") || id.startsWith("technique_dash_")
                || id.equals("technique_leap");
    }

    private static boolean singleArmWhileClimbing(String id) {
        return id.startsWith("attack") || id.startsWith("mine") || id.startsWith("place_block");
    }

    private static boolean lowerBase(String id) {
        return switch (id) {
            case "walk", "run", "crouch_work", "sneak", "sneak_walk", "ride", "elytra", "jump", "jump_air", "jump_takeoff", "jump_land",
                 "meditate" -> true;
            default -> false;
        };
    }

    private static final class Playback {
        final AnimationEntry entry;
        double start;
        /** 淡入的起点，见 {@link AnimationPlayer#shownAt}。 */
        double shownAt;
        /** 架势的哪一层；不是架势时为 null。 */
        StancePart stance;
        final double requestedStart;
        double rate;
        /** 这段剪辑的混合权重，见 {@link PlaybackRequest}。 */
        double strength;
        final boolean mirror;
        final long sequence;
        final String playId;
        final boolean scrub;
        final AnimationClip.Loop loopOverride;
        final boolean drivesRightArm;
        final boolean drivesLeftArm;
        /** 接力道，见 {@link PlaybackRequest}。 */
        final String lane;
        double stopped = Double.NaN;
        /** 接力时垫在底下的上一段，盖满以后放掉。 */
        Playback from;
        /** 交给了同一条道上的下一段：冻在交接那刻，不自己淡出。 */
        boolean handedOver;
        double lastEventTime = -1;
        float scrubFrom;
        float scrubTarget;
        double scrubUpdatedAt;
        double scrubRestartAt = Double.NaN;

        Playback(AnimationEntry entry, PlaybackRequest request, long sequence, PlaybackMode mode, double localStart,
                 double shownAt) {
            // 每次播放有独立时钟，多个实体和同一动画的重播互不共享状态。
            this.entry = entry;
            this.start = localStart;
            this.shownAt = shownAt;
            this.requestedStart = request.start();
            this.rate = request.rate();
            this.strength = request.strength();
            this.mirror = request.handedness() == Handedness.LEFT && entry.hand() != AnimationEntry.Hand.NONE;
            this.sequence = sequence;
            this.playId = request.playId();
            this.scrub = mode == PlaybackMode.SCRUB;
            this.loopOverride = request.loopOverride();
            this.lane = request.lane();
            this.drivesRightArm = drivesArm(entry, BoneId.R_HAND);
            this.drivesLeftArm = drivesArm(entry, BoneId.L_HAND);
        }

        private static boolean drivesArm(AnimationEntry entry, BoneId hand) {
            // 剪辑有没有写这只手臂的任一根骨；起播时算一次，逐帧混合挂点时直接用。
            for (Joint bone : entry.clip().tracks().keySet()) {
                if (bone.skinPart().equals(hand.skinPart())) {
                    return true;
                }
            }
            return false;
        }

        boolean drivesArm(BoneId socket) {
            return socket == BoneId.R_ITEM ? drivesRightArm : drivesLeftArm;
        }

        AnimationClip.Loop loop() {
            // 未指定覆盖时保留资源声明的循环方式。
            if (loopOverride == null) {
                return entry.clip().loop();
            }
            return loopOverride;
        }

        private void updateScrub(double now, float normalizedProgress) {
            // 连续取样复用当前实例；循环接缝和一次性重触发保留各自的插值规则。
            float previous = foldedTarget();
            float visible = (float) (scrubTime(now) / entry.clip().duration());
            boolean rewound = normalizedProgress + SCRUB_REWIND_THRESHOLD < previous;
            scrubFrom = normalizedProgress;
            scrubTarget = normalizedProgress;
            scrubUpdatedAt = now;
            float miningLoopEnd = MINING_LOOP_SECONDS / entry.clip().duration();
            float offset = wrapOffset(visible, normalizedProgress);
            if (mining(entry.id()) && normalizedProgress < previous && previous <= miningLoopEnd) {
                // 从循环尾向首帧正向插值，避免 0.8 倍及急迫下的非整 tick 回绕倒放。
                scrubFrom = visible - miningLoopEnd;
                scrubRestartAt = Double.NaN;
            } else if (offset != 0) {
                // 循环段或循环资源跨接缝：目标沿最短方向越过接缝，插值不倒放整段。
                scrubFrom = visible;
                scrubTarget = normalizedProgress + offset;
                scrubRestartAt = Double.NaN;
            } else if (rewound && directLoopRestart(entry.id())) {
                // 挖掘/放置的子循环首尾同姿态，回绕直接接回零点，不淡回底层。
                scrubRestartAt = Double.NaN;
            } else {
                scrubFrom = visible;
                if (rewound) {
                    // 一次性动作重触发仍保留短交叉淡入，避免硬切预备姿态。
                    scrubRestartAt = now;
                }
            }
        }

        void collectEvents(double now, List<String[]> pending) {
            // scrub 回绕后允许新周期事件；自由循环按绝对周期遍历跨过的时间段。
            double end = eventEnd(now);
            AnimationClip clip = entry.clip();
            if (scrub && end < lastEventTime) {
                lastEventTime = -1;
            }
            long firstCycle = 0;
            long lastCycle = 0;
            if (loop() == AnimationClip.Loop.REPEAT) {
                firstCycle = Math.max(0, (long) Math.floor(lastEventTime / clip.duration()));
                lastCycle = (long) Math.floor(end / clip.duration());
            }
            for (long cycle = firstCycle; cycle <= lastCycle; cycle++) {
                for (AnimationClip.TimelineEvent event : clip.events()) {
                    double time = cycle * (double) clip.duration() + event.seconds();
                    if (time > lastEventTime && time <= end) {
                        pending.add(new String[]{entry.id(), eventName(event)});
                    }
                }
            }
            lastEventTime = Math.max(lastEventTime, end);
        }

        private double eventEnd(double now) {
            // 一次性动作的事件不能超出资源时长，scrub 使用权威进度。
            if (scrub) {
                return scrubEventTime();
            }
            double elapsed = Math.max(0, Math.min(now, stoppedOr(now)) - start) * rate;
            if (loop() == AnimationClip.Loop.REPEAT) {
                return elapsed;
            }
            return Math.min(elapsed, entry.clip().duration());
        }

        private String eventName(AnimationClip.TimelineEvent event) {
            // 解剖左右镜像时，脚步事件与实际落脚侧保持一致。
            String name = event.name();
            if (mirror && name.startsWith("step_")) {
                return name.equals("step_l") ? "step_r" : "step_l";
            }
            return name;
        }

        double stoppedOr(double now) {
            return Double.isNaN(stopped) ? now : stopped;
        }

        double fadeStart() {
            // 一次性动画在长度结束后淡出，接力道上的多等一阵下一段；循环与保持动作只在显式停止时淡出。
            double natural = Double.POSITIVE_INFINITY;
            if (!scrub && loop() == AnimationClip.Loop.ONCE) {
                natural = start + entry.clip().duration() / rate;
                if (lane != null) {
                    natural += LANE_HOLD_SECONDS;
                }
            }
            if (Double.isNaN(stopped)) {
                return natural;
            }
            return Math.min(natural, stopped);
        }

        boolean finished(double now) {
            return !handedOver && now >= fadeStart() + entry.blendOut();
        }

        boolean fadingIn(double now) {
            // 没停、没到淡出，还在从下层淡入的头一段。
            return Double.isNaN(stopped) && now < fadeStart() && now - shownAt < entry.blendIn();
        }

        /** 还垫在底下的上一段；没有、或这一段已经盖满时是 null。 */
        Playback from(double now) {
            return from != null && fadeIn(now) < 1 ? from : null;
        }

        float weight(double now) {
            return (float) (fadeIn(now) * fadeOut(now) * strength);
        }

        double fadeIn(double now) {
            // 提前停止时保留已淡入的权重，避免停止瞬间跳到全权重。
            double elapsed = Math.max(0, Math.min(now, fadeStart()) - shownAt);
            double fadeIn = entry.blendIn() == 0 ? 1 : Math.min(1, elapsed / entry.blendIn());
            if (scrub && !Double.isNaN(scrubRestartAt)) {
                fadeIn = Math.min(fadeIn, Math.max(0,
                        (now - scrubRestartAt) / SCRUB_RESTART_BLEND_SECONDS));
            }
            return fadeIn;
        }

        double fadeOut(double now) {
            if (handedOver || now < fadeStart()) {
                return 1;
            }
            return entry.blendOut() == 0 ? 0 : Math.max(0, 1 - (now - fadeStart()) / entry.blendOut());
        }

        float time(double now) {
            if (scrub) {
                return (float) scrubTime(now);
            }
            double elapsed = Math.max(0, stoppedOr(now) - start) * rate;
            // 非循环动画在淡出阶段保持末帧，循环动画停止后冻结停止时的局部时间。
            AnimationClip.Loop mode = loop();
            if (mode == AnimationClip.Loop.REPEAT) {
                return (float) (elapsed % entry.clip().duration());
            }
            if (entry.regionClock() == AnimationEntry.RegionClock.FREE_AND_SCRUB && mode == AnimationClip.Loop.HOLD) {
                return (float) regionTime(elapsed);
            }
            return (float) Math.min(elapsed, entry.clip().duration());
        }

        double scrubTime(double now) {
            // 更新边界沿用可见姿态，再插值到权威目标；停止时冻结插值游标，只改变混合权重。
            double elapsed = stoppedOr(now) - scrubUpdatedAt;
            double amount = Math.clamp(elapsed / SCRUB_INTERPOLATION_SECONDS, 0, 1);
            double progress = scrubFrom + (scrubTarget - scrubFrom) * amount;
            double rawTime = progress * entry.clip().duration();
            double miningTime = rawTime;
            if (rawTime < 0 && mining(entry.id())) {
                miningTime = rawTime + MINING_LOOP_SECONDS;
            }
            double regionTime = regionTime(miningTime);
            if (loop() == AnimationClip.Loop.REPEAT) {
                // 循环资源的回绕目标可能落在 [0,1] 之外，按剪辑长度取模回到同一周期。
                double duration = entry.clip().duration();
                return (regionTime % duration + duration) % duration;
            }
            return regionTime;
        }

        float foldedTarget() {
            // 回绕插值会把目标暂存在接缝另一侧；对外和下次比较时折回权威区间。
            if (loop() == AnimationClip.Loop.REPEAT) {
                return scrubTarget - (float) Math.floor(scrubTarget);
            }
            if (entry.loopRegionStart() != null && scrubTarget * entry.clip().duration() >= entry.loopRegionEnd()) {
                return scrubTarget - loopRegionLength();
            }
            return scrubTarget;
        }

        float wrapOffset(float previous, float target) {
            // 只有确实跨越循环接缝才返回偏移：循环资源取最短方向，循环段只会正向回绕。
            if (loop() == AnimationClip.Loop.REPEAT) {
                if (previous - target > 0.5f) {
                    return 1;
                }
                if (target - previous > 0.5f) {
                    return -1;
                }
                return 0;
            }
            if (entry.loopRegionStart() == null || target >= previous) {
                return 0;
            }
            float duration = entry.clip().duration();
            float start = entry.loopRegionStart() / duration - LOOP_REGION_EPSILON;
            float end = entry.loopRegionEnd() / duration + LOOP_REGION_EPSILON;
            boolean inside = previous >= start && previous <= end && target >= start && target <= end;
            return inside ? loopRegionLength() : 0;
        }

        private float loopRegionLength() {
            return (entry.loopRegionEnd() - entry.loopRegionStart()) / entry.clip().duration();
        }

        double scrubEventTime() {
            double time = scrubTarget * entry.clip().duration();
            return regionTime(time);
        }

        private double regionTime(double time) {
            // 首次进入区间前保留起手，之后按剪辑秒采样同一段呼吸。
            if (entry.loopRegionStart() != null && time >= entry.loopRegionEnd()) {
                double start = entry.loopRegionStart();
                double length = entry.loopRegionEnd() - start;
                return start + ((time - start) % length + length) % length;
            }
            return time;
        }
    }

    private static boolean directLoopRestart(String id) {
        return mining(id)
                || id.equals("place_block") || id.equals("place_block_off");
    }

    private static boolean mining(String id) {
        return id.equals("mine_main") || id.equals("mine_off");
    }
}
