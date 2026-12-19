package dev.kizuna.playeranimation.client;

import dev.kizuna.playeranimation.server.ServerPlayerAnimations;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 真实服务端发包、真实客户端取样：式的剪辑播到命中时服务端另调一次原版挥手，
 * 剪辑按收势结束停掉，再看 10 刻以上；随后空手势补一记普攻作对照。每个客户端刻记下在播的全部动作。
 *
 * <p>时间线按服务端刻走：真实出招里命中和收势隔着好几个服务端刻。若从客户端派活，服务端一卡再追刻，
 * 挥手和停剪辑会落进同一个空档，拍到的就不是出招了。追刻时客户端也会漏看，那一遍作废重拍。
 */
final class SwingCoverProbe {
    /** 一段取样：哪只手、拿什么、播哪个式，以及不该露出来的挥手动作。 */
    record Take(InteractionHand hand, Item weapon, String clip, String swing) { }

    /** 一个客户端刻：取样时服务端走到时间线的第几刻，客户端在播哪些动作。 */
    record Sample(int serverTick, List<String> playing) { }

    static final List<Take> TAKES = List.of(
            new Take(InteractionHand.MAIN_HAND, Items.DIAMOND_SWORD, "wj_chuanwei", "attack_main"),
            new Take(InteractionHand.OFF_HAND, Items.DIAMOND_SWORD, "wj_chuanwei_off", "attack_off"),
            new Take(InteractionHand.MAIN_HAND, Items.DIAMOND_AXE, "door_breaker_knock", "mine_main"));
    /** 只放没有漏看的那一遍；一直卡到拍不成的不放，测试按没取满样报。 */
    static final Map<Take, List<Sample>> SAMPLES = new LinkedHashMap<>();
    static final int HIT_TICK = 12;
    static final int STOP_TICK = 20;
    /** 剪辑停掉后再看这么多刻，比原版一次挥手连收势都长。 */
    static final int WATCH_TICKS = 16;
    static final int PLAIN_SWING_TICK = STOP_TICK + WATCH_TICKS;
    static final int END_TICK = PLAIN_SWING_TICK + WATCH_TICKS;
    private static final int SETTLE_TICKS = 20;
    /** 客户端两次取样之间服务端最多走这么多刻；一次挥手要画 6 刻以上，隔这么远不会整段漏掉。 */
    private static final int MAX_GAP_TICKS = 5;
    private static final int MAX_TRIES = 12;
    private static final float FULL_TICK = 1;

    private final List<Sample> current = new ArrayList<>();
    private int take;
    private int tries;
    private boolean registered;
    /** 服务端线程写、客户端线程读；派活和计数都只在服务端刻里发生。 */
    private volatile Take running;
    private volatile int serverTick;

    boolean tick(Minecraft client) {
        // 客户端刻只取样、判断这一遍作不作数，服务端那边自己按刻走。
        if (take >= TAKES.size()) {
            return true;
        }
        if (!registered) {
            ServerTickEvents.START_SERVER_TICK.register(this::serverTick);
            registered = true;
        }
        if (running == null) {
            current.clear();
            serverTick = -SETTLE_TICKS;
            running = TAKES.get(take);
            return false;
        }
        int now = serverTick;
        if (now >= 0) {
            current.add(new Sample(now, playing(client)));
        }
        if (now > END_TICK) {
            finishTry();
        }
        return false;
    }

    private void finishTry() {
        // 漏看的那一遍不能当作没露出来；重拍有次数上限，免得机器一直忙时卡死。
        Take done = running;
        running = null;
        tries++;
        boolean watched = !current.isEmpty() && current.getFirst().serverTick() <= MAX_GAP_TICKS;
        for (int i = 1; i < current.size(); i++) {
            watched &= current.get(i).serverTick() - current.get(i - 1).serverTick() <= MAX_GAP_TICKS;
        }
        System.out.println("[swing-cover-probe] " + done + " 第 " + tries + " 遍" + (watched ? "" : "漏看，重拍")
                + "：" + current);
        if (watched) {
            SAMPLES.put(done, List.copyOf(current));
        }
        if (watched || tries >= MAX_TRIES) {
            take++;
            tries = 0;
        }
    }

    private void serverTick(MinecraftServer server) {
        // 刻首派活，随后的实体刻和 PA 调度看到的就是同一刻里的挥手，与功法宿主在刻内出手一致。
        Take now = running;
        if (now == null || serverTick > END_TICK) {
            return;
        }
        ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
        switch (serverTick) {
            case -SETTLE_TICKS -> {
                // 上一遍可能停在任意一步，先清掉剪辑再换手里的东西。
                ServerPlayerAnimations.stop(player, now.clip());
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                player.setItemInHand(now.hand(), new ItemStack(now.weapon()));
            }
            case 0 -> ServerPlayerAnimations.play(player, now.clip());
            case HIT_TICK, PLAIN_SWING_TICK -> player.swing(now.hand(), true);
            case STOP_TICK -> ServerPlayerAnimations.stop(player, now.clip());
            default -> {
                // 其余各刻只让时间走。
            }
        }
        serverTick++;
    }

    private static List<String> playing(Minecraft client) {
        // 淡出中的剪辑也算在播，露出半截同样会被记下来。
        var playback = PlayerAnimationClient.PLAYBACK.player(client.player.getUUID());
        if (playback == null) {
            return List.of();
        }
        return playback.active(PlayerPlayback.now(FULL_TICK)).stream().map(clip -> clip.entry().id()).toList();
    }
}
