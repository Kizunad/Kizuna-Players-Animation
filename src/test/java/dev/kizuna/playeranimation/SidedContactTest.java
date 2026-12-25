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
        for (var element : index().getAsJsonArray("animations")) {
            JsonObject raw = element.getAsJsonObject();
            if (!id.equals(raw.get("id").getAsString())) {
                continue;
            }
            JsonObject document = JsonParser.parseString(
                    Files.readString(ASSETS.resolve(raw.get("file").getAsString()))).getAsJsonObject();
            AnimationEntry entry = AnimationEntry.parse(raw,
                    AnimationClip.parse(document, KEY_PREFIX + id, error -> { }));
            AnimationPlayer player = new AnimationPlayer();
            player.play(entry, 0, new AnimationPlayer.PlaybackRequest(0, AnimationPlayer.Handedness.RIGHT, "contact",
                    null));
            return Rig.matrices(skeleton, player.sample(Rig.zeroPose(), time, false /* firstPerson */));
        }
        throw new AssertionError("缺少动作: " + id);
    }

    private static JsonObject index() throws Exception {
        return JsonParser.parseString(Files.readString(ASSETS.resolve("player_anim_index.json"))).getAsJsonObject();
    }
}
