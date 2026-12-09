package dev.kizuna.playeranimation.client;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import dev.kizuna.playeranimation.model.BoneId;
import dev.kizuna.playeranimation.model.Skeleton;
import dev.kizuna.playeranimation.model.SkinnedMesh;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.player.PlayerModel;
import org.junit.jupiter.api.Test;

/** 袍子盖胸甲（12-07 方案）：躯干外层比玩家宽时胸甲往外推，玩家等 4 深骨架一个顶点都不动。 */
class RobeArmorMeshTest {
    private static final Path GEOMETRY = Path.of(
            "src/main/resources/assets/kizuna_players_animation/geo/player_skeleton.geo.json");
    private static final String CLASSIC = "geometry.player.classic";
    private static final float EPSILON = 1e-4f;

    private static JsonObject classic(JsonObject document) {
        for (JsonElement element : document.getAsJsonArray("minecraft:geometry")) {
            JsonObject candidate = element.getAsJsonObject();
            if (CLASSIC.equals(candidate.getAsJsonObject("description").get("identifier").getAsString())) {
                return candidate;
            }
        }
        throw new AssertionError(CLASSIC);
    }

    /** 照村民几何：躯干 6 深，外层是膨胀 0.5 的袍子（9×7）。 */
    private static Skeleton robed() throws Exception {
        JsonObject document = JsonParser.parseString(Files.readString(GEOMETRY)).getAsJsonObject();
        for (JsonElement element : classic(document).getAsJsonArray("bones")) {
            JsonObject bone = element.getAsJsonObject();
            String name = bone.get("name").getAsString();
            if (!List.of("pelvis", "waist", "chest").contains(name)) {
                continue;
            }
            for (JsonElement raw : bone.getAsJsonArray("cubes")) {
                JsonObject cube = raw.getAsJsonObject();
                JsonArray origin = cube.getAsJsonArray("origin");
                origin.set(2, new JsonPrimitive(-3));
                cube.getAsJsonArray("size").set(2, new JsonPrimitive(6));
                if (cube.has("inflate")) {
                    cube.addProperty("inflate", 0.5f);
                }
            }
        }
        return Skeleton.parseEntity(document, CLASSIC);
    }

    private static Skeleton player() throws Exception {
        return Skeleton.parseEntity(JsonParser.parseString(Files.readString(GEOMETRY)).getAsJsonObject(), CLASSIC);
    }

    private static List<HumanoidModel<?>> slots() {
        var set = PlayerModel.createArmorMeshSet(new CubeDeformation(0.5f), new CubeDeformation(1))
                .map(mesh -> new PlayerModel(LayerDefinition.create(mesh, 64, 32).bakeRoot(), false));
        return List.of(set.head(), set.chest(), set.legs(), set.feet());
    }

    private static float[] bounds(ArmorMesh mesh, BoneId region) {
        float[] result = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE,
                -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (SkinnedMesh.Surface surface : mesh.surfaces()) {
            if (surface.bone() != region || surface.outer()) {
                continue;
            }
            for (SkinnedMesh.Vertex vertex : surface.vertices()) {
                for (int axis = 0; axis < 3; axis++) {
                    result[axis] = Math.min(result[axis], vertex.position().axis(axis));
                    result[axis + 3] = Math.max(result[axis + 3], vertex.position().axis(axis));
                }
            }
        }
        return result;
    }

    @Test
    void playerChestplateKeepsVanillaShell() throws Exception {
        var skeleton = player();
        var chest = new ArmorMesh(slots().get(1), new PlayerAssets.Model(skeleton, new SkinnedMesh(skeleton)));
        float[] box = bounds(chest, BoneId.PELVIS);
        // 原版胸甲：身体 8×12×4 外扩 1。
        assertArrayEquals(new float[]{-5, -3, 5, 3}, new float[]{box[0], box[2], box[3], box[5]}, EPSILON);
    }

    @Test
    void robedTorsoPushesChestplateAndLeggingsOutsideTheRobe() throws Exception {
        var skeleton = robed();
        var model = new PlayerAssets.Model(skeleton, new SkinnedMesh(skeleton));
        var plain = player();
        var plainModel = new PlayerAssets.Model(plain, new SkinnedMesh(plain));
        float[] chest = bounds(new ArmorMesh(slots().get(1), model), BoneId.PELVIS);
        float[] legs = bounds(new ArmorMesh(slots().get(2), model), BoneId.PELVIS);
        float[] plainChest = bounds(new ArmorMesh(slots().get(1), plainModel), BoneId.PELVIS);
        // 袍子到 x ±4.5、z ±3.5，比玩家外层（±4.25、±2.25）多 0.25、1.25：胸甲 ±5.25、±4.25，护腿腰 ±4.75、±3.75。
        assertArrayEquals(new float[]{-5.25f, -4.25f, 5.25f, 4.25f},
                new float[]{chest[0], chest[2], chest[3], chest[5]}, EPSILON);
        assertArrayEquals(new float[]{-4.75f, -3.75f, 4.75f, 3.75f},
                new float[]{legs[0], legs[2], legs[3], legs[5]}, EPSILON);
        // 竖直方向不跟袍子走：胸甲不被拉长。
        assertEquals(plainChest[1], chest[1], EPSILON);
        assertEquals(plainChest[4], chest[4], EPSILON);
    }

    @Test
    void robeDoesNotMoveHelmetArmsOrBoots() throws Exception {
        var skeleton = robed();
        var model = new PlayerAssets.Model(skeleton, new SkinnedMesh(skeleton));
        var plain = player();
        var plainModel = new PlayerAssets.Model(plain, new SkinnedMesh(plain));
        for (HumanoidModel<?> slot : slots()) {
            var robed = new ArmorMesh(slot, model);
            var vanilla = new ArmorMesh(slot, plainModel);
            for (BoneId region : new BoneId[]{BoneId.HEAD, BoneId.R_UPPER_ARM, BoneId.L_UPPER_ARM,
                    BoneId.R_THIGH, BoneId.L_THIGH}) {
                assertArrayEquals(bounds(vanilla, region), bounds(robed, region), EPSILON, region.toString());
            }
        }
    }
}
