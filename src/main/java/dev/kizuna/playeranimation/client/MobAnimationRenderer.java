package dev.kizuna.playeranimation.client;

import dev.kizuna.playeranimation.animation.AnimationPlayer;
import dev.kizuna.playeranimation.model.BoneId;
import dev.kizuna.playeranimation.model.Joint;
import dev.kizuna.playeranimation.model.Pose;
import dev.kizuna.playeranimation.model.QuadBoneId;
import dev.kizuna.playeranimation.model.Rig;
import dev.kizuna.playeranimation.model.RigLayout;
import dev.kizuna.playeranimation.model.SkinnedMesh;
import dev.kizuna.playeranimation.model.Vec3;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.animal.golem.CopperGolemModel;
import net.minecraft.client.model.animal.golem.IronGolemModel;
import net.minecraft.client.model.monster.ravager.RavagerModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.monster.illager.IllagerModel;
import net.minecraft.client.model.npc.VillagerModel;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

/** 使用 PA 24 骨蒙皮网格替换已注册生物的本体绘制。 */
public final class MobAnimationRenderer {
    private static final float RADIANS_PER_DEGREE = (float) (Math.PI / 180);
    private static final float CROSSED_SHOULDER_DEGREES = -43;
    private static final float CROSSED_ELBOW_DEGREES = -90;

    private MobAnimationRenderer() { }

    public static EntityFrame extract(LivingEntity entity, LivingEntityRenderState state, EntityModel<?> vanilla,
                                      float tickDelta) {
        // 所有幼年生物都有独立模型层级和缩放；必须按当前帧年龄保留原版绘制。
        if (state.isBaby) {
            return null;
        }
        MobAnimationRegistry.Model model = MobAnimationRegistry.model(entity);
        if (model == null) {
            return null;
        }
        PlayerAssets.Model body = model.body();
        Pose[] sampled = model.rig() == RigLayout.HUMANOID
                ? samplePose(entity, state, vanilla, tickDelta, body)
                : sampleOtherRig(entity, state, vanilla, tickDelta, body);
        if (sampled == null) {
            return null;
        }
        Matrix4f[] matrices = Rig.matrices(body.skeleton(), sampled);
        PlayerMeshRenderer.Frame pose = new PlayerMeshRenderer.Frame(body, matrices);
        if (model.rig() != RigLayout.HUMANOID) {
            // 非人形骨架（四足）只画本体：没有手、盔甲和挥砍拖尾。
            return EntityFrame.mob(pose, new EntityFrame.MobParts(model.overlay(), List.of(), null));
        }
        HumanoidRenderState armor = null;
        if (!(vanilla instanceof HumanoidModel<?>)) {
            armor = armorState(entity, state, tickDelta);
        }
        EntityFrame frame = EntityFrame.mob(pose, new EntityFrame.MobParts(model.overlay(),
                items(entity, pose, state), armor));
        if (armor != null) {
            armor.setData(EntityFrame.KEY, frame);
        }
        boolean mainRight = entity.getMainArm() == HumanoidArm.RIGHT;
        boolean mainItem = !entity.getMainHandItem().isEmpty();
        boolean offItem = !entity.getOffhandItem().isEmpty();
        frame.trails(SwingTrails.observe(entity, PlayerAnimationClient.PLAYBACK.entity(entity.getId()),
                PlayerPlayback.now(tickDelta), pose, mainRight ? mainItem : offItem, mainRight ? offItem : mainItem));
        return frame;
    }

    private static Pose[] samplePose(LivingEntity entity, LivingEntityRenderState state, EntityModel<?> vanilla,
                                     float tickDelta, PlayerAssets.Model body) {
        // 自动层完全替代原版姿态；显式动作最后混合，结束后回到持续推进的移动层。
        int entityId = entity.getId();
        AnimationPlayer animation = PlayerAnimationClient.PLAYBACK.entity(entityId);
        AnimationPlayer automatic = PlayerAnimationClient.PLAYBACK.automaticEntity(entityId);
        if (animation == null && automatic == null) {
            return null;
        }
        double now = PlayerPlayback.now(tickDelta);
        boolean crouching = entity.isCrouching();
        Pose[] base;
        if (automatic == null) {
            // 底层取原版本帧姿态；提交阶段原版还会再套一次，不影响原版自己的绘制。
            setupAnim(vanilla, state);
            base = basePose(vanilla);
        } else {
            if (state instanceof ArmedEntityRenderState armed) {
                SpearPoses.update(automatic, animation, armed, now);
            }
            base = automatic.sample(Rig.zeroPose(), now, false /* firstPerson */, crouching);
            if (state instanceof ArmedEntityRenderState armed) {
                SpearPoses.applyPitch(base, automatic, armed, now);
            }
        }
        if (animation == null) {
            return base;
        }
        Pose[] sampled = animation.sample(base, now, false /* firstPerson */, crouching);
        // 生物显式功法复用玩家索引中的瞄准时段，物品与双臂保持同一剪辑时间。
        AimCompensation.Weights aim = AimCompensation.weights(animation, now);
        AimCompensation.apply(sampled, body.skeleton(), aim.pitch(), entity.getViewXRot(tickDelta));
        return sampled;
    }

    private static Pose[] sampleOtherRig(LivingEntity entity, LivingEntityRenderState state, EntityModel<?> vanilla,
                                         float tickDelta, PlayerAssets.Model body) {
        RigLayout rig = body.skeleton().layout();
        // 非人形骨架：自动层或原版本帧姿态打底，显式动作叠在上面；没有瞄准补偿和矛姿。
        int entityId = entity.getId();
        AnimationPlayer animation = PlayerAnimationClient.PLAYBACK.entity(entityId);
        AnimationPlayer automatic = PlayerAnimationClient.PLAYBACK.automaticEntity(entityId);
        if (animation == null && automatic == null) {
            return null;
        }
        double now = PlayerPlayback.now(tickDelta);
        Pose[] base;
        if (automatic != null) {
            base = automatic.sample(Rig.zeroPose(rig), now, false /* firstPerson */);
            QuadrupedLook.apply(base, rig, state.yRot, state.xRot);
            SerpentTrail.apply(base, rig, body.skeleton(), entity, state, now);
        } else {
            setupAnim(vanilla, state);
            base = quadrupedBasePose(vanilla, rig);
        }
        if (animation == null) {
            return base;
        }
        return animation.sample(base, now, false /* firstPerson */);
    }

    @SuppressWarnings("unchecked")
    private static void setupAnim(EntityModel<?> vanilla, LivingEntityRenderState state) {
        // 渲染器的模型总是接受自己创建的状态类型。
        ((EntityModel<LivingEntityRenderState>) vanilla).setupAnim(state);
    }

    private static List<EntityFrame.HeldItem> items(LivingEntity entity, PlayerMeshRenderer.Frame pose,
                                                   LivingEntityRenderState state) {
        // 原版会按举斧、交叉臂等状态跳过持物，这里始终从同帧 PA 手骨绘制双手。
        List<EntityFrame.HeldItem> items = new ArrayList<>();
        for (HumanoidArm arm : HumanoidArm.values()) {
            EntityFrame.HeldItem item = item(entity, arm, pose, state);
            if (item != null) {
                items.add(item);
            }
        }
        return List.copyOf(items);
    }

    private static EntityFrame.HeldItem item(LivingEntity entity, HumanoidArm arm, PlayerMeshRenderer.Frame pose,
                                             LivingEntityRenderState state) {
        // 左右手保持原版物品展示模式，具体位置由独立 item 骨提供。
        ItemStack stack = entity.getMainHandItem();
        if (arm != entity.getMainArm()) {
            stack = entity.getOffhandItem();
        }
        if (stack.isEmpty()) {
            return null;
        }
        ItemStackRenderState item = new ItemStackRenderState();
        Minecraft.getInstance().getItemModelResolver().updateForLiving(item, stack,
                PlayerMeshRenderer.displayContext(arm), entity);
        BoneId socket = arm == HumanoidArm.RIGHT ? BoneId.R_ITEM : BoneId.L_ITEM;
        Matrix4f transform = Rig.itemTransform(pose.model().skeleton(), pose.matrices(), socket);
        if (state instanceof ArmedEntityRenderState armed) {
            Matrix4f itemTransform = SpearItemTransforms.apply(transform, armed, arm, spearSource(entity, arm));
            return new EntityFrame.HeldItem(item, itemTransform);
        }
        return new EntityFrame.HeldItem(item, transform);
    }

    private static SpearItemTransforms.PoseSource spearSource(LivingEntity entity, HumanoidArm arm) {
        // 自动矛动作与服务端显式矛动作任一接管该手，都由剪辑给出持物姿态。
        var playback = PlayerAnimationClient.PLAYBACK;
        double now = PlayerPlayback.now(0);
        HumanoidArm mainArm = entity.getMainArm();
        var automatic = SpearItemTransforms.source(playback.automaticEntity(entity.getId()), arm, mainArm, now);
        if (automatic == SpearItemTransforms.PoseSource.CLIP) {
            return automatic;
        }
        return SpearItemTransforms.source(playback.entity(entity.getId()), arm, mainArm, now);
    }

    private static HumanoidRenderState armorState(LivingEntity entity, LivingEntityRenderState state,
                                                  float tickDelta) {
        // 非人形原版模型没有盔甲层，按人形状态补一份，材质与纹饰仍由原版盔甲层选择。
        ItemModelResolver resolver = Minecraft.getInstance().getItemModelResolver();
        HumanoidRenderState armor = new HumanoidRenderState();
        HumanoidMobRenderer.extractHumanoidRenderState(entity, armor, tickDelta, resolver);
        armor.entityType = state.entityType;
        armor.isBaby = state.isBaby;
        armor.lightCoords = state.lightCoords;
        armor.outlineColor = state.outlineColor;
        return armor;
    }

    public static boolean visible(Model<?> model, SkinnedMesh.Surface surface) {
        String path = surface.part();
        if (model instanceof VillagerModel villager) {
            return visible(villager.root(), path);
        }
        if (model instanceof IllagerModel<?> illager) {
            // 播放时双臂由独立骨驱动，不受原版交叉臂模式的隐藏开关限制。
            if (path.endsWith("_arm")) {
                return true;
            }
            return visible(illager.root(), path);
        }
        if (model instanceof HumanoidModel<?> biped) {
            return visible(biped, path);
        }
        return true;
    }

    static boolean visible(HumanoidModel<?> biped, String path) {
        String[] children = path.split("/");
        // 26.2 的 hat 挂在 head 下，头部隐藏时帽层一并隐藏。
        if (children[0].equals("hat") && (!biped.head.visible || biped.head.skipDraw)) {
            return false;
        }
        ModelPart part = switch (children[0]) {
            case "head" -> biped.head;
            case "hat" -> biped.hat;
            case "body", "jacket" -> biped.body;
            case "right_arm", "right_sleeve" -> biped.rightArm;
            case "left_arm", "left_sleeve" -> biped.leftArm;
            case "right_leg", "right_pants" -> biped.rightLeg;
            case "left_leg", "left_pants" -> biped.leftLeg;
            default -> null;
        };
        if (part != null) {
            // 子部件必须继承祖先显隐，例如猪灵耳朵与僵尸村民帽沿。
            for (int i = 1; i < children.length; i++) {
                if (!part.visible || part.skipDraw) {
                    return false;
                }
                // 几何借给别的实体时原版模型可能没有这一节（猪灵耳朵绑到僵尸上）：没有原版开关可跟，按已走到的祖先算。
                if (!part.hasChild(children[i])) {
                    return true;
                }
                part = part.getChild(children[i]);
            }
            return part.visible && !part.skipDraw;
        }
        return true;
    }

    static boolean visible(ModelPart root, String path) {
        ModelPart part = root;
        // 没写 part 的方块不对应原版节点，只跟整只实体的显隐。
        if (path.isEmpty()) {
            return part.visible && !part.skipDraw;
        }
        for (String name : path.split("/")) {
            if (!part.visible || part.skipDraw) {
                return false;
            }
            // 村民动画展开的手臂来自 arms 的纹理，没有原版独立节点。
            if (name.endsWith("_arm")) {
                return true;
            }
            // 原版模型没有这一节（别的实体的几何绑到这里）：没有原版开关可跟，按已走到的祖先算，不在渲染线程抛异常。
            if (!part.hasChild(name)) {
                return true;
            }
            part = part.getChild(name);
        }
        return part.visible && !part.skipDraw;
    }

    private static Pose[] basePose(EntityModel<?> model) {
        Pose[] pose = Rig.zeroPose();
        if (model instanceof HumanoidModel<?> biped) {
            setRotation(pose, BoneId.CHEST, biped.body);
            setRotation(pose, BoneId.HEAD, biped.head);
            setRotation(pose, BoneId.R_UPPER_ARM, biped.rightArm);
            setRotation(pose, BoneId.L_UPPER_ARM, biped.leftArm);
            setRotation(pose, BoneId.R_THIGH, biped.rightLeg);
            setRotation(pose, BoneId.L_THIGH, biped.leftLeg);
            return pose;
        }
        if (model instanceof VillagerModel villager) {
            ModelPartAccess parts = ModelPartAccess.villager(villager);
            setRotation(pose, BoneId.CHEST, parts.body());
            setRotation(pose, BoneId.HEAD, parts.head());
            setRotation(pose, BoneId.R_THIGH, parts.rightLeg());
            setRotation(pose, BoneId.L_THIGH, parts.leftLeg());
            crossArms(pose);
            return pose;
        }
        if (model instanceof IronGolemModel golem) {
            // 原版铁傀儡不分段：整条胳膊的转角给上臂，腿给大腿。
            ModelPart root = golem.root();
            setRotation(pose, BoneId.HEAD, root.getChild("head"));
            setRotation(pose, BoneId.R_UPPER_ARM, root.getChild("right_arm"));
            setRotation(pose, BoneId.L_UPPER_ARM, root.getChild("left_arm"));
            setRotation(pose, BoneId.R_THIGH, root.getChild("right_leg"));
            setRotation(pose, BoneId.L_THIGH, root.getChild("left_leg"));
            return pose;
        }
        if (model instanceof CopperGolemModel golem) {
            // 原版铜傀儡的头、两臂挂在 body 下；body 的转角给胸，臂、腿同铁傀儡给上臂、大腿。
            ModelPart root = golem.root();
            ModelPart body = root.getChild("body");
            setRotation(pose, BoneId.CHEST, body);
            setRotation(pose, BoneId.HEAD, body.getChild("head"));
            setRotation(pose, BoneId.R_UPPER_ARM, body.getChild("right_arm"));
            setRotation(pose, BoneId.L_UPPER_ARM, body.getChild("left_arm"));
            setRotation(pose, BoneId.R_THIGH, root.getChild("right_leg"));
            setRotation(pose, BoneId.L_THIGH, root.getChild("left_leg"));
            return pose;
        }
        if (model instanceof IllagerModel<?> illager) {
            ModelPartAccess parts = ModelPartAccess.illager(illager);
            setRotation(pose, BoneId.CHEST, parts.body());
            setRotation(pose, BoneId.HEAD, parts.head());
            setRotation(pose, BoneId.R_UPPER_ARM, parts.rightArm());
            setRotation(pose, BoneId.L_UPPER_ARM, parts.leftArm());
            setRotation(pose, BoneId.R_THIGH, parts.rightLeg());
            setRotation(pose, BoneId.L_THIGH, parts.leftLeg());
        }
        return pose;
    }

    private static Pose[] quadrupedBasePose(EntityModel<?> model, RigLayout rig) {
        Pose[] pose = Rig.zeroPose(rig);
        if (rig == RigLayout.QUADRUPED && model instanceof RavagerModel ravager) {
            // 原版劫掠兽：颈、头、嘴各一块，腿不分段，整条腿的转角给上段。几何的枢轴照原版部件原点放，转角一一对上。
            ModelPart root = ravager.root();
            ModelPart neck = root.getChild("neck");
            ModelPart head = neck.getChild("head");
            setRotation(pose, QuadBoneId.NECK, neck);
            setRotation(pose, QuadBoneId.HEAD, head);
            setRotation(pose, QuadBoneId.JAW, head.getChild("mouth"));
            setRotation(pose, QuadBoneId.R_FORE_UPPER, root.getChild("right_front_leg"));
            setRotation(pose, QuadBoneId.L_FORE_UPPER, root.getChild("left_front_leg"));
            setRotation(pose, QuadBoneId.R_HIND_UPPER, root.getChild("right_hind_leg"));
            setRotation(pose, QuadBoneId.L_HIND_UPPER, root.getChild("left_hind_leg"));
        }
        return pose;
    }

    private static void crossArms(Pose[] pose) {
        // 原版交叉臂由横向前臂连接，展开几何以双肘弯曲提供动画的底层姿态。
        Vec3 shoulder = new Vec3(CROSSED_SHOULDER_DEGREES, 0, 0);
        pose[BoneId.R_UPPER_ARM.ordinal()] = new Pose(Vec3.ZERO, shoulder);
        pose[BoneId.L_UPPER_ARM.ordinal()] = new Pose(Vec3.ZERO, shoulder);
        pose[BoneId.R_FOREARM.ordinal()] = new Pose(Vec3.ZERO, new Vec3(0, 0, CROSSED_ELBOW_DEGREES));
        pose[BoneId.L_FOREARM.ordinal()] = new Pose(Vec3.ZERO, new Vec3(0, 0, -CROSSED_ELBOW_DEGREES));
    }

    private static void setRotation(Pose[] pose, Joint bone, ModelPart part) {
        if (part == null) {
            return;
        }
        pose[bone.index()] = new Pose(Vec3.ZERO,
                new Vec3(-part.xRot / RADIANS_PER_DEGREE, part.yRot / RADIANS_PER_DEGREE,
                        -part.zRot / RADIANS_PER_DEGREE));
    }

    private record ModelPartAccess(ModelPart body,
                                   ModelPart head,
                                   ModelPart rightArm,
                                   ModelPart leftArm,
                                   ModelPart rightLeg,
                                   ModelPart leftLeg) {
        static ModelPartAccess villager(VillagerModel model) {
            ModelPart root = model.root();
            return new ModelPartAccess(root.getChild("body"), root.getChild("head"), null, null,
                    root.getChild("right_leg"), root.getChild("left_leg"));
        }

        static ModelPartAccess illager(IllagerModel<?> model) {
            ModelPart root = model.root();
            return new ModelPartAccess(root.getChild("body"), root.getChild("head"), root.getChild("right_arm"),
                    root.getChild("left_arm"), root.getChild("right_leg"), root.getChild("left_leg"));
        }
    }
}
