package dev.kizuna.playeranimation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.fail;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.kizuna.playeranimation.animation.AnimationClip;
import dev.kizuna.playeranimation.animation.AnimationEntry;
import dev.kizuna.playeranimation.animation.AnimationPlayer;
import dev.kizuna.playeranimation.model.Pose;
import dev.kizuna.playeranimation.model.Rig;
import dev.kizuna.playeranimation.model.Skeleton;
import dev.kizuna.playeranimation.model.SkinnedMesh;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * 人形输出快照：改动骨层级抽象（四足骨架）之前先把现在的输出逐位记下来，之后每次都必须一模一样。
 * <ul>
 *   <li>两套玩家骨（经典、细臂）的蒙皮网格：每个面的骨、内外层、部件、顶点位置、法线、UV、权重；</li>
 *   <li>索引里每一段剪辑：左右手各一遍，按 20 帧每秒（错开关键帧网格）从开始取样到淡出结束，记全部骨矩阵（两套玩家骨）；</li>
 *   <li>每一段剪辑在 47% 处那一帧把经典骨的全部顶点变形一遍，记变形后的位置和法线。</li>
 * </ul>
 * 基准在 src/test/resources/humanoid-snapshot.txt。每次运行都把实际值写到 build/humanoid-snapshot.actual.txt；
 * 剪辑或网格是有意改的（新动作、改动作），就用这份实际值替换基准，并在交付里说明哪几行变了、为什么。
 */
final class HumanoidSnapshotTest {
    private static final Path ASSETS = Path.of("src/main/resources/assets/kizuna_players_animation");
    private static final Path INDEX = ASSETS.resolve("player_anim_index.json");
    private static final Path BASELINE = Path.of("src/test/resources/humanoid-snapshot.txt");
    private static final Path ACTUAL = Path.of("build/humanoid-snapshot.actual.txt");
    private static final String KEY_PREFIX = "animation.kizuna_players_animation.player.";
    private static final double SAMPLE_HZ = 20;
    /** 取样时刻错开关键帧网格（多数剪辑按 0.05 秒打帧），否则插值本身没被量到。 */
    private static final double SAMPLE_OFFSET = 0.37;
    private static final int MAX_MISMATCHES_SHOWN = 40;

    @Test
    void humanoidOutputMatchesTheBaselineBitForBit() throws Exception {
        Map<String, String> actual = snapshot();
        StringBuilder text = new StringBuilder();
        actual.forEach((key, digest) -> text.append(key).append(' ').append(digest).append('\n'));
        Files.createDirectories(ACTUAL.getParent());
        Files.writeString(ACTUAL, text, StandardCharsets.UTF_8);
        if (!Files.exists(BASELINE)) {
            fail("缺少基准 " + BASELINE + "；本次实际值已写到 " + ACTUAL);
        }
        Map<String, String> baseline = new LinkedHashMap<>();
        for (String line : Files.readAllLines(BASELINE, StandardCharsets.UTF_8)) {
            if (line.isBlank()) {
                continue;
            }
            int space = line.indexOf(' ');
            baseline.put(line.substring(0, space), line.substring(space + 1));
        }
        List<String> mismatches = new ArrayList<>();
        for (var entry : baseline.entrySet()) {
            String now = actual.get(entry.getKey());
            if (now == null) {
                mismatches.add("少了 " + entry.getKey());
            } else if (!now.equals(entry.getValue())) {
                mismatches.add("变了 " + entry.getKey());
            }
        }
        for (String key : actual.keySet()) {
            if (!baseline.containsKey(key)) {
                mismatches.add("多了 " + key);
            }
        }
        if (!mismatches.isEmpty()) {
            fail(mismatches.size() + " 项和基准不同（实际值在 " + ACTUAL + "）：\n"
                    + String.join("\n", mismatches.subList(0, Math.min(MAX_MISMATCHES_SHOWN, mismatches.size()))));
        }
    }

    @Test
    void snapshotNoticesAOneKeyframeChange() throws Exception {
        // 快照要真能抓到改动：把 walk 胸的旋转每个关键帧都改 0.01 度，摘要必须变。
        Skeleton classic = DeliveredRigTest.skeleton(false);
        JsonObject raw = indexEntry("walk");
        JsonObject document = clipDocument(raw);
        String before = clipDigest(entry(raw, document), classic, AnimationPlayer.Handedness.RIGHT);
        JsonObject bones = document.getAsJsonObject("animations").getAsJsonObject(KEY_PREFIX + "walk")
                .getAsJsonObject("bones");
        JsonObject chest = bones.getAsJsonObject("chest");
        if (chest == null || !chest.has("rotation")) {
            fail("walk 没有胸的旋转轨道");
        }
        var rotation = chest.get("rotation");
        if (rotation.isJsonArray()) {
            nudge(rotation.getAsJsonArray());
        } else {
            for (var frame : rotation.getAsJsonObject().entrySet()) {
                if (frame.getValue().isJsonArray()) {
                    nudge(frame.getValue().getAsJsonArray());
                } else {
                    for (String side : List.of("pre", "post")) {
                        if (frame.getValue().getAsJsonObject().has(side)) {
                            nudge(frame.getValue().getAsJsonObject().getAsJsonArray(side));
                        }
                    }
                }
            }
        }
        String after = clipDigest(entry(raw, document), classic, AnimationPlayer.Handedness.RIGHT);
        assertNotEquals(before, after);
        assertEquals(before, clipDigest(entry(raw, clipDocument(raw)), classic, AnimationPlayer.Handedness.RIGHT));
    }

    private static void nudge(com.google.gson.JsonArray vector) {
        vector.set(0, new com.google.gson.JsonPrimitive(vector.get(0).getAsDouble() + 0.01));
    }

    private static Map<String, String> snapshot() throws Exception {
        Map<String, String> result = new LinkedHashMap<>();
        Skeleton classic = DeliveredRigTest.skeleton(false);
        Skeleton slim = DeliveredRigTest.skeleton(true);
        SkinnedMesh classicMesh = new SkinnedMesh(classic);
        result.put("mesh/classic", meshDigest(classicMesh));
        result.put("mesh/slim", meshDigest(new SkinnedMesh(slim)));
        JsonObject index = JsonParser.parseString(Files.readString(INDEX)).getAsJsonObject();
        for (var element : index.getAsJsonArray("animations")) {
            JsonObject raw = element.getAsJsonObject();
            if (raw.has("rig")) {
                // 人形快照只管人形剪辑；四足剪辑在 PA-Mobs 的生物几何快照里按自己的骨架量。
                continue;
            }
            String id = raw.get("id").getAsString();
            AnimationEntry entry = entry(raw, clipDocument(raw));
            for (AnimationPlayer.Handedness hand : AnimationPlayer.Handedness.values()) {
                String suffix = hand == AnimationPlayer.Handedness.RIGHT ? "" : "/left";
                result.put("clip/" + id + "/classic" + suffix, clipDigest(entry, classic, hand));
                result.put("clip/" + id + "/slim" + suffix, clipDigest(entry, slim, hand));
            }
            result.put("deform/" + id, deformDigest(entry, classic, classicMesh));
        }
        return result;
    }

    private static JsonObject indexEntry(String id) throws Exception {
        JsonObject index = JsonParser.parseString(Files.readString(INDEX)).getAsJsonObject();
        for (var element : index.getAsJsonArray("animations")) {
            if (id.equals(element.getAsJsonObject().get("id").getAsString())) {
                return element.getAsJsonObject();
            }
        }
        throw new AssertionError("缺少动作: " + id);
    }

    private static JsonObject clipDocument(JsonObject raw) throws Exception {
        return JsonParser.parseString(Files.readString(ASSETS.resolve(raw.get("file").getAsString())))
                .getAsJsonObject();
    }

    private static AnimationEntry entry(JsonObject raw, JsonObject document) {
        String id = raw.get("id").getAsString();
        AnimationClip clip = AnimationClip.parse(document, KEY_PREFIX + id, error -> { });
        return AnimationEntry.parse(raw, clip);
    }

    private static String clipDigest(AnimationEntry entry, Skeleton skeleton, AnimationPlayer.Handedness hand)
            throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        AnimationPlayer player = new AnimationPlayer();
        player.play(entry, 0, new AnimationPlayer.PlaybackRequest(0, hand, "snapshot", null));
        double end = entry.clip().duration() + entry.blendOut();
        int frames = (int) Math.ceil(end * SAMPLE_HZ);
        for (int frame = 0; frame <= frames; frame++) {
            double now = (frame + SAMPLE_OFFSET) / SAMPLE_HZ;
            if (frame == frames / 2) {
                player.stop(entry.id(), now);
            }
            Pose[] pose = player.sample(Rig.zeroPose(), now, false /* firstPerson */);
            for (Matrix4f matrix : Rig.matrices(skeleton, pose)) {
                matrix(digest, matrix);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static String deformDigest(AnimationEntry entry, Skeleton skeleton, SkinnedMesh mesh) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        AnimationPlayer player = new AnimationPlayer();
        player.play(entry, 0, new AnimationPlayer.PlaybackRequest(0, AnimationPlayer.Handedness.RIGHT, "snapshot",
                null));
        double middle = entry.clip().duration() * 0.47;
        Matrix4f[] matrices = Rig.matrices(skeleton, player.sample(Rig.zeroPose(), middle, false /* firstPerson */));
        Vector3f result = new Vector3f();
        for (SkinnedMesh.Surface surface : mesh.surfaces()) {
            List<byte[]> vertices = new ArrayList<>();
            for (SkinnedMesh.Vertex vertex : surface.vertices()) {
                ByteBuffer buffer = ByteBuffer.allocate(24);
                put(buffer, SkinnedMesh.deform(vertex, matrices, false, result));
                put(buffer, SkinnedMesh.deform(vertex, matrices, true, result));
                vertices.add(buffer.array());
            }
            sortedQuads(digest, vertices);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static String meshDigest(SkinnedMesh mesh) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        for (SkinnedMesh.Surface surface : mesh.surfaces()) {
            digest.update(String.valueOf(surface.bone()).getBytes(StandardCharsets.UTF_8));
            digest.update((byte) (surface.outer() ? 1 : 0));
            digest.update(surface.part().getBytes(StandardCharsets.UTF_8));
            List<byte[]> vertices = new ArrayList<>();
            for (SkinnedMesh.Vertex vertex : surface.vertices()) {
                ByteBuffer buffer = ByteBuffer.allocate(4 * (8 + vertex.weights().length));
                buffer.putFloat(vertex.position().x()).putFloat(vertex.position().y()).putFloat(vertex.position().z());
                buffer.putFloat(vertex.normal().x()).putFloat(vertex.normal().y()).putFloat(vertex.normal().z());
                buffer.putFloat(vertex.u()).putFloat(vertex.v());
                for (float weight : vertex.weights()) {
                    buffer.putFloat(weight);
                }
                vertices.add(buffer.array());
            }
            sortedQuads(digest, vertices);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static void matrix(MessageDigest digest, Matrix4f matrix) {
        ByteBuffer buffer = ByteBuffer.allocate(4 * 16);
        for (float value : matrix.get(new float[16])) {
            buffer.putFloat(value);
        }
        digest.update(buffer.array());
    }

    private static void put(ByteBuffer buffer, Vector3f value) {
        buffer.putFloat(value.x).putFloat(value.y).putFloat(value.z);
    }
    /** 一个面的四边形按字节排序后再摘要：方块各面的烘焙顺序来自 JDK 不可变表，每次启动随机，和画出来的东西无关。 */
    private static void sortedQuads(MessageDigest digest, List<byte[]> vertices) {
        List<byte[]> quads = new ArrayList<>();
        for (int i = 0; i < vertices.size(); i += 4) {
            ByteBuffer quad = ByteBuffer.allocate(vertices.get(i).length * 4);
            for (int j = i; j < i + 4; j++) {
                quad.put(vertices.get(j));
            }
            quads.add(quad.array());
        }
        quads.sort(java.util.Arrays::compare);
        for (byte[] quad : quads) {
            digest.update(quad);
        }
    }

}
