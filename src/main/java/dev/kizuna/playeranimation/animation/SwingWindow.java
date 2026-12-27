package dev.kizuna.playeranimation.animation;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 索引 swings 的一段挥击（剪辑秒，docs/asset-contract.md「索引条目」）：哪个部位在这段时间里挥过去、挥得轻还是重。
 * 客户端在这段时间里给这个部位画风痕、起挥时放破风声。时段是从剪辑里量出来的（测试 SwingWindowsContractTest 核对）。
 * trailStart、trailEnd 是只画风痕的那一截（索引 trail，不写就是整段）：普攻从起手到归位都算挥击，
 * 破风声跟着起手响，风痕只该画劈下去的那一截。
 */
public record SwingWindow(float start, float end, Part part, Weight weight, float trailStart, float trailEnd) {
    /** MAIN、OFF 是主手、副手里的兵器（手里有东西才算）；其余是空着的手和脚。左右按右撇子写，镜像播放时对调。 */
    public enum Part { MAIN, OFF, R_HAND, L_HAND, R_FOOT, L_FOOT }

    public enum Weight { LIGHT, HEAVY }

    public SwingWindow(float start, float end, Part part, Weight weight) {
        this(start, end, part, weight, start, end);
    }

    public boolean contains(float time) {
        return time >= start && time <= end;
    }

    /** 这一刻要不要画风痕。 */
    public boolean trails(float time) {
        return time >= trailStart && time <= trailEnd;
    }

    public static List<SwingWindow> parse(JsonElement raw, float duration) {
        // 非空数组；每段有 start、end、part、weight，可以另有 trail，在剪辑内、按起点先后排列。不同部位的时段可以重叠。
        if (raw == null || !raw.isJsonArray() || raw.getAsJsonArray().isEmpty()) {
            throw new IllegalArgumentException("swings 必须是非空数组");
        }
        List<SwingWindow> windows = new ArrayList<>();
        float previousStart = 0;
        for (JsonElement element : raw.getAsJsonArray()) {
            if (!element.isJsonObject()) {
                throw new IllegalArgumentException("swings 每段必须是对象");
            }
            JsonObject window = element.getAsJsonObject();
            Set<String> keys = new HashSet<>(window.keySet());
            keys.remove("trail");
            if (!keys.equals(Set.of("start", "end", "part", "weight"))) {
                throw new IllegalArgumentException("swings 每段必须是 {start, end, part, weight}，可以另加 trail");
            }
            float start = JsonInput.number(window.get("start"));
            float end = JsonInput.number(window.get("end"));
            if (start < previousStart || start >= end || end > duration) {
                throw new IllegalArgumentException("swings 时段越界或倒序: [" + start + ", " + end + "]");
            }
            float[] trail = window.has("trail") ? trail(window.get("trail"), start, end) : new float[] {start, end};
            windows.add(new SwingWindow(start, end, part(JsonInput.string(window, "part")),
                    weight(JsonInput.string(window, "weight")), trail[0], trail[1]));
            previousStart = start;
        }
        return List.copyOf(windows);
    }

    private static float[] trail(JsonElement raw, float start, float end) {
        if (!raw.isJsonArray() || raw.getAsJsonArray().size() != 2) {
            throw new IllegalArgumentException("swings 的 trail 必须是 [开始, 结束]");
        }
        float from = JsonInput.number(raw.getAsJsonArray().get(0));
        float to = JsonInput.number(raw.getAsJsonArray().get(1));
        if (from < start || from >= to || to > end) {
            throw new IllegalArgumentException("swings 的 trail 越出这一段: [" + from + ", " + to + "]");
        }
        return new float[] {from, to};
    }

    private static Part part(String name) {
        return switch (name) {
            case "main" -> Part.MAIN;
            case "off" -> Part.OFF;
            case "r_hand" -> Part.R_HAND;
            case "l_hand" -> Part.L_HAND;
            case "r_foot" -> Part.R_FOOT;
            case "l_foot" -> Part.L_FOOT;
            default -> throw new IllegalArgumentException("swings 未知部位: " + name);
        };
    }

    private static Weight weight(String name) {
        return switch (name) {
            case "light" -> Weight.LIGHT;
            case "heavy" -> Weight.HEAVY;
            default -> throw new IllegalArgumentException("swings 未知轻重: " + name);
        };
    }
}
