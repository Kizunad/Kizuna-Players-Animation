package dev.kizuna.playeranimation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.kizuna.playeranimation.animation.AnimationClip;
import dev.kizuna.playeranimation.animation.AnimationEntry;
import dev.kizuna.playeranimation.animation.AnimationPlayer;
import dev.kizuna.playeranimation.model.BoneId;
import dev.kizuna.playeranimation.model.Rig;
import dev.kizuna.playeranimation.model.Skeleton;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * 分左右的治疗剪辑，手要真的落在伤的那一侧。动作门禁只管速度、穿模和重心，不查落点：
 * 敷眼药有一版伤在左眼，指尖却悬在脸前，正面看点在右眼上，门禁照样全过。
 * 只比「离哪侧近」不够（那一版按头的坐标算仍离左眼近一点），所以同时要求指尖贴到眼上。
 * 以后再做分左右、手要碰到某处的剪辑，在 {@link #CONTACTS} 里加一行。
 */
final class SidedContactTest {
    private static final Path ASSETS = Path.of("src/main/resources/assets/kizuna_players_animation");
    private static final String KEY_PREFIX = "animation.kizuna_players_animation.player.";
    /** 指尖离眼睛最多多远，单位是模型像素；一只眼宽两像素。 */
    private static final float TOUCH_PX = 1.5f;
    private static final float EYE_OFFSET_PX = 2;
    private static final float EYE_HEIGHT_PX = 27.5f;
    private static final float FACE_Z_PX = -4;

    /** 伤在哪边、哪只手去碰、哪几秒碰着。 */
    private record Contact(String clip, boolean leftInjured, boolean leftHand, double... times) { }

    private static final List<Contact> CONTACTS = List.of(
            new Contact("medical_eye_salve_left", true, false, 0.8, 1.3),
            new Contact("medical_eye_salve_right", false, true, 0.8, 1.3));

    @Test
    void theHandTouchesTheInjuredSide() throws Exception {
        List<String> misses = new ArrayList<>();
        for (Contact contact : CONTACTS) {
            misses.addAll(misses(contact));
        }
        assertTrue(misses.isEmpty(), String.join("\n", misses));
    }

    @Test
    void aClipForTheOtherSideIsNoticed() throws Exception {
        for (Contact contact : CONTACTS) {
            assertFalse(misses(new Contact(contact.clip, !contact.leftInjured, contact.leftHand, contact.times)).isEmpty(),
                    contact.clip + " 当成伤在另一侧也过了，这条检查没起作用");
        }
    }

    @Test
    void everyEyeSalveClipIsListed() throws Exception {
        Set<String> listed = new TreeSet<>();
        CONTACTS.forEach(contact -> listed.add(contact.clip));
        Set<String> shipped = new TreeSet<>();
        for (var element : index().getAsJsonArray("animations")) {
            String id = element.getAsJsonObject().get("id").getAsString();
            if (id.startsWith("medical_eye_salve")) {
                shipped.add(id);
            }
        }
        assertEquals(shipped, listed);
    }

    /** 取下治疗物：医疗仓按写死的秒数播，活动手的指尖在这一刻要碰着戴东西的那一处。 */
    private record TakeOff(String clip, float seconds, BoneId part, boolean leftHand, double time) { }

    /** 指尖离戴东西的那块方块最多多远；弯腰揭腿上的膏药时捏着边角，离腿面约一像素半。 */
    private static final float REACH_PX = 2;
    /** 摘眼罩时扶眼罩的那只手，指尖离眼睛最多多远。 */
    private static final float EYEPATCH_PX = 2.5f;

    private static final List<TakeOff> TAKE_OFFS = List.of(
            new TakeOff("medical_peel_plaster_arm", 1.6f, BoneId.L_FOREARM, false, 0.4),
            new TakeOff("medical_peel_plaster_arm_off", 1.6f, BoneId.R_FOREARM, true, 0.4),
            new TakeOff("medical_peel_plaster_leg", 1.7f, BoneId.L_THIGH, false, 0.45),
            new TakeOff("medical_peel_plaster_leg_off", 1.7f, BoneId.R_THIGH, true, 0.45),
            new TakeOff("medical_peel_plaster_torso", 1.6f, BoneId.CHEST, false, 0.5),
            new TakeOff("medical_untie_tourniquet_arm", 2.4f, BoneId.L_FOREARM, false, 0.35),
            new TakeOff("medical_untie_tourniquet_arm_off", 2.4f, BoneId.R_FOREARM, true, 0.35),
            new TakeOff("medical_untie_tourniquet_leg", 2.6f, BoneId.L_THIGH, false, 0.9),
            new TakeOff("medical_untie_tourniquet_leg_off", 2.6f, BoneId.R_THIGH, true, 0.55),
            new TakeOff("medical_sling_take_off_left", 2.4f, BoneId.L_FOREARM, false, 1.2),
            new TakeOff("medical_sling_take_off_right", 2.4f, BoneId.R_FOREARM, true, 1.2),
            // 左手扶着左眼的眼罩，右手到脑后解带；伤在右眼的反过来。
            new TakeOff("medical_eyepatch_doff", 1.6f, BoneId.HEAD, true, 0.6),
            new TakeOff("medical_eyepatch_doff_off", 1.6f, BoneId.HEAD, false, 0.6),
            new TakeOff("medical_blindfold_doff", 2, BoneId.HEAD, false, 0.7));

    @Test
    void theHandTakesTheRemedyOffWhereItIsWorn() throws Exception {
        List<String> misses = new ArrayList<>();
        for (TakeOff takeOff : TAKE_OFFS) {
            misses.addAll(misses(takeOff));
        }
        assertTrue(misses.isEmpty(), String.join("\n", misses));
    }

    @Test
    void takingItOffTheOtherSideIsNoticed() throws Exception {
        for (TakeOff takeOff : TAKE_OFFS) {
            BoneId other = otherSide(takeOff.part);
            if (other != takeOff.part) {
                assertFalse(misses(new TakeOff(takeOff.clip, takeOff.seconds, other, !takeOff.leftHand, takeOff.time))
                        .isEmpty(), takeOff.clip + " 当成戴在另一侧、换一只手也过了，这条检查没起作用");
            }
        }
    }

    @Test
    void everyTakeOffClipIsListedWithItsLength() throws Exception {
        Set<String> listed = new TreeSet<>();
        TAKE_OFFS.forEach(takeOff -> listed.add(takeOff.clip));
        Set<String> shipped = new TreeSet<>();
        for (var element : index().getAsJsonArray("animations")) {
            String id = element.getAsJsonObject().get("id").getAsString();
            if (id.startsWith("medical_peel_plaster_") || id.startsWith("medical_untie_tourniquet_")
                    || id.startsWith("medical_sling_take_off_") || id.startsWith("medical_") && id.contains("_doff")) {
                shipped.add(id);
            }
        }
        assertEquals(shipped, listed);
        for (TakeOff takeOff : TAKE_OFFS) {
            assertEquals(takeOff.seconds, entry(takeOff.clip).clip().duration(), 1.0e-3f, takeOff.clip);
        }
    }

    private static List<String> misses(TakeOff takeOff) throws Exception {
        List<String> misses = new ArrayList<>();
        for (boolean slim : new boolean[]{false, true}) {
            Skeleton skeleton = DeliveredRigTest.skeleton(slim);
            Matrix4f[] matrices = matrices(takeOff.clip, skeleton, takeOff.time);
            Vector3f tip = fingertip(skeleton, matrices, takeOff.leftHand);
            float reach;
            float limit;
            if (takeOff.clip.startsWith("medical_eyepatch")) {
                float left = Math.signum(skeleton.bone(BoneId.L_HAND).pivot().x());
                reach = tip.distance(eye(matrices, takeOff.leftHand ? left : -left));
                limit = EYEPATCH_PX;
            } else {
                reach = distance(skeleton, matrices, takeOff.part, tip);
                limit = REACH_PX;
            }
            if (reach > limit) {
                misses.add("%s（%s）%.2f 秒：指尖离 %s %.1f 像素（至多 %.1f）".formatted(takeOff.clip,
                        slim ? "细臂" : "经典", takeOff.time, takeOff.part, reach, limit));
            }
            // 两条前臂常常交叠，两只手都贴着对面那条，光看距离分不清；动手的那只整段走得更远。
            if (otherSide(takeOff.part) != takeOff.part
                    && travel(takeOff, skeleton, takeOff.leftHand) <= travel(takeOff, skeleton, !takeOff.leftHand)) {
                misses.add("%s（%s）：该动的是%s手，另一只手动得更多".formatted(takeOff.clip, slim ? "细臂" : "经典",
                        takeOff.leftHand ? "左" : "右"));
            }
        }
        return misses;
    }

    /** 一只手的指尖在整段里走过的路程。 */
    private static float travel(TakeOff takeOff, Skeleton skeleton, boolean leftHand) throws Exception {
        AnimationEntry entry = entry(takeOff.clip);
        float travelled = 0;
        Vector3f previous = null;
        for (int tick = 0; tick <= Math.round(takeOff.seconds * 20); tick++) {
            Vector3f tip = fingertip(skeleton, matrices(entry, skeleton, tick / 20.0), leftHand);
            travelled += previous == null ? 0 : tip.distance(previous);
            previous = tip;
        }
        return travelled;
    }

    private static BoneId otherSide(BoneId part) {
        return switch (part) {
            case L_FOREARM -> BoneId.R_FOREARM;
            case R_FOREARM -> BoneId.L_FOREARM;
            case L_THIGH -> BoneId.R_THIGH;
            case R_THIGH -> BoneId.L_THIGH;
            default -> part;
        };
    }

    /** 一点到某块身体方块表面的距离，在方块里面算 0。 */
    private static float distance(Skeleton skeleton, Matrix4f[] matrices, BoneId part, Vector3f point) {
        Skeleton.Cube cube = skeleton.bone(part).cubes().getFirst();
        Vector3f local = new Matrix4f(matrices[part.ordinal()]).invert().transformPosition(new Vector3f(point));
        Vector3f nearest = new Vector3f(Math.clamp(local.x, cube.min().x(), cube.max(0)),
                Math.clamp(local.y, cube.min().y(), cube.max(1)), Math.clamp(local.z, cube.min().z(), cube.max(2)));
        return nearest.distance(local);
    }

    private static List<String> misses(Contact contact) throws Exception {
        List<String> misses = new ArrayList<>();
        for (boolean slim : new boolean[]{false, true}) {
            Skeleton skeleton = DeliveredRigTest.skeleton(slim);
            // 哪边是左由骨架自己说，不写死横轴的正负。
            float left = Math.signum(skeleton.bone(BoneId.L_HAND).pivot().x());
            for (double time : contact.times) {
                Matrix4f[] matrices = matrices(contact.clip, skeleton, time);
                Vector3f tip = fingertip(skeleton, matrices, contact.leftHand);
                float injured = tip.distance(eye(matrices, contact.leftInjured ? left : -left));
                float other = tip.distance(eye(matrices, contact.leftInjured ? -left : left));
                if (injured > TOUCH_PX || injured >= other) {
                    misses.add("%s（%s）%.2f 秒：指尖离伤的%s眼 %.1f 像素（至多 %.1f），离另一只 %.1f".formatted(contact.clip,
                            slim ? "细臂" : "经典", time, contact.leftInjured ? "左" : "右", injured, TOUCH_PX, other));
                }
            }
        }
        return misses;
    }

    private static Vector3f eye(Matrix4f[] matrices, float side) {
        return matrices[BoneId.HEAD.ordinal()].transformPosition(
                new Vector3f(side * EYE_OFFSET_PX, EYE_HEIGHT_PX, FACE_Z_PX));
    }

    /** 食指那块手指方块最下端的中心。 */
    private static Vector3f fingertip(Skeleton skeleton, Matrix4f[] matrices, boolean leftHand) {
        BoneId bone = leftHand ? BoneId.L_FINGERS_A : BoneId.R_FINGERS_A;
        Skeleton.Cube cube = skeleton.bone(bone).cubes().getFirst();
        return matrices[bone.ordinal()].transformPosition(new Vector3f((cube.min().x() + cube.max(0)) / 2,
                cube.min().y(), (cube.min().z() + cube.max(2)) / 2));
    }

    private static Matrix4f[] matrices(String id, Skeleton skeleton, double time) throws Exception {
        return matrices(entry(id), skeleton, time);
    }

    private static Matrix4f[] matrices(AnimationEntry entry, Skeleton skeleton, double time) {
        AnimationPlayer player = new AnimationPlayer();
        player.play(entry, 0, new AnimationPlayer.PlaybackRequest(0, AnimationPlayer.Handedness.RIGHT, "contact",
                null));
        return Rig.matrices(skeleton, player.sample(Rig.zeroPose(), time, false /* firstPerson */));
    }

    private static AnimationEntry entry(String id) throws Exception {
        for (var element : index().getAsJsonArray("animations")) {
            JsonObject raw = element.getAsJsonObject();
            if (!id.equals(raw.get("id").getAsString())) {
                continue;
            }
            JsonObject document = JsonParser.parseString(
                    Files.readString(ASSETS.resolve(raw.get("file").getAsString()))).getAsJsonObject();
            return AnimationEntry.parse(raw, AnimationClip.parse(document, KEY_PREFIX + id, error -> { }));
        }
        throw new AssertionError("缺少动作: " + id);
    }

    private static JsonObject index() throws Exception {
        return JsonParser.parseString(Files.readString(ASSETS.resolve("player_anim_index.json"))).getAsJsonObject();
    }
}
