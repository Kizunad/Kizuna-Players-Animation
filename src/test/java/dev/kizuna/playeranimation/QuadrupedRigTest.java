package dev.kizuna.playeranimation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.kizuna.playeranimation.animation.AnimationClip;
import dev.kizuna.playeranimation.animation.AnimationEntry;
import dev.kizuna.playeranimation.animation.AnimationPlayer;
import dev.kizuna.playeranimation.model.BoneId;
import dev.kizuna.playeranimation.model.Joint;
import dev.kizuna.playeranimation.model.Pose;
import dev.kizuna.playeranimation.model.QuadBoneId;
import dev.kizuna.playeranimation.model.Rig;
import dev.kizuna.playeranimation.model.RigLayout;
import dev.kizuna.playeranimation.model.Skeleton;
import dev.kizuna.playeranimation.model.SkinnedMesh;
import dev.kizuna.playeranimation.model.Vec3;
import dev.kizuna.playeranimation.protocol.pb.EntityAnimationProtocol.EntityAnimationResponse;
import dev.kizuna.playeranimation.protocol.pb.EntityAnimationProtocol.RegisterGeometry;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** 四足骨架（第 1 刀）：骨表、几何解析、骨矩阵、蒙皮、剪辑和索引的骨架校验、协议字段。 */
final class QuadrupedRigTest {
    private static final String GEOMETRY = "geometry.test.quadruped";
    private static final String KEY = "animation.kizuna_players_animation.player.quad_test";

    @Test
    void quadrupedBoneTableIsTheDesignedTwentyTwoBones() {
        List<String> keys = new ArrayList<>();
        for (Joint joint : RigLayout.QUADRUPED.joints()) {
            keys.add(joint.key());
        }
        assertEquals(List.of("root", "hips", "chest", "neck", "head", "jaw", "l_ear", "r_ear", "tail_a", "tail_b",
                "l_fore_upper", "l_fore_lower", "l_fore_foot", "r_fore_upper", "r_fore_lower", "r_fore_foot",
                "l_hind_upper", "l_hind_lower", "l_hind_foot", "r_hind_upper", "r_hind_lower", "r_hind_foot"), keys);
        for (Joint joint : RigLayout.QUADRUPED.joints()) {
            assertSame(RigLayout.QUADRUPED, joint.layout());
            assertEquals(joint, RigLayout.QUADRUPED.joint(joint.index()));
            assertFalse(joint.socket());
            assertFalse(joint.arm());
            if (joint.parentJoint() != null) {
                assertTrue(joint.parentJoint().index() < joint.index(), joint.key());
            }
            assertSame(joint, joint.mirrored().mirrored());
        }
        assertSame(QuadBoneId.R_HIND_FOOT, QuadBoneId.L_HIND_FOOT.mirrored());
        assertSame(QuadBoneId.HEAD, QuadBoneId.HEAD.mirrored());
        assertSame(QuadBoneId.HIPS, RigLayout.QUADRUPED.named("hips"));
        assertThrows(IllegalArgumentException.class, () -> RigLayout.QUADRUPED.named("pelvis"));
        assertThrows(IllegalArgumentException.class, () -> RigLayout.HUMANOID.named("hips"));
        assertEquals(27, RigLayout.HUMANOID.size());
        assertSame(BoneId.R_ITEM, RigLayout.HUMANOID.joint(BoneId.R_ITEM.ordinal()));
        assertSame(RigLayout.HUMANOID, RigLayout.of(""));
        assertSame(RigLayout.HUMANOID, RigLayout.of(null));
        assertSame(RigLayout.QUADRUPED, RigLayout.of("quadruped"));
        assertThrows(IllegalArgumentException.class, () -> RigLayout.of("Quadruped"));
        assertThrows(IllegalArgumentException.class, () -> RigLayout.of("no_such_rig"));
    }

    @Test
    void serpentBoneTableIsOrderedAndItsOwnMirror() {
        assertSame(RigLayout.SERPENT, RigLayout.of("serpent"));
        assertEquals(22, RigLayout.SERPENT.size());
        for (Joint joint : RigLayout.SERPENT.joints()) {
            assertSame(RigLayout.SERPENT, joint.layout());
            assertEquals(joint, RigLayout.SERPENT.joint(joint.index()));
            if (joint.parentJoint() != null) {
                assertTrue(joint.parentJoint().index() < joint.index(), joint.key());
            }
            assertSame(joint, joint.mirrored());
        }
        assertEquals("s01", RigLayout.SERPENT.named("head").parentJoint().key());
        assertEquals("s07", RigLayout.SERPENT.named("s08").parentJoint().key());
    }

    @Test
    void avianBoneTableIsOrderedAndMirrored() {
        assertSame(RigLayout.AVIAN, RigLayout.of("avian"));
        assertEquals(31, RigLayout.AVIAN.size());
        for (Joint joint : RigLayout.AVIAN.joints()) {
            assertSame(RigLayout.AVIAN, joint.layout());
            assertEquals(joint, RigLayout.AVIAN.joint(joint.index()));
            if (joint.parentJoint() != null) {
                assertTrue(joint.parentJoint().index() < joint.index(), joint.key());
            }
            assertSame(joint, joint.mirrored().mirrored());
        }
        assertEquals("r_wing_prim_out", RigLayout.AVIAN.named("l_wing_prim_out").mirrored().key());
        assertEquals("neck_c", RigLayout.AVIAN.named("head").parentJoint().key());
    }

    @Test
    void beastBoneTableAddsToTheQuadrupedOne() {
        assertSame(RigLayout.BEAST, RigLayout.of("beast"));
        assertEquals(36, RigLayout.BEAST.size());
        for (Joint joint : RigLayout.BEAST.joints()) {
            assertSame(RigLayout.BEAST, joint.layout());
            assertEquals(joint, RigLayout.BEAST.joint(joint.index()));
            if (joint.parentJoint() != null) {
                assertTrue(joint.parentJoint().index() < joint.index(), joint.key());
            }
            assertSame(joint, joint.mirrored().mirrored());
        }
        // 四足的骨一根不少，父子也一样；只有头改挂颈上半节。
        for (Joint joint : RigLayout.QUADRUPED.joints()) {
            Joint same = RigLayout.BEAST.named(joint.key());
            if (joint == QuadBoneId.HEAD) {
                assertEquals("neck_b", same.parentJoint().key());
            } else if (joint.parentJoint() != null) {
                assertEquals(joint.parentJoint().key(), same.parentJoint().key(), joint.key());
            }
        }
        assertThrows(IllegalArgumentException.class, () -> RigLayout.QUADRUPED.named("neck_b"));
    }

    @Test
    void quadrupedGeometryParsesOnlyAsQuadruped() throws Exception {
        JsonObject document = geometry();
        Skeleton skeleton = Skeleton.parseEntity(document, GEOMETRY, RigLayout.QUADRUPED);
        assertSame(RigLayout.QUADRUPED, skeleton.layout());
        assertEquals(22, skeleton.bones().size());
        assertTrue(skeleton.bone(QuadBoneId.L_EAR).cubes().isEmpty());
        assertEquals(1, skeleton.bone(QuadBoneId.HIPS).cubes().size());
        // 人形解析认不得四足骨名。
        assertThrows(IllegalArgumentException.class, () -> Skeleton.parseEntity(document, GEOMETRY));
        // 少一根骨、父骨写错都拒绝。
        JsonObject missing = geometry();
        missing.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones").remove(7);
        assertThrows(IllegalArgumentException.class,
                () -> Skeleton.parseEntity(missing, GEOMETRY, RigLayout.QUADRUPED));
        JsonObject wrongParent = geometry();
        wrongParent.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones").get(10)
                .getAsJsonObject().addProperty("parent", "hips");
        assertThrows(IllegalArgumentException.class,
                () -> Skeleton.parseEntity(wrongParent, GEOMETRY, RigLayout.QUADRUPED));
    }

    @Test
    void quadrupedMatricesFollowTheHierarchy() throws Exception {
        Skeleton skeleton = Skeleton.parseEntity(geometry(), GEOMETRY, RigLayout.QUADRUPED);
        Matrix4f[] rest = Rig.matrices(skeleton, Rig.zeroPose(RigLayout.QUADRUPED));
        assertEquals(22, rest.length);
        for (Matrix4f matrix : rest) {
            assertTrue(matrix.equals(new Matrix4f(), 0.0001f));
        }
        Pose[] pose = Rig.zeroPose(RigLayout.QUADRUPED);
        pose[QuadBoneId.CHEST.index()] = new Pose(Vec3.ZERO, new Vec3(20, 0, 0));
        Matrix4f[] bent = Rig.matrices(skeleton, pose);
        // 前躯一弯，前腿和头跟着走，后腿不动。
        assertTrue(bent[QuadBoneId.CHEST.index()].equals(bent[QuadBoneId.L_FORE_UPPER.index()], 0.0001f));
        assertFalse(bent[QuadBoneId.HEAD.index()].equals(new Matrix4f(), 0.0001f));
        assertTrue(bent[QuadBoneId.L_HIND_FOOT.index()].equals(new Matrix4f(), 0.0001f));
        // 人形长度的姿态放到四足骨上直接报错。
        assertThrows(IllegalArgumentException.class, () -> Rig.matrices(skeleton, Rig.zeroPose()));
    }

    @Test
    void quadrupedMeshJoinsLegSegmentsButNotLegToBody() throws Exception {
        Skeleton skeleton = Skeleton.parseEntity(geometry(), GEOMETRY, RigLayout.QUADRUPED);
        SkinnedMesh mesh = new SkinnedMesh(skeleton);
        Set<Joint> drawn = new HashSet<>();
        boolean blended = false;
        for (SkinnedMesh.Surface surface : mesh.surfaces()) {
            drawn.add(surface.bone());
            for (SkinnedMesh.Vertex vertex : surface.vertices()) {
                assertEquals(22, vertex.weights().length);
                if (surface.bone() == QuadBoneId.L_FORE_LOWER
                        && vertex.weights()[QuadBoneId.L_FORE_UPPER.index()] > 0) {
                    blended = true;
                }
                if (surface.bone() == QuadBoneId.L_FORE_UPPER) {
                    assertEquals(0, vertex.weights()[QuadBoneId.CHEST.index()], "前腿上段不该和前躯连成一块");
                }
            }
        }
        assertTrue(blended, "前腿下段在膝盖处要接上上段");
        assertFalse(drawn.contains(QuadBoneId.TAIL_A));
        assertTrue(drawn.contains(QuadBoneId.JAW));
        Pose[] pose = Rig.zeroPose(RigLayout.QUADRUPED);
        pose[QuadBoneId.JAW.index()] = new Pose(Vec3.ZERO, new Vec3(30, 0, 0));
        Matrix4f[] matrices = Rig.matrices(skeleton, pose);
        float farthest = 0;
        for (SkinnedMesh.Surface surface : mesh.surfaces()) {
            if (surface.bone() == QuadBoneId.JAW) {
                for (SkinnedMesh.Vertex vertex : surface.vertices()) {
                    Vector3f moved = SkinnedMesh.deform(vertex, matrices, false, new Vector3f());
                    farthest = Math.max(farthest, moved.distance(vertex.position().x(), vertex.position().y(),
                            vertex.position().z()));
                }
            }
        }
        assertTrue(farthest > 1, "下颌张开，下颌的顶点要跟着动");
    }

    @Test
    void clipsReadBoneNamesOfTheirOwnRig() {
        JsonObject document = clipDocument("hips", "l_fore_upper");
        List<String> errors = new ArrayList<>();
        AnimationClip clip = AnimationClip.parse(document, KEY, errors::add, RigLayout.QUADRUPED);
        assertSame(RigLayout.QUADRUPED, clip.rig());
        assertEquals(Set.of(QuadBoneId.HIPS, QuadBoneId.L_FORE_UPPER), clip.tracks().keySet());
        assertTrue(errors.isEmpty(), errors.toString());
        // 同一份剪辑按人形读：骨名不认，轨道忽略。
        List<String> humanErrors = new ArrayList<>();
        AnimationClip human = AnimationClip.parse(document, KEY, humanErrors::add);
        assertSame(RigLayout.HUMANOID, human.rig());
        assertTrue(human.tracks().isEmpty());
        assertEquals(2, humanErrors.size());
        // 四足剪辑写人形骨名同样报错。
        List<String> wrong = new ArrayList<>();
        AnimationClip.parse(clipDocument("r_thigh"), KEY, wrong::add, RigLayout.QUADRUPED);
        assertEquals(1, wrong.size());
    }

    @Test
    void indexRigMustMatchAndQuadrupedEntriesStayFullBody() {
        AnimationClip quad = AnimationClip.parse(clipDocument("hips"), KEY, error -> { }, RigLayout.QUADRUPED);
        AnimationClip human = AnimationClip.parse(clipDocument("pelvis"), KEY, error -> { });
        assertSame(RigLayout.QUADRUPED, AnimationEntry.parse(entry("quadruped", "full", "none"), quad).rig());
        assertSame(RigLayout.HUMANOID, AnimationEntry.parse(entry(null, "upper", "main"), human).rig());
        assertSame(RigLayout.QUADRUPED, AnimationEntry.rigOf(entry("quadruped", "full", "none")));
        assertSame(RigLayout.HUMANOID, AnimationEntry.rigOf(entry(null, "full", "none")));
        // 索引和剪辑骨架不一致。
        assertThrows(IllegalArgumentException.class, () -> AnimationEntry.parse(entry(null, "full", "none"), quad));
        assertThrows(IllegalArgumentException.class,
                () -> AnimationEntry.parse(entry("quadruped", "full", "none"), human));
        // 四足只能全身、不持物、不进第一人称、不写人形字段。
        assertThrows(IllegalArgumentException.class,
                () -> AnimationEntry.parse(entry("quadruped", "upper", "none"), quad));
        assertThrows(IllegalArgumentException.class,
                () -> AnimationEntry.parse(entry("quadruped", "full", "main"), quad));
        JsonObject fpv = entry("quadruped", "full", "none");
        fpv.addProperty("fpv", true);
        assertThrows(IllegalArgumentException.class, () -> AnimationEntry.parse(fpv, quad));
        JsonObject swings = entry("quadruped", "full", "none");
        swings.add("swings", JsonParser.parseString("[]"));
        assertThrows(IllegalArgumentException.class, () -> AnimationEntry.parse(swings, quad));
        // rig 写空串、写错都拒绝；人形不写这个字段。
        assertThrows(IllegalArgumentException.class, () -> AnimationEntry.rigOf(entry("", "full", "none")));
        assertThrows(IllegalArgumentException.class, () -> AnimationEntry.rigOf(entry("no_such_rig", "full", "none")));
    }

    @Test
    void quadrupedPlaybackSamplesOnItsOwnPoseArray() throws Exception {
        AnimationClip clip = AnimationClip.parse(clipDocument("hips", "l_fore_upper"), KEY, error -> { },
                RigLayout.QUADRUPED);
        AnimationEntry entry = AnimationEntry.parse(entry("quadruped", "full", "none"), clip);
        AnimationPlayer player = new AnimationPlayer();
        player.play(entry, 0, new AnimationPlayer.PlaybackRequest(0, AnimationPlayer.Handedness.LEFT, "quad", null));
        Pose[] pose = player.sample(Rig.zeroPose(RigLayout.QUADRUPED), 0.5, false);
        assertEquals(22, pose.length);
        assertNotEquals(Pose.ZERO, pose[QuadBoneId.HIPS.index()]);
        // hand none 不镜像：左手主手也还是左前腿。
        assertNotEquals(Pose.ZERO, pose[QuadBoneId.L_FORE_UPPER.index()]);
        assertEquals(Pose.ZERO, pose[QuadBoneId.R_FORE_UPPER.index()]);
        Skeleton skeleton = Skeleton.parseEntity(geometry(), GEOMETRY, RigLayout.QUADRUPED);
        assertEquals(22, Rig.matrices(skeleton, pose).length);
    }

    @Test
    void protocolCarriesRigAndMismatchCode() throws Exception {
        RegisterGeometry geometry = RegisterGeometry.newBuilder().setGeometryId(GEOMETRY).setRig("quadruped").build();
        assertEquals("quadruped", RegisterGeometry.parseFrom(geometry.toByteArray()).getRig());
        assertEquals("", RegisterGeometry.newBuilder().setGeometryId(GEOMETRY).build().getRig());
        assertEquals(5, RegisterGeometry.getDescriptor().findFieldByName("rig").getNumber());
        assertEquals(7, EntityAnimationResponse.Code.RIG_MISMATCH.getNumber());
        // 旧字段号不动。
        assertEquals(4, RegisterGeometry.getDescriptor().findFieldByName("overlay_geometry_id").getNumber());
        assertEquals(6, EntityAnimationResponse.Code.UNBOUND.getNumber());
    }

    private static JsonObject geometry() throws Exception {
        try (var reader = new InputStreamReader(QuadrupedRigTest.class.getResourceAsStream("/quadruped_test.geo.json"),
                StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static JsonObject clipDocument(String... bones) {
        StringBuilder tracks = new StringBuilder();
        for (String bone : bones) {
            if (!tracks.isEmpty()) {
                tracks.append(',');
            }
            tracks.append('"').append(bone).append("\":{\"rotation\":{\"0\":[0,0,0],\"0.5\":[20,0,0],\"1\":[0,0,0]}}");
        }
        return JsonParser.parseString("{\"format_version\":\"1.8.0\",\"animations\":{\"" + KEY
                + "\":{\"animation_length\":1,\"bones\":{" + tracks + "}}}}").getAsJsonObject();
    }

    private static JsonObject entry(String rig, String mask, String hand) {
        JsonObject raw = JsonParser.parseString("{\"id\":\"quad_test\",\"file\":\"animations/quad_test.animation.json\","
                + "\"priority\":5,\"blend_in\":0.1,\"blend_out\":0.1,\"fpv\":false}").getAsJsonObject();
        raw.addProperty("mask", mask);
        raw.addProperty("hand", hand);
        if (rig != null) {
            raw.addProperty("rig", rig);
        }
        return raw;
    }
}
