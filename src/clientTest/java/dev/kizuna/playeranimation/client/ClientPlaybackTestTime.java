package dev.kizuna.playeranimation.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;

import static org.junit.jupiter.api.Assertions.assertFalse;

final class ClientPlaybackTestTime {
    private ClientPlaybackTestTime() { }

    static void advance(long ticks) {
        // 推进真实客户端世界生命周期；服务器校时只设置起点，不能再充当播放时间推进。
        // 本地动画时钟自 11-29 起挂在 END_CLIENT_TICK 上（暂停时不走），只调 level.tick 推不动它；
        // 这里走与游戏相同的客户端 tick 事件，注册一旦被拆掉，依赖时间推进的断言就会红。
        Minecraft client = Minecraft.getInstance();
        assertFalse(client.isPaused(), "客户端处于暂停状态，本地动画时钟不会推进，测试前提不成立");
        for (long tick = 0; tick < ticks; tick++) {
            client.level.tick(() -> true);
            ClientTickEvents.END_CLIENT_TICK.invoker().onEndTick(client);
        }
    }
}
