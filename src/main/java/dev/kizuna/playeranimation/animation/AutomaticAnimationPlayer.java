package dev.kizuna.playeranimation.animation;

import java.util.Set;

/** 自动层保持底层时钟，只在状态变化时交叉淡入；动作按宿主进度取样。 */
public final class AutomaticAnimationPlayer {
    /** 换步态走接力：从上一种步态的姿势过渡，不从两段之间露出没套动画的原版站姿。 */
    private static final String BASE_LANE = "base";
    private static final float FULL_RATE = 1;
    private static final float MAXIMUM_RATE = 4;
    /** 由原版挥手驱动的动作：功法出手也会带出一次挥手，被式的剪辑盖住的那一下不画。 */
    private static final Set<String> SWINGS = Set.of("attack_main", "attack_off");
    private final AnimationPlayer playback = new AnimationPlayer();
    private String baseId = "";
    private String actionId = "";

    /** above 是盖在自动层上面的显式动作层，没有时为 null；自动层的挥手按它判断要不要画。 */
    public void update(AnimationEntry base, AnimationEntry action, float progress,
                       AnimationPlayer.Handedness hand, double now, AnimationPlayer above) {
        update(new Base(base, null), action, progress, hand, now, above);
    }

    /** 底层剪辑和它的倍率；rate 为 null 是原速，换剪辑从头播。 */
    public record Base(AnimationEntry entry, Float rate) {
        public Base {
            if (rate != null && !validRate(rate)) {
                throw new IllegalArgumentException("底层倍率必须在 (0," + MAXIMUM_RATE + "]：" + rate);
            }
        }
    }

    public static boolean validRate(float rate) {
        return Float.isFinite(rate) && rate > 0 && rate <= MAXIMUM_RATE;
    }

    public void update(Base layer, AnimationEntry action, float progress,
                       AnimationPlayer.Handedness hand, double now, AnimationPlayer above) {
        AnimationEntry base = layer.entry();
        // 移动与动作共用 PA 的混合规则，相同状态每 tick 更新不会重启底层。
        String nextBase = base.id();
        if (!baseId.equals(nextBase)) {
            // 写了倍率的是步态：左右脚此刻走到哪儿，换过去接着走到哪儿。
            double start = layer.rate() == null ? now
                    : now - playback.lanePhase(BASE_LANE, now) * base.clip().duration();
            var request = new AnimationPlayer.PlaybackRequest(start, hand, null, AnimationClip.Loop.REPEAT, FULL_RATE,
                    BASE_LANE);
            playback.play(base, now, request);
            baseId = nextBase;
        }
        playback.laneRate(BASE_LANE, now, layer.rate() == null ? FULL_RATE : layer.rate());
        String nextAction = "";
        if (action != null) {
            nextAction = action.id();
        }
        if (!actionId.equals(nextAction)) {
            playback.endSwing(actionId, now);
            actionId = nextAction;
        }
        if (action == null) {
            return;
        }
        boolean leftHanded = hand == AnimationPlayer.Handedness.LEFT;
        if (SWINGS.contains(nextAction)) {
            playback.scrubSwing(action, now, progress, leftHanded, above);
        } else {
            playback.scrub(action, now, progress, leftHanded);
        }
    }

    public AnimationPlayer playback() {
        return playback;
    }
}
