package dev.kizuna.playeranimation.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.kizuna.playeranimation.model.RigLayout;
import dev.kizuna.playeranimation.model.Skeleton;
import dev.kizuna.playeranimation.model.SkinnedMesh;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;

/** PA 内部保存附属注册的实体几何；注册内容只在客户端渲染线程使用。 */
public final class MobAnimationRegistry {
    public record Model(PlayerAssets.Model body, SkinnedMesh overlay) {
        public RigLayout rig() {
            return body.skeleton().layout();
        }
    }

    private static final Map<Identifier, Model> ENTITY_MODELS = new HashMap<>();
    /** 按几何 ID 记住每份注册过的几何，供单个实体绑定。 */
    private static final Map<String, Model> GEOMETRIES = new HashMap<>();
    /** 单个实体（客户端实体 ID）绑定的几何，优先于按实体类型的几何。 */
    private static final Map<Integer, Model> ENTITY_BINDINGS = new HashMap<>();

    private MobAnimationRegistry() { }

    public record Registration(String geometryId, byte[] geometryJson, List<String> entityTypes,
                               String overlayGeometryId, RigLayout rig) {
        public Registration(String geometryId, byte[] geometryJson, List<String> entityTypes,
                            String overlayGeometryId) {
            this(geometryId, geometryJson, entityTypes, overlayGeometryId, RigLayout.HUMANOID);
        }
    }

    public static void register(Registration registration) {
        String geometryId = registration.geometryId();
        byte[] geometryJson = registration.geometryJson();
        if (geometryId == null || geometryId.isBlank() || geometryJson.length == 0) {
            throw new IllegalArgumentException("几何注册缺少 ID 或 JSON");
        }
        String document = new String(geometryJson, StandardCharsets.UTF_8);
        var json = JsonParser.parseString(document).getAsJsonObject();
        Skeleton skeleton = Skeleton.parseEntity(json, geometryId, registration.rig());
        SkinnedMesh mesh = new SkinnedMesh(skeleton);
        SkinnedMesh overlay = overlay(json, skeleton, mesh, registration.overlayGeometryId());
        Model model = new Model(new PlayerAssets.Model(skeleton, mesh), overlay);
        // 先完成全部校验再替换绑定，失败的注册不能留下半份实体映射。
        List<Identifier> entityTypes = new ArrayList<>();
        for (String type : registration.entityTypes()) {
            Identifier identifier = Identifier.tryParse(type);
            if (identifier == null || !BuiltInRegistries.ENTITY_TYPE.containsKey(identifier)) {
                throw new IllegalArgumentException("未知实体类型: " + type);
            }
            entityTypes.add(identifier);
        }
        for (Identifier type : entityTypes) {
            ENTITY_MODELS.put(type, model);
        }
        GEOMETRIES.put(geometryId, model);
    }

    /** 把单个实体绑到一份已注册的几何；geometryId 为空就解除。没注册过的几何报错，不留半份绑定。 */
    public static void bind(int entityId, String geometryId) {
        if (geometryId == null || geometryId.isEmpty()) {
            ENTITY_BINDINGS.remove(entityId);
            return;
        }
        Model model = GEOMETRIES.get(geometryId);
        if (model == null) {
            throw new IllegalArgumentException("几何没有注册过: " + geometryId);
        }
        ENTITY_BINDINGS.put(entityId, model);
    }

    /** 断线时清掉全部单实体绑定：实体 ID 只在一次连接里有意义。 */
    public static void clearBindings() {
        ENTITY_BINDINGS.clear();
    }

    private static SkinnedMesh overlay(JsonObject json, Skeleton skeleton, SkinnedMesh mesh,
                                       String overlayId) {
        // 外层使用本体同一帧的骨矩阵，绑定枢轴必须一致。
        if (!overlayId.isEmpty()) {
            Skeleton overlaySkeleton = Skeleton.parseEntity(json, overlayId, skeleton.layout());
            for (var bone : skeleton.bones()) {
                if (!bone.pivot().equals(overlaySkeleton.bone(bone.id()).pivot())) {
                    throw new IllegalArgumentException("外层枢轴与本体不同: " + bone.id().key());
                }
            }
            return new SkinnedMesh(overlaySkeleton);
        }
        return mesh;
    }

    public static Model model(LivingEntity entity) {
        Model bound = ENTITY_BINDINGS.get(entity.getId());
        if (bound != null) {
            return bound;
        }
        Identifier type = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        return ENTITY_MODELS.get(type);
    }
}
