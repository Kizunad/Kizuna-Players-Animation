package dev.kizuna.playeranimation.animation;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.kizuna.playeranimation.model.Vec3;
import java.util.Set;

/**
 * 索引 fpv_offset：全身第一人称里把两臂、手里的东西、两腿整段平移进画面（docs/asset-contract.md「索引条目」）。
 * 平视时手、膝贴着镜头又低于视野下沿，照第三人称的位置画什么也看不到。只挪本地第一人称这一趟画的身体，
 * 第三人称、别人看到的和碰撞都不动。键与 item_offset 同一约定（Blockbench 像素，smoothstep 缓动）；没写的一组为 null，不挪。
 * items 是手里的东西相对手再挪多少（提在拳下的桶平视时全被手挡住）。
 */
public record FirstPersonOffset(ItemRotation arms, ItemRotation items, ItemRotation legs) {
    private static final Set<String> GROUPS = Set.of("arms", "items", "legs");

    public Vec3 arms(float time) {
        return sample(arms, time);
    }

    public Vec3 items(float time) {
        return sample(items, time);
    }

    public Vec3 legs(float time) {
        return sample(legs, time);
    }

    private static Vec3 sample(ItemRotation track, float time) {
        if (track == null) {
            return Vec3.ZERO;
        }
        return track.sample(time);
    }

    static FirstPersonOffset parse(JsonElement raw, float duration) {
        if (!(raw instanceof JsonObject groups) || groups.isEmpty() || !GROUPS.containsAll(groups.keySet())) {
            throw new IllegalArgumentException("fpv_offset 必须是 {\"arms\": 键, \"items\": 键, \"legs\": 键}，至少写一组");
        }
        return new FirstPersonOffset(group(groups, "arms", duration), group(groups, "items", duration),
                group(groups, "legs", duration));
    }

    private static ItemRotation group(JsonObject groups, String name, float duration) {
        if (!groups.has(name)) {
            return null;
        }
        return ItemRotation.parse(groups.get(name), duration, "fpv_offset." + name);
    }
}
