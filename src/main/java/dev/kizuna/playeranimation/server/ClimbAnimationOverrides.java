package dev.kizuna.playeranimation.server;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import net.minecraft.server.level.ServerPlayer;

/**
 * 攀爬动画的覆盖口：玩家被原版认为在攀爬时，调度器默认播梯子/藤蔓的 {@code climb}；
 * 别的附属（轻功）有自己的攀爬剪辑时在这里登记，按玩家返回要播的剪辑 ID，相位仍按攀爬高度推进。
 */
public final class ClimbAnimationOverrides {
    private static final List<Function<ServerPlayer, Optional<String>>> OVERRIDES = new CopyOnWriteArrayList<>();

    private ClimbAnimationOverrides() {
        // 只有静态入口。
    }

    /** 登记一个覆盖；多个覆盖按登记先后问，第一个给出剪辑 ID 的生效。 */
    public static void register(Function<ServerPlayer, Optional<String>> override) {
        OVERRIDES.add(override);
    }

    /** 这个玩家此刻攀爬该播哪个剪辑；没人覆盖就是原版的 {@code climb}。 */
    public static String clip(ServerPlayer player) {
        // 逐个问，第一个有答案的生效。
        for (Function<ServerPlayer, Optional<String>> override : OVERRIDES) {
            Optional<String> clip = override.apply(player);
            if (clip.isPresent()) {
                return clip.get();
            }
        }
        return "climb";
    }
}
