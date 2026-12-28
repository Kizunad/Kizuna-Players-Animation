package dev.kizuna.playeranimation.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.kizuna.playeranimation.animation.AnimationClip;
import dev.kizuna.playeranimation.animation.AnimationEntry;
import dev.kizuna.playeranimation.animation.JsonInput;
import dev.kizuna.playeranimation.model.Skeleton;
import dev.kizuna.playeranimation.model.SkinnedMesh;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

public final class PlayerAssets implements ResourceManagerReloadListener {
    public record Model(Skeleton skeleton, SkinnedMesh mesh) { }
    private Model classic;
    private Model slim;
    private Map<String, AnimationEntry> animations = Map.of();

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(PlayerAnimationClient.ID, path);
    }

    public Model model(boolean thinArms) {
        return thinArms ? slim : classic;
    }

    public Map<String, AnimationEntry> animations() { return animations; }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        // 热重载原子替换资源；失败时清空旧播放，避免跨版本骨架数据混用。
        PlayerAnimationClient.PLAYBACK.clear();
        ArmorMesh.clearCache();
        // 网格和骨架要重建了，提交段出过错而黏在原版上的实体重新试一次 PA。
        RenderGuard.releaseStuck();
        classic = null;
        slim = null;
        animations = Map.of();
        Identifier geometryId = id("geo/player_skeleton.geo.json");
        Identifier indexId = id("player_anim_index.json");
        if (manager.getResource(geometryId).isEmpty() && manager.getResource(indexId).isEmpty()) {
            PlayerAnimationClient.LOG.info("尚未提供玩家骨架和动画资源，保留原版玩家渲染");
            return;
        }
        try {
            JsonObject geometry = read(manager, geometryId);
            Skeleton classicSkeleton = Skeleton.parse(geometry, "geometry.player.classic");
            Skeleton slimSkeleton = Skeleton.parse(geometry, "geometry.player.slim");
            Model newClassic = new Model(classicSkeleton, new SkinnedMesh(classicSkeleton));
            Model newSlim = new Model(slimSkeleton, new SkinnedMesh(slimSkeleton));
            Map<String, AnimationEntry> entries = new LinkedHashMap<>();
            // 文件的 JSON 树比剪辑大得多，两千多份一起留着要 2 GB 以上：转成剪辑就丢，只留手上这一份，
            // 索引里挨着的几个动作写在同一个文件里时不重读。
            Identifier heldId = null;
            JsonObject held = null;
            JsonObject index = read(manager, indexId);
            for (var element : JsonInput.array(index, "animations")) {
                JsonObject raw = element.getAsJsonObject();
                String name = JsonInput.string(raw, "id");
                Identifier file = id(JsonInput.string(raw, "file"));
                if (!file.equals(heldId)) {
                    held = null;
                    held = read(manager, file);
                    heldId = file;
                }
                AnimationClip clip = AnimationClip.parse(held,
                        "animation." + PlayerAnimationClient.ID + ".player." + name,
                        message -> PlayerAnimationClient.LOG.error("{} [{}]: {}", file, name, message),
                        AnimationEntry.rigOf(raw));
                AnimationEntry entry = AnimationEntry.parse(raw, clip);
                if (entries.put(name, entry) != null) {
                    throw new IllegalArgumentException("动画 id 重复: " + name);
                }
            }
            classic = newClassic;
            slim = newSlim;
            animations = Map.copyOf(entries);
            PlayerAnimationClient.LOG.info("已加载玩家双体型骨架与 {} 个动画", animations.size());
        } catch (IOException | JsonParseException | IllegalArgumentException | IllegalStateException exception) {
            PlayerAnimationClient.LOG.error("玩家资源加载失败 [{} / {}]，已停用自定义玩家渲染", geometryId, indexId, exception);
        }
    }

    private static JsonObject read(ResourceManager manager, Identifier id) throws IOException {
        // Reader 与资源生命周期在加载边界关闭，不在渲染线程持有文件句柄。
        try (var reader = manager.getResourceOrThrow(id).openAsReader()) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
