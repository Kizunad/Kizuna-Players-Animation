package dev.kizuna.playeranimation.client;

import dev.kizuna.playeranimation.animation.AnimationEntry;
import dev.kizuna.playeranimation.animation.AnimationPlayer;
import dev.kizuna.playeranimation.model.BoneId;
import dev.kizuna.playeranimation.model.Skeleton;
import dev.kizuna.playeranimation.model.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 索引 fpv_offset：全身第一人称里把两臂（连同手里的东西）、两腿平移进画面（docs/asset-contract.md）。
 * 平视时给足，低头看身子时退回原位，免得看见四肢离开躯干。纯矩阵数学，不读 Minecraft 状态。
 */
final class FirstPersonReach {
    /** 视线俯仰（度，正值低头）：到 FULL_PITCH 为止给足，过 NO_PITCH 不再挪。 */
    private static final float FULL_PITCH = 15;
    private static final float NO_PITCH = 45;

    /** 两臂、手里的东西（相对手）、两腿各自的位移，模型空间像素；rightTurn、leftTurn 是画面里右臂、左臂先绕肩点转的度数（往前抬、往中线收）。 */
    record Offsets(Vec3 arms, Vec3 rightTurn, Vec3 leftTurn, Vec3 items, Vec3 legs) {
        static final Offsets NONE = new Offsets(Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, Vec3.ZERO);
    }

    private FirstPersonReach() { }

    /** 从低层到高层按播放权重叠：上层接管了四肢又没写 fpv_offset，就跟着回到原位。 */
    static Offsets offsets(AnimationPlayer animation, double now) {
        Vec3 arms = Vec3.ZERO;
        Vec3 rightTurn = Vec3.ZERO;
        Vec3 leftTurn = Vec3.ZERO;
        Vec3 items = Vec3.ZERO;
        Vec3 legs = Vec3.ZERO;
        for (AnimationPlayer.ActivePlayback active : animation.active(now)) {
            AnimationEntry entry = active.entry();
            Vec3 toArms = Vec3.ZERO;
            Vec3 toRight = Vec3.ZERO;
            Vec3 toLeft = Vec3.ZERO;
            Vec3 toItems = Vec3.ZERO;
            Vec3 toLegs = Vec3.ZERO;
            if (entry.firstPersonOffset() != null) {
                toArms = model(entry.firstPersonOffset().arms(active.time()), active.mirrored());
                // 镜像播放时剪辑的右臂画在左边。
                Vec3 right = entry.firstPersonOffset().rightArmTurn(active.time());
                Vec3 left = entry.firstPersonOffset().leftArmTurn(active.time());
                toRight = active.mirrored() ? left : right;
                toLeft = active.mirrored() ? right : left;
                toItems = model(entry.firstPersonOffset().items(active.time()), active.mirrored());
                toLegs = model(entry.firstPersonOffset().legs(active.time()), active.mirrored());
            }
            if (entry.mask().includes(BoneId.R_UPPER_ARM) && entry.mask().includes(BoneId.L_UPPER_ARM)) {
                arms = arms.lerp(toArms, active.weight());
                rightTurn = rightTurn.lerp(toRight, active.weight());
                leftTurn = leftTurn.lerp(toLeft, active.weight());
                items = items.lerp(toItems, active.weight());
            }
            if (entry.mask().includes(BoneId.R_THIGH)) {
                legs = legs.lerp(toLegs, active.weight());
            }
        }
        return new Offsets(arms, rightTurn, leftTurn, items, legs);
    }

    private static Vec3 model(Vec3 raw, boolean mirrored) {
        // 和骨骼位移关键帧同一约定：Blockbench X 反号，左撇子镜像时不反。
        return new Vec3(mirrored ? raw.x() : -raw.x(), raw.y(), raw.z());
    }

    /** 视线俯仰对应的比例：平视 1，低头过 NO_PITCH 为 0，中间 smoothstep。 */
    static float pitchScale(float viewPitch) {
        float linear = Math.clamp((NO_PITCH - viewPitch) / (NO_PITCH - FULL_PITCH), 0f, 1f);
        return linear * linear * (3 - 2 * linear);
    }

    static void apply(Skeleton skeleton, Matrix4f[] matrices, Offsets offsets, float viewPitch) {
        float scale = pitchScale(viewPitch);
        if (scale == 0 || offsets.equals(Offsets.NONE)) {
            return;
        }
        Matrix4f right = shoulderTurn(skeleton, matrices, BoneId.R_UPPER_ARM, offsets.rightTurn(), scale);
        Matrix4f left = shoulderTurn(skeleton, matrices, BoneId.L_UPPER_ARM, offsets.leftTurn(), scale);
        for (BoneId bone : BoneId.ALL) {
            // 挂点也算手臂：手里的东西跟着手走。
            if (bone.arm()) {
                matrices[bone.ordinal()].mulLocal(bone.skinPart().startsWith("r_") ? right : left);
                shift(matrices[bone.ordinal()], offsets.arms(), scale);
                if (bone.socket()) {
                    shift(matrices[bone.ordinal()], offsets.items(), scale);
                }
            } else if (bone.skinPart().endsWith("leg")) {
                shift(matrices[bone.ordinal()], offsets.legs(), scale);
            }
        }
    }

    /** 整条手臂绕肩点当前位置的转动：先往前抬，再往中线收，轴都按身体的左右、上下。 */
    private static Matrix4f shoulderTurn(Skeleton skeleton, Matrix4f[] matrices, BoneId upperArm, Vec3 turn,
                                         float scale) {
        if (turn.equals(Vec3.ZERO)) {
            return new Matrix4f();
        }
        Vec3 pivot = skeleton.bone(upperArm).pivot();
        Vector3f shoulder = matrices[upperArm.ordinal()]
                .transformPosition(pivot.x(), pivot.y(), pivot.z(), new Vector3f());
        // 模型空间 Y 向上、−Z 朝前：绕 X 正转是垂臂往前抬；左右臂往中线收的方向相反。
        return new Matrix4f().translate(shoulder)
                .rotateY((float) Math.toRadians(Math.signum(pivot.x()) * turn.y() * scale))
                .rotateX((float) Math.toRadians(turn.x() * scale))
                .translate(-shoulder.x, -shoulder.y, -shoulder.z);
    }

    private static void shift(Matrix4f matrix, Vec3 offset, float scale) {
        // 左乘平移：不管骨头自己朝哪，都按身体的前后上下挪。
        matrix.translateLocal(offset.x() * scale, offset.y() * scale, offset.z() * scale);
    }
}
