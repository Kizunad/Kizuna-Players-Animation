package dev.kizuna.playeranimation.server;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.kizuna.playeranimation.protocol.pb.PlayerAnimationProtocol.Result;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MissingClipLogTest {
    private static final UUID VIEWER = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-000000000003");

    private static Result result(Result.Code code, String detail) {
        return Result.newBuilder().setRequestId("r").setCode(code).setDetail(detail).build();
    }

    @Test
    void missingClipIsLoggedOncePerViewerAndClip() {
        // 举牌缺剪辑时每举一次都会回「没有」，日志里每人每段只留一条；别的失败照常每次都记。
        Map<UUID, Set<String>> seen = new HashMap<>();
        Result raise = result(Result.Code.ANIMATION_NOT_FOUND, "客户端未加载动画 rattan_shield_raise");
        assertTrue(ServerPlayerAnimations.worthLogging(seen, VIEWER, raise));
        assertFalse(ServerPlayerAnimations.worthLogging(seen, VIEWER, raise));
        assertTrue(ServerPlayerAnimations.worthLogging(seen, OTHER, raise));
        assertTrue(ServerPlayerAnimations.worthLogging(seen, VIEWER,
                result(Result.Code.ANIMATION_NOT_FOUND, "客户端未加载动画 rattan_shield_hold")));
        Result unloaded = result(Result.Code.PLAYER_NOT_LOADED, "客户端未加载玩家");
        assertTrue(ServerPlayerAnimations.worthLogging(seen, VIEWER, unloaded));
        assertTrue(ServerPlayerAnimations.worthLogging(seen, VIEWER, unloaded));
    }
}
