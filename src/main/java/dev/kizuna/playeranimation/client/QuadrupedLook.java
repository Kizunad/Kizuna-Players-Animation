package dev.kizuna.playeranimation.client;

import dev.kizuna.playeranimation.model.BeastBoneId;
import dev.kizuna.playeranimation.model.Joint;
import dev.kizuna.playeranimation.model.Pose;
import dev.kizuna.playeranimation.model.QuadBoneId;
import dev.kizuna.playeranimation.model.RigLayout;
import dev.kizuna.playeranimation.model.Vec3;

/** 四足生物的自动底层上叠加视线：颈转一部分、头转剩下的。显式动作叠在它上面，出招时由剪辑管头。 */
final class QuadrupedLook {
    private static final float NECK_SHARE = 0.4f;

    private QuadrupedLook() { }

    /** 角度是渲染状态里的：头相对身体的偏转、俯仰，单位度；符号和原版模型部件一致。没有头颈的骨架不动。 */
    static void apply(Pose[] pose, RigLayout rig, float yaw, float pitch) {
        if (rig == RigLayout.QUADRUPED) {
            turn(pose, QuadBoneId.NECK, yaw * NECK_SHARE, pitch * NECK_SHARE);
            turn(pose, QuadBoneId.HEAD, yaw * (1 - NECK_SHARE), pitch * (1 - NECK_SHARE));
        } else if (rig == RigLayout.BEAST) {
            turn(pose, BeastBoneId.NECK, yaw * NECK_SHARE, pitch * NECK_SHARE);
            turn(pose, BeastBoneId.HEAD, yaw * (1 - NECK_SHARE), pitch * (1 - NECK_SHARE));
        }
    }

    private static void turn(Pose[] pose, Joint bone, float yaw, float pitch) {
        Pose before = pose[bone.index()];
        Vec3 angle = before.rotation();
        // 姿势里的俯仰和原版部件反号，见 MobAnimationRenderer.setRotation。
        pose[bone.index()] = new Pose(before.position(), new Vec3(angle.x() - pitch, angle.y() + yaw, angle.z()));
    }
}
