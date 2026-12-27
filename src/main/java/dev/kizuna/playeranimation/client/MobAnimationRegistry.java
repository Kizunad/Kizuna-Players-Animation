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

    /** 穿在本体外面的一件（鞍、笼头）：自己的几何，用本体的骨矩阵。 */
    public record Layer(String geometryId, Skeleton skeleton, SkinnedMesh mesh) {
        /** 骨架和每根骨的枢轴都一样，才能直接用这具本体的骨矩阵。 */
        public boolean fits(Skeleton body) {
            return body.layout() == skeleton.layout() && misfit(body, skeleton) == null;
        }
    }

    private static final Map<Identifier, Model> ENTITY_MODELS = new HashMap<>();
    /** 按几何 ID 记住每份注册过的几何，供单个实体绑定。 */
    private static final Map<String, Model> GEOMETRIES = new HashMap<>();
    /** 单个实体（客户端实体 ID）绑定的几何，优先于按实体类型的几何。 */
    private static final Map<Integer, Model> ENTITY_BINDINGS = new HashMap<>();

    /** 按贴图认的附加层。 */
    private static final Map<Identifier, Layer> LAYERS = new HashMap<>();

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

    /** 登记一件附加层：{@code bodyIds} 都要注册过，骨架相同、枢轴逐根一致，有一份不合就整条拒收。 */
    public static void registerLayer(String texture, String geometryId, byte[] geometryJson, List<String> bodyIds) {
        Identifier key = Identifier.tryParse(texture);
        if (texture.isBlank() || key == null) {
            throw new IllegalArgumentException("附加层的贴图 ID 不合法: " + texture);
        }
        if (geometryId.isBlank() || geometryJson.length == 0 || bodyIds.isEmpty()) {
            throw new IllegalArgumentException("附加层缺少几何 ID、JSON 或本体");
        }
        List<Skeleton> bodies = new ArrayList<>();
        for (String id : bodyIds) {
            Model body = GEOMETRIES.get(id);
            if (body == null) {
                throw new IllegalArgumentException("本体几何没有注册过: " + id);
            }
            bodies.add(body.body().skeleton());
        }
        var json = JsonParser.parseString(new String(geometryJson, StandardCharsets.UTF_8)).getAsJsonObject();
        Skeleton skeleton = Skeleton.parseEntity(json, geometryId, bodies.getFirst().layout());
        for (int index = 0; index < bodies.size(); index++) {
            Skeleton body = bodies.get(index);
            if (body.layout() != skeleton.layout()) {
                throw new IllegalArgumentException("几份本体的骨架不同: " + bodyIds.get(index));
            }
            String bone = misfit(body, skeleton);
            if (bone != null) {
                throw new IllegalArgumentException("附加层枢轴与本体 " + bodyIds.get(index) + " 不同: " + bone);
            }
        }
        LAYERS.put(key, new Layer(geometryId, skeleton, SkinnedMesh.rigid(skeleton)));
    }

    static Model geometry(String geometryId) {
        return GEOMETRIES.get(geometryId);
    }

    /** 这张贴图登记过的附加层；没登记过返回 null。 */
    public static Layer layer(Identifier texture) {
        return LAYERS.get(texture);
    }

    /** 第一根枢轴不一致的骨名；都一致返回 null。两份几何的骨架必须相同。 */
    private static String misfit(Skeleton body, Skeleton layer) {
        for (var bone : body.bones()) {
            if (!bone.pivot().equals(layer.bone(bone.id()).pivot())) {
                return bone.id().key();
            }
        }
        return null;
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
            String bone = misfit(skeleton, overlaySkeleton);
            if (bone != null) {
                throw new IllegalArgumentException("外层枢轴与本体不同: " + bone);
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
