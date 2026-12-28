package dev.kizuna.playeranimation.animation;

import dev.kizuna.playeranimation.animation.AnimationPlayer.Handedness;
import dev.kizuna.playeranimation.animation.AnimationPlayer.StancePart;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 一个人的战斗架势怎么播：进入段、循环段、退出段，走跑时腿用通用步子、上身留着这一种。
 * 只在架势、步态变了的时候起播，出手、受击、格挡叠在上面，淡出以后露出来的还是这一种。
 */
public final class StancePlayback {
    /** 这一刻的步子；左右是相对身体的方向。 */
    public enum Motion { STILL, FORWARD, BACK, LEFT, RIGHT, RUN }

    /** 走动时扛上肩的重兵，站定这么久（秒）才重新拄地，免得走走停停来回换。 */
    static final double PLANT_AGAIN = 0.6;
    private static final Logger LOG = LoggerFactory.getLogger(StancePlayback.class);
    private static final AtomicBoolean WARNED_MISSING = new AtomicBoolean();
    private final Function<String, AnimationEntry> clips;
    /** 正在摆的变体；空串是没有摆。 */
    private String variant = "";
    private AnimationPlayer player;
    private Handedness handedness;
    private String base = "";
    private String upper = "";
    /** 循环段的零点：站着、走着用同一个，两边接得上呼吸。 */
    private double origin;
    private double enterEnds = Double.NaN;
    /** 循环段盖满、进入段可以撤掉的时刻。 */
    private double enterCovered = Double.NaN;
    private double exitEnds = Double.NaN;
    private double loopsEnd = Double.NaN;
    private double upperEnds = Double.NaN;
    private boolean alreadyStanding;
    /** 上一次迈步的时刻，只给拄地用。 */
    private double lastStep = Double.NEGATIVE_INFINITY;
    /** 上一刻的步子；架势和步子都没变就不用再查剪辑。 */
    private Motion shown;

    public StancePlayback(Function<String, AnimationEntry> clips) {
        this.clips = clips;
    }

    /**
     * @param wanted 要摆的变体，空串是不摆
     * @param motion 这一刻的步子
     * @return 还有没有东西要播；false 时可以丢掉这个对象
     */
    public boolean update(AnimationPlayer target, String wanted, Motion motion, Handedness hand, double now) {
        if (player != target || handedness != hand) {
            // 播放器换了一个，或换了惯用手：镜像在起播时定死，要重新起。
            if (player != null) {
                player.endStance(null, now, false /* immediately */);
            }
            forget();
            player = target;
            handedness = hand;
        }
        String fitting = grounded(wanted, motion, now);
        boolean changed = !fitting.equals(variant);
        if (changed) {
            change(fitting, motion, now);
        }
        if (!variant.isEmpty() && (changed || motion != shown)) {
            gait(motion, now);
        }
        shown = motion;
        settle(motion, now);
        return !variant.isEmpty() || !Double.isNaN(exitEnds);
    }

    /** 拄地的重兵只在站定时拄着，走起来换成扛肩。 */
    private String grounded(String wanted, Motion motion, double now) {
        if (!wanted.equals(StanceCatalog.PLANTED)) {
            return wanted;
        }
        if (motion != Motion.STILL) {
            lastStep = now;
        }
        return now - lastStep < PLANT_AGAIN ? StanceCatalog.SHOULDERED : wanted;
    }

    /** 刚看见的人早就摆着架势：下一次起播直接站好，不播进入段。 */
    public void alreadyStanding() {
        alreadyStanding = true;
    }

    private void forget() {
        variant = "";
        base = "";
        upper = "";
        enterEnds = Double.NaN;
        exitEnds = Double.NaN;
        loopsEnd = Double.NaN;
        upperEnds = Double.NaN;
        shown = null;
    }

    private void change(String wanted, Motion motion, double now) {
        String previous = variant;
        variant = wanted;
        if (wanted.isEmpty()) {
            leave(previous, motion, now);
            return;
        }
        endPass(now);
        origin = now;
        boolean entering = previous.isEmpty() && !alreadyStanding;
        alreadyStanding = false;
        if (entering && motion == Motion.STILL) {
            AnimationEntry enter = clip(wanted, "enter");
            player.playStance(StancePart.PASS, enter, now, now, handedness);
            enterEnds = now + enter.clip().duration();
            origin = enterEnds;
            enterCovered = enterEnds + clip(wanted, "idle").blendIn();
        }
        // 上一次退出还没收完的循环段由新的一段接手。
        loopsEnd = Double.NaN;
    }

    private void leave(String previous, Motion motion, double now) {
        endPass(now);
        base = "";
        upper = "";
        upperEnds = Double.NaN;
        if (motion != Motion.STILL) {
            player.endStance(StancePart.BASE, now, false /* immediately */);
            player.endStance(StancePart.UPPER, now, false /* immediately */);
            return;
        }
        AnimationEntry exit = clip(previous, "exit");
        player.playStance(StancePart.PASS, exit, now, now, handedness);
        exitEnds = now + exit.clip().duration();
        // 退出段盖满以前循环段先不撤，不然会透出原版站姿。
        loopsEnd = now + exit.blendIn();
    }

    private void endPass(double now) {
        if (!Double.isNaN(enterEnds) || !Double.isNaN(exitEnds)) {
            player.endStance(StancePart.PASS, now, false /* immediately */);
        }
        enterEnds = Double.NaN;
        exitEnds = Double.NaN;
    }

    private void gait(Motion motion, double now) {
        AnimationEntry idle = clip(variant, "idle");
        if (motion != Motion.STILL && !Double.isNaN(enterEnds)) {
            // 还没摆好就迈步：不等进入段播完。
            endPass(now);
            origin = now;
        }
        AnimationEntry lower = motion == Motion.STILL ? idle : step(motion);
        boolean layered = motion != Motion.STILL && !StanceCatalog.ownGait(variant);
        if (!lower.id().equals(base)) {
            // 已经站稳在这一种上才谈得上直接接住；进入段没播完就迈步的，照常淡入。
            boolean fromStill = base.equals(idle.id()) && now >= origin + idle.blendIn();
            player.playStance(StancePart.BASE, lower, now, motion == Motion.STILL ? origin : now, handedness);
            base = lower.id();
            if (layered && fromStill) {
                // 站着的那一段换成步子的同时上身层直接满权重接住，两臂不会往步子的手势上晃一下。
                player.endStance(StancePart.UPPER, now, true /* immediately */);
                player.playStance(StancePart.UPPER, idle, now, origin, handedness);
                player.showStanceUpper();
                upper = idle.id();
            }
        }
        if (layered) {
            upperEnds = Double.NaN;
            if (!upper.equals(idle.id())) {
                player.playStance(StancePart.UPPER, idle, now, origin, handedness);
                upper = idle.id();
            }
        } else if (!upper.isEmpty() && Double.isNaN(upperEnds)) {
            // 等底下那一段盖满再撤上身层，理由同上。
            upperEnds = now + lower.blendIn();
        }
    }

    private void settle(Motion motion, double now) {
        if (!Double.isNaN(upperEnds) && now >= upperEnds) {
            player.endStance(StancePart.UPPER, now, StanceCatalog.clip(variant, "idle").equals(upper));
            upper = "";
            upperEnds = Double.NaN;
        }
        if (!Double.isNaN(enterEnds) && now >= enterCovered) {
            player.endStance(StancePart.PASS, now, false /* immediately */);
            enterEnds = Double.NaN;
        }
        if (!Double.isNaN(loopsEnd) && now >= loopsEnd) {
            player.endStance(StancePart.BASE, now, false /* immediately */);
            player.endStance(StancePart.UPPER, now, false /* immediately */);
            loopsEnd = Double.NaN;
        }
        if (!Double.isNaN(exitEnds) && (now >= exitEnds || motion != Motion.STILL)) {
            player.endStance(StancePart.PASS, now, false /* immediately */);
            exitEnds = Double.NaN;
            if (!Double.isNaN(loopsEnd)) {
                player.endStance(StancePart.BASE, now, false /* immediately */);
                player.endStance(StancePart.UPPER, now, false /* immediately */);
                loopsEnd = Double.NaN;
            }
        }
    }

    private AnimationEntry step(Motion motion) {
        if (StanceCatalog.ownGait(variant)) {
            return clip(variant, motion == Motion.RUN ? "run" : "walk");
        }
        boolean mirrored = handedness == Handedness.LEFT;
        // 左撇子整段左右互换，往左走要取往右的那一段。
        String id = switch (motion) {
            case RUN -> "stance_run";
            case BACK -> "stance_walk_back";
            case LEFT -> mirrored ? "stance_walk_right" : "stance_walk_left";
            case RIGHT -> mirrored ? "stance_walk_left" : "stance_walk_right";
            default -> "stance_walk_forward";
        };
        AnimationEntry entry = clips.apply(id);
        if (entry == null) {
            throw new IllegalStateException("缺少通用架势步子: " + id);
        }
        return entry;
    }

    /** 变体的一段；缺了就退回通用架势，开发环境直接抛。 */
    private AnimationEntry clip(String name, String part) {
        String id = StanceCatalog.clip(name, part);
        AnimationEntry entry = clips.apply(id);
        if (entry != null) {
            return entry;
        }
        if (AnimationPlayer.strict()) {
            throw new IllegalArgumentException("缺少架势剪辑: " + id);
        }
        if (WARNED_MISSING.compareAndSet(false, true)) {
            LOG.warn("缺少架势剪辑 {}，退回通用架势；同类情况只提示这一次", id);
        }
        String shared = part.equals("walk") ? "stance_walk_forward" : "stance_" + part;
        AnimationEntry fallback = clips.apply(shared);
        if (fallback == null) {
            throw new IllegalStateException("缺少通用架势剪辑: " + shared);
        }
        return fallback;
    }

    /** 相对身体的移动方向分到四个扇区；正角在左，边界留 10 度，免得斜走时来回换。 */
    public static Motion direction(double degrees, Motion previous) {
        double angle = Math.abs(wrap(degrees));
        Motion nearest = angle <= 45 ? Motion.FORWARD : angle >= 135 ? Motion.BACK
                : wrap(degrees) > 0 ? Motion.LEFT : Motion.RIGHT;
        double center = switch (previous) {
            case FORWARD -> 0;
            case BACK -> 180;
            case LEFT -> 90;
            case RIGHT -> -90;
            default -> Double.NaN;
        };
        return Math.abs(wrap(degrees - center)) <= 55 ? previous : nearest;
    }

    private static double wrap(double degrees) {
        double value = degrees % 360;
        if (value > 180) {
            return value - 360;
        }
        return value <= -180 ? value + 360 : value;
    }
}
