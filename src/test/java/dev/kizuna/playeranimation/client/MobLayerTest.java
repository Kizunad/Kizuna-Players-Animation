package dev.kizuna.playeranimation.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.kizuna.playeranimation.model.Pose;
import dev.kizuna.playeranimation.model.QuadBoneId;
import dev.kizuna.playeranimation.model.Rig;
import dev.kizuna.playeranimation.model.RigLayout;
import dev.kizuna.playeranimation.model.Vec3;
import dev.kizuna.playeranimation.protocol.pb.EntityAnimationProtocol.EntityAnimationRequest;
import dev.kizuna.playeranimation.protocol.pb.EntityAnimationProtocol.RegisterLayer;
import java.io.InputStreamReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** 附加层（鞍一类）：按贴图登记、拒收、和本体同一套骨矩阵、几件叠穿互不串。 */
class MobLayerTest {
    private static final String BODY = "geometry.test.quadruped";
    private static final Identifier SADDLE = Identifier.parse("test:textures/entity/tack/saddle.png");
    private static final Identifier BRIDLE = Identifier.parse("test:textures/entity/tack/bridle.png");

    @BeforeAll
    static void registerBody() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        for (String id : List.of(BODY, "geometry.test.twin", "geometry.test.taller")) {
            JsonObject document = document(id);
            if (id.endsWith("taller")) {
                bone(document, "head").getAsJsonArray("pivot").set(1, new com.google.gson.JsonPrimitive(18.5));
            }
            MobAnimationRegistry.register(new MobAnimationRegistry.Registration(id, bytes(document), List.of(), "",
                    RigLayout.QUADRUPED));
        }
    }

    @Test
    void layerFitsEveryListedBodyOrIsRefused() throws Exception {
        byte[] saddle = bytes(piece("geometry.test.saddle", "chest"));
        String texture = "test:textures/entity/tack/refused.png";
        MobAnimationRegistry.registerLayer(SADDLE.toString(), "geometry.test.saddle", saddle,
                List.of(BODY, "geometry.test.twin"));
        assertNotNull(MobAnimationRegistry.layer(SADDLE));
        var misfit = assertThrows(IllegalArgumentException.class, () -> MobAnimationRegistry.registerLayer(texture,
                "geometry.test.saddle", saddle, List.of(BODY, "geometry.test.taller")));
        assertTrue(misfit.getMessage().contains("geometry.test.taller") && misfit.getMessage().contains("head"),
                misfit.getMessage());
        assertThrows(IllegalArgumentException.class, () -> MobAnimationRegistry.registerLayer(texture,
                "geometry.test.saddle", saddle, List.of(BODY, "geometry.test.unknown")));
        assertThrows(IllegalArgumentException.class, () -> MobAnimationRegistry.registerLayer(texture,
                "geometry.test.saddle", saddle, List.of()));
        assertThrows(IllegalArgumentException.class, () -> MobAnimationRegistry.registerLayer("Not An Id",
                "geometry.test.saddle", saddle, List.of(BODY)));
        assertNull(MobAnimationRegistry.layer(Identifier.parse(texture)), "拒收的不能留下");
    }

    @Test
    void eachTextureDrawsItsOwnPieceOnTheBodysBones() throws Exception {
        MobAnimationRegistry.registerLayer(SADDLE.toString(), "geometry.test.saddle",
                bytes(piece("geometry.test.saddle", "chest")), List.of(BODY));
        MobAnimationRegistry.registerLayer(BRIDLE.toString(), "geometry.test.bridle",
                bytes(piece("geometry.test.bridle", "head")), List.of(BODY));
        Pose[] pose = Rig.zeroPose(RigLayout.QUADRUPED);
        pose[QuadBoneId.HEAD.index()] = new Pose(Vec3.ZERO, new Vec3(40, 0, 0));
        EntityFrame rest = frame(BODY, Rig.zeroPose(RigLayout.QUADRUPED));
        EntityFrame nod = frame(BODY, pose);
        assertEquals(0, farthest(draw(rest, SADDLE), draw(nod, SADDLE)), 1e-5, "低头时鞍不动");
        assertTrue(farthest(draw(rest, BRIDLE), draw(nod, BRIDLE)) > 0.1, "低头时笼头跟着头走");
        // 每块都是整块跟骨走，和直接用头的矩阵变换一致。
        Matrix4f head = nod.pose().matrices()[QuadBoneId.HEAD.index()];
        List<Vector3f> still = draw(rest, BRIDLE);
        List<Vector3f> moved = draw(nod, BRIDLE);
        for (int i = 0; i < still.size(); i++) {
            Vector3f pixel = new Vector3f(still.get(i).x * 16, 24 - still.get(i).y * 16, still.get(i).z * 16);
            head.transformPosition(pixel);
            assertEquals(0, new Vector3f(pixel.x / 16, (24 - pixel.y) / 16, pixel.z / 16).distance(moved.get(i)), 1e-4);
        }
        // 没登记过的贴图照旧画本体的外层（这里没有外层，就是本体网格）。
        assertTrue(draw(rest, Identifier.parse("test:textures/entity/eyes.png")).size() > still.size());
    }

    @Test
    void pieceIsNotDrawnOnABodyWithOtherPivots() throws Exception {
        MobAnimationRegistry.registerLayer(SADDLE.toString(), "geometry.test.saddle",
                bytes(piece("geometry.test.saddle", "chest")), List.of(BODY));
        assertEquals(0, draw(frame("geometry.test.taller", Rig.zeroPose(RigLayout.QUADRUPED)), SADDLE).size());
    }

    /** 挨着的方块不当关节：前躯那块正好贴着后躯那块，也只跟前躯。 */
    @Test
    void touchingBlocksStayRigid() throws Exception {
        MobAnimationRegistry.registerLayer(SADDLE.toString(), "geometry.test.saddle",
                bytes(document("geometry.test.saddle")), List.of(BODY));
        for (var surface : MobAnimationRegistry.layer(SADDLE).mesh().surfaces()) {
            for (var vertex : surface.vertices()) {
                assertEquals(1, vertex.weights()[surface.bone().index()], surface.bone().key());
            }
        }
    }

    @Test
    void protocolNumbers() {
        assertEquals(8, EntityAnimationRequest.getDescriptor().findFieldByName("register_layer").getNumber());
        assertTrue(RegisterLayer.getDescriptor().findFieldByName("body_geometry_id").isRepeated());
    }

    private static EntityFrame frame(String body, Pose[] pose) {
        var model = MobAnimationRegistry.geometry(body);
        return EntityFrame.mob(new PlayerMeshRenderer.Frame(model.body(), Rig.matrices(model.body().skeleton(), pose)),
                new EntityFrame.MobParts(model.overlay(), List.of(), null));
    }

    private static List<Vector3f> draw(EntityFrame frame, Identifier texture) {
        RenderType type = RenderTypes.entityCutout(texture);
        frame.registerOverlay(null, type, texture);
        List<Vector3f> points = new ArrayList<>();
        var buffer = (VertexConsumer) Proxy.newProxyInstance(MobLayerTest.class.getClassLoader(),
                new Class<?>[] {VertexConsumer.class}, (self, method, args) -> {
                    if (method.getName().equals("addVertex")) {
                        points.add(new Vector3f((float) args[0], (float) args[1], (float) args[2]));
                    }
                    return method.getReturnType() == void.class ? null : self;
                });
        assertTrue(frame.draw(null, type, new PoseStack(), buffer, 0, 0, -1));
        return points;
    }

    private static double farthest(List<Vector3f> a, List<Vector3f> b) {
        assertEquals(a.size(), b.size());
        double most = 0;
        for (int i = 0; i < a.size(); i++) {
            most = Math.max(most, a.get(i).distance(b.get(i)));
        }
        return most;
    }

    /** 只留一根骨上的方块。 */
    private static JsonObject piece(String id, String kept) throws Exception {
        JsonObject document = document(id);
        for (var bone : document.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones")) {
            if (!bone.getAsJsonObject().get("name").getAsString().equals(kept)) {
                bone.getAsJsonObject().remove("cubes");
            }
        }
        return document;
    }

    private static JsonObject bone(JsonObject document, String name) {
        for (var bone : document.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones")) {
            if (bone.getAsJsonObject().get("name").getAsString().equals(name)) {
                return bone.getAsJsonObject();
            }
        }
        throw new AssertionError(name);
    }

    private static JsonObject document(String id) throws Exception {
        try (var reader = new InputStreamReader(MobLayerTest.class.getResourceAsStream("/quadruped_test.geo.json"),
                StandardCharsets.UTF_8)) {
            JsonObject document = JsonParser.parseReader(reader).getAsJsonObject();
            document.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonObject("description")
                    .addProperty("identifier", id);
            return document;
        }
    }

    private static byte[] bytes(JsonObject document) {
        return document.toString().getBytes(StandardCharsets.UTF_8);
    }
}
