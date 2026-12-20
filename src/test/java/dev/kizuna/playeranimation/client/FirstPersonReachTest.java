package dev.kizuna.playeranimation.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.kizuna.playeranimation.animation.AnimationClip;
import dev.kizuna.playeranimation.animation.AnimationEntry;
import dev.kizuna.playeranimation.animation.AnimationPlayer;
import dev.kizuna.playeranimation.model.BoneId;
import dev.kizuna.playeranimation.model.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** 索引字段 fpv_offset：只在全身第一人称里把四肢挪进画面（docs/asset-contract.md「索引条目」）。 */
class FirstPersonReachTest {
    private static final String KEY = "animation.kizuna_players_animation.player.test";
    private static final float TOLERANCE = 0.0001f;
    private static final String REACH = ",\"fpv_offset\":{\"arms\":[[0,[0,0,0]],[0.4,[1,2,-6]]],"
            + "\"items\":[[0,[0,4,-5]]],\"legs\":[[0,[0,8,-9]]]}";

    private static AnimationEntry entry(String id, String mask, int priority, String extra) {
        JsonObject document = JsonParser.parseString("{\"format_version\":\"1.8.0\",\"animations\":{\"" + KEY
                + "\":{\"animation_length\":1,\"loop\":\"hold_on_last_frame\",\"bones\":{\"r_forearm\":"
                + "{\"rotation\":[-10,0,0]}}}}}").getAsJsonObject();
        AnimationClip clip = AnimationClip.parse(document, KEY, error -> { throw new AssertionError(error); });
        JsonObject raw = JsonParser.parseString("{\"id\":\"" + id + "\",\"file\":\"animations/" + id
                + ".animation.json\",\"mask\":\"" + mask + "\",\"priority\":" + priority + ",\"blend_in\":0,"
                + "\"blend_out\":0.2,\"hand\":\"main\",\"fpv\":false" + extra + "}").getAsJsonObject();
        return AnimationEntry.parse(raw, clip);
    }

    private static void assertVec(Vec3 expected, Vec3 actual) {
        assertEquals(expected.x(), actual.x(), TOLERANCE);
        assertEquals(expected.y(), actual.y(), TOLERANCE);
        assertEquals(expected.z(), actual.z(), TOLERANCE);
    }

    private static FirstPersonReach.Offsets playing(boolean leftHanded, AnimationEntry... entries) {
        AnimationPlayer player = new AnimationPlayer();
        for (AnimationEntry entry : entries) {
            player.play(entry, 0, leftHanded);
        }
        return FirstPersonReach.offsets(player, 0.4);
    }

    @Test
    void followsThePositionKeyframeConventionAndMirrorsForLeftHanders() {
        AnimationEntry hold = entry("water_bucket_hold", "full", 24, REACH);
        FirstPersonReach.Offsets right = playing(false, hold);
        assertVec(new Vec3(-1, 2, -6), right.arms());
        assertVec(new Vec3(0, 4, -5), right.items());
        assertVec(new Vec3(0, 8, -9), right.legs());
        assertVec(new Vec3(1, 2, -6), playing(true, hold).arms());
    }

    @Test
    void aLayerThatTakesTheArmsWithoutTheFieldPutsThemBack() {
        AnimationEntry hold = entry("water_bucket_hold", "full", 24, REACH);
        FirstPersonReach.Offsets offsets = playing(false, hold, entry("cover", "upper", 40, ""));
        assertVec(Vec3.ZERO, offsets.arms());
        assertVec(Vec3.ZERO, offsets.items());
        assertVec(new Vec3(0, 8, -9), offsets.legs());
    }

    @Test
    void movesOnlyTheNamedLimbsAndCarriesHeldItems() {
        Matrix4f[] matrices = new Matrix4f[BoneId.ALL.length];
        for (BoneId bone : BoneId.ALL) {
            // 骨头自己转过：平移仍按身体的前后上下。
            matrices[bone.ordinal()] = new Matrix4f().rotateY(1);
        }
        FirstPersonReach.apply(matrices, playing(false, entry("water_bucket_hold", "full", 24, REACH)), 0);
        assertVec(new Vec3(-1, 2, -6), moved(matrices, BoneId.L_HAND));
        assertVec(new Vec3(-1, 6, -11), moved(matrices, BoneId.R_ITEM));
        assertVec(new Vec3(0, 8, -9), moved(matrices, BoneId.L_SHIN));
        assertVec(Vec3.ZERO, moved(matrices, BoneId.CHEST));
        assertVec(Vec3.ZERO, moved(matrices, BoneId.PELVIS));
    }

    private static Vec3 moved(Matrix4f[] matrices, BoneId bone) {
        Matrix4f matrix = matrices[bone.ordinal()];
        return new Vec3(matrix.m30(), matrix.m31(), matrix.m32());
    }

    @Test
    void fadesOutWhenLookingDownAtTheBody() {
        assertEquals(1, FirstPersonReach.pitchScale(-60), TOLERANCE);
        assertEquals(1, FirstPersonReach.pitchScale(15), TOLERANCE);
        assertEquals(0.5f, FirstPersonReach.pitchScale(30), TOLERANCE);
        assertEquals(0, FirstPersonReach.pitchScale(45), TOLERANCE);
        assertEquals(0, FirstPersonReach.pitchScale(90), TOLERANCE);
    }

    @Test
    void isOptionalAndRejectsMalformedGroups() {
        assertNull(entry("plain", "full", 24, "").firstPersonOffset());
        assertVec(Vec3.ZERO, playing(false, entry("legs", "full", 24,
                ",\"fpv_offset\":{\"legs\":[[0,[0,8,-9]]]}")).arms());
        for (String bad : new String[]{"{}", "[]", "{\"head\":[[0,[0,0,0]]]}", "{\"arms\":[]}",
                "{\"arms\":[[1.5,[0,0,0]]]}", "{\"arms\":[[0,[0,1]]]}"}) {
            assertThrows(IllegalArgumentException.class, () -> entry("bad", "full", 24, ",\"fpv_offset\":" + bad), bad);
        }
    }
}
