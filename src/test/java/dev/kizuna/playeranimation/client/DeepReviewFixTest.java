package dev.kizuna.playeranimation.client;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.kizuna.playeranimation.animation.AnimationPlayer;
import dev.kizuna.playeranimation.model.Skeleton;
import dev.kizuna.playeranimation.model.SkinnedMesh;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.world.entity.HumanoidArm;
import org.junit.jupiter.api.Test;

/** 12-04 云端深审 D4（cloud-deep-D4-pa-20261204.md）重 1–4、中 7–9 的回归测试。 */
class DeepReviewFixTest {
    private static final Path GEOMETRY = Path.of("src/main/resources/assets/kizuna_players_animation/geo/player_skeleton.geo.json");
    private static final String CLASSIC = "geometry.player.classic";
    private static final String SLIM = "geometry.player.slim";

    private static JsonObject document() throws Exception {
        return JsonParser.parseString(Files.readString(GEOMETRY)).getAsJsonObject();
    }

    private static JsonObject geometry(JsonObject document, String identifier) {
        for (JsonElement element : document.getAsJsonArray("minecraft:geometry")) {
            JsonObject candidate = element.getAsJsonObject();
            if (identifier.equals(candidate.getAsJsonObject("description").get("identifier").getAsString())) {
                return candidate;
            }
        }
        throw new AssertionError(identifier);
    }

    private static JsonArray cubes(JsonObject document, String bone) {
        for (JsonElement element : geometry(document, CLASSIC).getAsJsonArray("bones")) {
            JsonObject raw = element.getAsJsonObject();
            if (bone.equals(raw.get("name").getAsString())) {
                return raw.getAsJsonArray("cubes");
            }
        }
        throw new AssertionError(bone);
    }

    private static JsonArray vector(float x, float y, float z) {
        JsonArray array = new JsonArray();
        array.add(x);
        array.add(y);
        array.add(z);
        return array;
    }

    private static PlayerAssets.Model model(Skeleton skeleton) {
        return new PlayerAssets.Model(skeleton, new SkinnedMesh(skeleton));
    }

    private static HumanoidModel<?> armorHead() {
        return PlayerModel.createArmorMeshSet(new CubeDeformation(0.5f), new CubeDeformation(1))
                .map(mesh -> new PlayerModel(LayerDefinition.create(mesh, 64, 32).bakeRoot(), false)).head();
    }

    // 重 1：部件路径对不上原版模型时，渲染线程不能抛异常。

    @Test
    void emptyPartPathOnVillagerStyleRootIsVisible() {
        ModelPart root = new ModelPart(List.of(), Map.of("head", new ModelPart(List.of(), Map.of())));
        assertTrue(assertDoesNotThrow(() -> MobAnimationRenderer.visible(root, "")));
    }

    @Test
    void missingPartUnderVillagerStyleRootDoesNotThrow() {
        ModelPart head = new ModelPart(List.of(), Map.of());
        ModelPart root = new ModelPart(List.of(), Map.of("head", head));
        // 原版模型里没有这个节点，就没有原版开关可跟：只看已有祖先的显隐。
        assertTrue(assertDoesNotThrow(() -> MobAnimationRenderer.visible(root, "head/left_ear")));
        assertTrue(assertDoesNotThrow(() -> MobAnimationRenderer.visible(root, "nose")));
        head.visible = false;
        assertFalse(MobAnimationRenderer.visible(root, "head/left_ear"));
    }

    @Test
    void missingPartUnderHumanoidDoesNotThrow() {
        HumanoidModel<?> zombie = new HumanoidModel<>(LayerDefinition.create(
                HumanoidModel.createMesh(CubeDeformation.NONE, 0), 64, 64).bakeRoot());
        // 猪灵几何绑到僵尸上：head 下没有 left_ear。
        assertTrue(assertDoesNotThrow(() -> MobAnimationRenderer.visible(zombie, "head/left_ear")));
        zombie.head.visible = false;
        assertFalse(MobAnimationRenderer.visible(zombie, "head/left_ear"));
    }

    // 重 2：索引缺矛剪辑时不 NPE，也不留下播放实例。

    @Test
    void missingSpearClipIsSkipped() {
        AnimationPlayer playback = new AnimationPlayer();
        assertDoesNotThrow(() -> SpearPoses.sample(playback, Map.of(), "spear_charge", 0.5f, HumanoidArm.RIGHT, 1));
        assertTrue(playback.active(1).isEmpty());
    }

    // 重 3：某个皮肤区没有 inflate=0 的方块时，盔甲烘焙不 NPE。

    @Test
    void armorBakesWhenRegionHasOnlyInflatedCubes() throws Exception {
        JsonObject document = document();
        for (JsonElement cube : cubes(document, "head")) {
            cube.getAsJsonObject().addProperty("inflate", 0.5f);
        }
        Skeleton skeleton = Skeleton.parseEntity(document, CLASSIC);
        ArmorMesh mesh = assertDoesNotThrow(() -> new ArmorMesh(armorHead(), model(skeleton)));
        for (SkinnedMesh.Surface surface : mesh.surfaces()) {
            for (SkinnedMesh.Vertex vertex : surface.vertices()) {
                assertTrue(Float.isFinite(vertex.position().x()) && Float.isFinite(vertex.position().y())
                        && Float.isFinite(vertex.position().z()));
            }
        }
    }

    // 中 8：同一盔甲模型轮流配两种骨架，不每帧重烘。

    @Test
    void armorCacheKeepsOneMeshPerSkeleton() throws Exception {
        JsonObject document = document();
        PlayerAssets.Model classic = model(Skeleton.parse(document, CLASSIC));
        PlayerAssets.Model slim = model(Skeleton.parse(document, SLIM));
        HumanoidModel<?> armor = armorHead();
        ArmorMesh.clearCache();
        ArmorMesh first = ArmorMesh.cached(armor, classic);
        ArmorMesh other = ArmorMesh.cached(armor, slim);
        assertSame(first, ArmorMesh.cached(armor, classic));
        assertSame(other, ArmorMesh.cached(armor, slim));
        ArmorMesh.clearCache();
    }

    // 重 4：方块尺寸和整份几何的格点数有上限，加载时就拒。

    @Test
    void hugeCubeIsRejectedAtParse() throws Exception {
        JsonObject document = document();
        cubes(document, "head").get(0).getAsJsonObject().add("size", vector(100000, 8, 8));
        assertThrows(IllegalArgumentException.class, () -> Skeleton.parseEntity(document, CLASSIC));
    }

    @Test
    void tooManyGridPointsAreRejectedAtParse() throws Exception {
        JsonObject document = document();
        JsonArray head = cubes(document, "head");
        JsonObject template = head.get(0).getAsJsonObject();
        for (int i = 0; i < 400; i++) {
            JsonObject copy = template.deepCopy();
            copy.add("size", vector(64, 64, 64));
            head.add(copy);
        }
        assertThrows(IllegalArgumentException.class, () -> Skeleton.parseEntity(document, CLASSIC));
    }

    // 中 9：膨胀边界有一轴为 0 时加载就拒，不出 NaN 顶点。

    @Test
    void zeroInflateBoundsAxisIsRejectedAtParse() throws Exception {
        JsonObject document = document();
        JsonObject cube = cubes(document, "head").get(0).getAsJsonObject();
        cube.addProperty("inflate", 0.5f);
        cube.add("inflate_origin", cube.get("origin").deepCopy());
        cube.add("inflate_size", vector(8, 0, 8));
        assertThrows(IllegalArgumentException.class, () -> new SkinnedMesh(Skeleton.parseEntity(document, CLASSIC)));
    }

    @Test
    void shippedGeometriesStayWithinLimits() throws Exception {
        JsonObject document = document();
        assertEquals(dev.kizuna.playeranimation.model.BoneId.ALL.length, Skeleton.parse(document, CLASSIC).bones().size());
        assertDoesNotThrow(() -> Skeleton.parse(document, SLIM));
    }
}
