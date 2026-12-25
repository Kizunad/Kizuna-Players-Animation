package dev.kizuna.playeranimation.client;

import dev.kizuna.playeranimation.model.Pose;
import dev.kizuna.playeranimation.model.RigLayout;
import dev.kizuna.playeranimation.model.SerpentBoneId;
import dev.kizuna.playeranimation.model.Skeleton;
import dev.kizuna.playeranimation.model.Vec3;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * 蛇拐弯：锚后面的每一节朝向锚走到那儿时的朝向，身子就沿走过的路弯；锚前面的几节分着转向头看的方向。
 * 叠在自动底层上。停下来以后慢慢让回剪辑自己的姿势，盘身、歇着都不受影响。只在渲染线程用。
 */
final class SerpentTrail {
    private static final SerpentBoneId[] BEHIND = {SerpentBoneId.S08, SerpentBoneId.S09, SerpentBoneId.S10,
        SerpentBoneId.S11, SerpentBoneId.S12, SerpentBoneId.S13, SerpentBoneId.S14, SerpentBoneId.S15,
        SerpentBoneId.S16, SerpentBoneId.S17, SerpentBoneId.S18};
    private static final SerpentBoneId[] AHEAD = {SerpentBoneId.S05, SerpentBoneId.S04, SerpentBoneId.S03,
        SerpentBoneId.HEAD};
    private static final Map<LivingEntity, SerpentTrail> TRAILS = new WeakHashMap<>();
    private static final double PIXELS_PER_BLOCK = 16;
    /** 路上每隔这么远记一个朝向，格。 */
    private static final double SPACING = 0.05;
    /** 最长的蛇身后不到三格。 */
    private static final double LONGEST = 4;
    /** 一帧里挪这么远就是传送，从头记。 */
    private static final double TELEPORT = 2;
    /** 相邻两节最多折这么多度。 */
    private static final float SHARPEST = 35;
    private static final double EASE_SECONDS = 0.35;
    private static final double STILL_SECONDS = 0.2;

    private record Step(double along, float yaw) { }

    /** 从新到旧；头一个是此刻。 */
    private final ArrayDeque<Step> steps = new ArrayDeque<>();
    private double x;
    private double z;
    private double time;
    private double movedAt;
    private float weight;

    static void apply(Pose[] pose, RigLayout rig, Skeleton skeleton, LivingEntity entity,
                      LivingEntityRenderState state, double now) {
        if (rig != RigLayout.SERPENT) {
            return;
        }
        var trail = TRAILS.computeIfAbsent(entity, key -> new SerpentTrail());
        trail.step(state.x, state.z, state.bodyRot, now);
        double anchor = pivot(skeleton, SerpentBoneId.S07);
        float before = 0;
        for (SerpentBoneId bone : BEHIND) {
            float turned = trail.turned(Math.abs(pivot(skeleton, bone) - anchor) / PIXELS_PER_BLOCK * state.scale);
            float bend = Mth.clamp(turned - before, -SHARPEST, SHARPEST);
            before += bend;
            yaw(pose, bone, bend * trail.weight);
        }
        for (SerpentBoneId bone : AHEAD) {
            yaw(pose, bone, state.yRot / AHEAD.length);
        }
    }

    /** 走到这一帧：记下位置和朝向，算这会儿该弯几成。 */
    void step(double nextX, double nextZ, float yaw, double now) {
        double moved = Math.hypot(nextX - x, nextZ - z);
        if (steps.isEmpty() || moved > TELEPORT || now < time) {
            steps.clear();
            steps.addFirst(new Step(0, yaw));
            weight = 0;
            movedAt = now - 2 * STILL_SECONDS;
            moved = 0;
        } else {
            Step last = steps.getFirst();
            // 角度接着上一次的写，转过正后方也不跳。
            float continued = last.yaw() + Mth.wrapDegrees(yaw - last.yaw());
            if (moved > 1e-4) {
                movedAt = now;
            }
            Step next = new Step(last.along() + moved, continued);
            steps.removeFirst();
            if (steps.isEmpty() || next.along() - steps.getFirst().along() >= SPACING) {
                steps.addFirst(next);
            }
            steps.addFirst(next);
            while (steps.size() > 2 && next.along() - steps.getLast().along() > LONGEST) {
                steps.removeLast();
            }
        }
        float target = now - movedAt < STILL_SECONDS ? 1 : 0;
        float share = (float) Math.min(1, Math.max(0, now - time) / EASE_SECONDS);
        weight = moved > TELEPORT ? 0 : Mth.clamp(weight + Math.signum(target - weight) * share, 0, 1);
        x = nextX;
        z = nextZ;
        time = now;
    }

    /** 走到此刻往回 distance 格的地方时，朝向比现在差多少度；没走过那么远就用最早那次。 */
    float turned(double distance) {
        Step current = steps.getFirst();
        Step newer = current;
        for (Step older : steps) {
            double behind = current.along() - older.along();
            if (behind >= distance) {
                double gap = newer.along() - older.along();
                double share = gap <= 0 ? 1 : (distance - (current.along() - newer.along())) / gap;
                return (float) (newer.yaw() + (older.yaw() - newer.yaw()) * share) - current.yaw();
            }
            newer = older;
        }
        return newer.yaw() - current.yaw();
    }

    float weight() {
        return weight;
    }

    private static double pivot(Skeleton skeleton, SerpentBoneId bone) {
        return skeleton.bone(bone).pivot().z();
    }

    private static void yaw(Pose[] pose, SerpentBoneId bone, float degrees) {
        Pose before = pose[bone.index()];
        Vec3 angle = before.rotation();
        pose[bone.index()] = new Pose(before.position(), new Vec3(angle.x(), angle.y() + degrees, angle.z()));
    }
}
