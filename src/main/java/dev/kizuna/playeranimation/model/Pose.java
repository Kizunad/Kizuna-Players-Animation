package dev.kizuna.playeranimation.model;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public record Pose(Vec3 position, Vec3 rotation) {
    public static final Pose ZERO = new Pose(Vec3.ZERO, Vec3.ZERO);

    public Pose blend(Pose other, float amount) {
        // 分层淡入淡出只混合当前通道值，不改变动画本身的播放速度。
        return new Pose(position.lerp(other.position, amount), rotation.lerp(other.rotation, amount));
    }

    /**
     * 从这个姿势转到 other：位置线性走，旋转走最短的弧。两段剪辑里同一个姿势的欧拉角可能差半圈、整圈的等价写法，
     * 逐角线性插会绕远路甩一圈，接两段剪辑时用这个。
     */
    public Pose turn(Pose other, float amount) {
        if (amount <= 0) {
            return this;
        }
        if (amount >= 1) {
            return other;
        }
        Vector3f angles = quaternion(rotation).slerp(quaternion(other.rotation), amount)
                .getEulerAnglesZYX(new Vector3f());
        return new Pose(position.lerp(other.position, amount), new Vec3((float) Math.toDegrees(angles.x),
                (float) Math.toDegrees(angles.y), (float) Math.toDegrees(angles.z)));
    }

    private static Quaternionf quaternion(Vec3 degrees) {
        // 次序和 Rig 组骨骼矩阵时一致。
        return new Quaternionf().rotationZYX((float) Math.toRadians(degrees.z()), (float) Math.toRadians(degrees.y()),
                (float) Math.toRadians(degrees.x()));
    }

    /**
     * 上身换到另一副胯上时腰该转多少：{@code R(腰') = R(底下的胯)⁻¹ · R(自己的胯) · R(自己的腰)}，
     * 腰以上在模型空间里的朝向不变。三个参数和返回值都是度，次序同 Rig。
     */
    public static Vec3 overHips(Vec3 below, Vec3 own, Vec3 waist) {
        Quaternionf turned = quaternion(below).conjugate().mul(quaternion(own)).mul(quaternion(waist));
        return Rig.localPose(turned.get(new Matrix4f()), Vec3.ZERO).rotation();
    }

    public Pose mirrored() {
        // 沿 X 镜像的位置反 X；旋转是轴向量，反的是 Y/Z。
        return new Pose(new Vec3(-position.x(), position.y(), position.z()),
                new Vec3(rotation.x(), -rotation.y(), -rotation.z()));
    }
}
