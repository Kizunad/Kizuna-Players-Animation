package dev.kizuna.playeranimation.client;

import dev.kizuna.playeranimation.animation.StanceCatalog;
import dev.kizuna.playeranimation.animation.StanceCatalog.StanceClass;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/**
 * 两个玩家互看架势：主机把存档开给局域网，照自己的启动命令再起一个真客户端连进来，两人面对面各换各的架势。
 * 主机存自己看见的对方（host）和旁观两人的侧面（side），客人存自己看见的对方（guest），三路按世界时间对齐。
 * 每一段末尾两边各核一次：看见的对方摆的正是对方选的那一种。{@code KPA_STANCE_SET=duo} 时录，录完就结束客户端。
 */
public final class StanceDuoRecording {
    private static final String HOST = "duo";
    private static final String GUEST = "duo-guest";
    private static final int PORT = 25_611;
    private static final int WARMUP_TICKS = 240;
    private static final int LEAD_TICKS = 6;
    private static final int AWAY = 600;
    private static final double APART = 3.4;
    /** 两台客户端都在存图，两端放慢，一刻一张才跟得上。 */
    private static final int SLOW_RATE = 2;
    private static final long PATIENCE_MILLIS = 8 * 60_000L;
    private static final int WIDTH = 640;
    private static final int HEIGHT = 640;
    private static final double SIDE_DISTANCE = 4.6;
    private static final double SIDE_HEIGHT = 1.05;

    /** 从 start 起：两人各摆什么（空串是没摆）、往旁边走不走、这一段开头挥不挥手。 */
    private record Beat(int start, String label, String host, String guest, boolean walk, boolean swing) { }

    private static final List<Beat> BEATS = List.of(
            new Beat(0, "都站着", "", "", false, false),
            new Beat(16, "左鹤形，右背剑", "unarmed_crane", "sword_back", false, false),
            new Beat(66, "左换低伏扑击，右换高举过头", "unarmed_beast", "sword_high", false, false),
            new Beat(116, "左换三体式，右换中平前指", "unarmed_santi", "sword_level", false, false),
            new Beat(150, "一起横着走", "unarmed_santi", "sword_level", true, false),
            new Beat(186, "各出一下手，再回到原来那种", "unarmed_santi", "sword_level", false, true),
            new Beat(226, "左拿起剑，右放下剑", "sword_high", "unarmed_crane", false, false),
            new Beat(270, "都收势", "", "", false, false),
            new Beat(306, "", "", "", false, false));

    private static Vec3 sideCamera;

    private final boolean host;
    private final Path directory;
    private final List<String> shots = new ArrayList<>();
    private Process guestProcess;
    private long deadline;
    private int ticks;
    private int ready;
    private long start = -1;
    private int beat = -1;
    private int last = -1;
    private boolean done;

    private StanceDuoRecording(boolean host) {
        this.host = host;
        directory = Path.of(System.getenv("KPA_STANCE_FRAMES"));
    }

    static StanceDuoRecording requested() {
        String set = System.getenv("KPA_STANCE_SET");
        return HOST.equals(set) || GUEST.equals(set) ? new StanceDuoRecording(HOST.equals(set)) : null;
    }

    /** 侧面那一路的机位；不在画侧面时是 null。 */
    public static Vec3 sideCamera() {
        return sideCamera;
    }

    void tick(Minecraft client) {
        if (done) {
            return;
        }
        // 虚拟屏幕上两个窗口抢焦点，别弹暂停页。
        client.options.pauseOnLostFocus = false;
        if (client.gui.screen() != null) {
            client.gui.setScreen(null);
        }
        try {
            if (ticks++ == 0) {
                deadline = System.currentTimeMillis() + PATIENCE_MILLIS;
                Files.createDirectories(directory);
                if (host) {
                    openToGuest(client);
                }
            }
            if (System.currentTimeMillis() > deadline) {
                throw new IllegalStateException((host ? "主机" : "客人") + "等太久，拍到第 " + last + " 刻");
            }
            if (start < 0) {
                await(client);
            } else {
                film(client);
            }
        } catch (IOException failure) {
            throw new IllegalStateException("双人实拍读写失败", failure);
        }
    }

    // ---------------------------------------------------------------- 开场

    private void openToGuest(Minecraft client) throws IOException {
        Files.deleteIfExists(signal("start"));
        Files.deleteIfExists(signal("guest"));
        Files.deleteIfExists(signal("host"));
        var server = client.getSingleplayerServer();
        server.execute(() -> {
            if (!server.publishServer(MinecraftServer.MultiplayerScope.LAN, GameType.CREATIVE, true, PORT)) {
                throw new IllegalStateException("存档开不到局域网，端口 " + PORT);
            }
            server.setUsesAuthentication(false);
        });
        run(client, "time set noon", "weather clear", "difficulty peaceful", "gamemode creative @a");
        Path home = Path.of("").toAbsolutePath().resolveSibling("clienttest-guest");
        Files.createDirectories(home);
        Files.writeString(home.resolve("options.txt"), "onboardAccessibility:false\npauseOnLostFocus:false\n"
                + "skipMultiplayerWarning:true\nrenderDistance:6\n");
        List<String> command = new ArrayList<>(List.of(
                Files.readString(Path.of("/proc/self/cmdline")).split("\0", -1)));
        command.removeLast();
        int play = command.indexOf("--quickPlaySingleplayer");
        command.set(play, "--quickPlayMultiplayer");
        command.set(play + 1, "127.0.0.1:" + PORT);
        ProcessBuilder builder = new ProcessBuilder(command).directory(home.toFile()).redirectErrorStream(true)
                .redirectOutput(home.resolve("guest.log").toFile());
        builder.environment().put("KPA_STANCE_SET", GUEST);
        guestProcess = builder.start();
        Runtime.getRuntime().addShutdownHook(new Thread(guestProcess::destroyForcibly));
    }

    private void await(Minecraft client) throws IOException {
        if (!host) {
            if (Files.exists(signal("start"))) {
                start = Long.parseLong(Files.readString(signal("start")).strip());
                prepareView(client);
            }
            return;
        }
        if (!guestProcess.isAlive()) {
            throw new IllegalStateException("客人还没进来就退出了，看 clienttest-guest/guest.log");
        }
        if (ready == 0 && client.getSingleplayerServer().getPlayerCount() < 2) {
            return;
        }
        ready++;
        if (ready == 1) {
            Vec3 at = client.player.position();
            run(client, "tp @a %.2f %.2f %.2f 0 0".formatted(at.x - AWAY, at.y, at.z));
        } else if (ready == WARMUP_TICKS / 2) {
            String self = client.player.getScoreboardName();
            run(client, "execute at " + self + " run fill ~-8 ~-1 ~-12 ~16 ~-1 ~12 smooth_sandstone",
                    "execute at " + self + " run fill ~-8 ~ ~-12 ~16 ~3 ~12 air",
                    "execute at " + self + " run tp @a[name=!" + self + "] ~ ~ ~" + APART + " 180 0");
        } else if (ready == WARMUP_TICKS) {
            run(client, "tick rate " + SLOW_RATE);
            prepareView(client);
            start = client.level.getGameTime() + LEAD_TICKS;
            Path draft = signal("start-draft");
            Files.writeString(draft, Long.toString(start));
            Files.move(draft, signal("start"), StandardCopyOption.ATOMIC_MOVE);
        }
    }

    private static void prepareView(Minecraft client) {
        RecordingView.hideHud(client);
        client.options.setCameraType(CameraType.FIRST_PERSON);
        client.options.fov().set(50);
    }

    // ---------------------------------------------------------------- 正片

    private void film(Minecraft client) throws IOException {
        int now = (int) (client.level.getGameTime() - start);
        int end = BEATS.getLast().start();
        if (now < 0 || now <= last && now < end) {
            return;
        }
        client.player.setYRot(host ? 0 : 180);
        client.player.setXRot(0);
        while (beat + 1 < BEATS.size() && now >= BEATS.get(beat + 1).start()) {
            if (beat >= 0) {
                check(client, BEATS.get(beat));
            }
            beat++;
            begin(client, BEATS.get(beat));
        }
        if (now >= end) {
            finish(client);
            return;
        }
        last = now;
        // 面对面时主机的左手边就是客人的右手边，两人往同一头走，一直正对着。
        client.options.keyLeft.setDown(host && BEATS.get(beat).walk());
        client.options.keyRight.setDown(!host && BEATS.get(beat).walk());
        capture(client, host ? "host" : "guest", now);
        if (host) {
            var other = other(client);
            Vec3 middle = other == null ? client.player.position()
                    : client.player.position().add(other.position()).scale(0.5);
            sideCamera = middle.add(-SIDE_DISTANCE, SIDE_HEIGHT, 0);
            capture(client, "side", now);
            sideCamera = null;
            shots.add(now + "\t" + BEATS.get(beat).label());
        }
    }

    private void begin(Minecraft client, Beat next) {
        String own = host ? next.host() : next.guest();
        if (host) {
            // 手里的东西由服务端给，两台客户端都从服务端看到。
            var server = client.getSingleplayerServer();
            String self = client.player.getScoreboardName();
            server.execute(() -> {
                for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                    String variant = player.getScoreboardName().equals(self) ? next.host() : next.guest();
                    if (!variant.isEmpty()) {
                        player.setItemInHand(InteractionHand.MAIN_HAND, held(variant));
                    }
                }
            });
        }
        if (own.isEmpty()) {
            PlayerStances.stand(false);
            return;
        }
        PlayerStances.choose(kind(own), own);
        PlayerStances.stand(true);
        if (next.swing()) {
            client.player.swing(InteractionHand.MAIN_HAND);
        }
    }

    private static StanceClass kind(String variant) {
        return variant.startsWith(StanceClass.SWORD.key() + "_") ? StanceClass.SWORD : StanceClass.UNARMED;
    }

    private static ItemStack held(String variant) {
        if (kind(variant) == StanceClass.UNARMED) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = new ItemStack(Items.IRON_SWORD);
        stack.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath("meridian_forge", "dingda_sword"));
        return stack;
    }

    /** 一段末尾：对方在我这里摆的就是他选的那一种，而且真的在播。 */
    private void check(Minecraft client, Beat ended) {
        var other = other(client);
        if (other == null) {
            throw new IllegalStateException("看不见对方：" + ended.label());
        }
        String wanted = host ? ended.guest() : ended.host();
        var playback = PlayerAnimationClient.PLAYBACK.player(other.getUUID());
        List<String> stances = playback == null ? List.of() : playback.active(PlayerPlayback.now(0)).stream()
                .map(playing -> playing.entry().id()).filter(id -> id.startsWith("stance_")).toList();
        boolean right = PlayerStances.variant(other.getUUID()).equals(wanted)
                && (wanted.isEmpty() ? stances.isEmpty() : stances.contains(StanceCatalog.clip(wanted, "idle")));
        if (!right) {
            throw new IllegalStateException((host ? "主机" : "客人") + "看对方，" + ended.label() + "：应当是「" + wanted
                    + "」，收到「" + PlayerStances.variant(other.getUUID()) + "」，在播 " + stances);
        }
    }

    private static AbstractClientPlayer other(Minecraft client) {
        for (AbstractClientPlayer player : client.level.players()) {
            if (player != client.player) {
                return player;
            }
        }
        return null;
    }

    private void capture(Minecraft client, String view, int now) {
        ClientFrames.capture(client, directory.resolve("%s-%05d.png".formatted(view, now)), WIDTH, HEIGHT);
    }

    private void finish(Minecraft client) throws IOException {
        if (!host) {
            Files.writeString(signal("guest"), "ok");
            if (!Files.exists(signal("host"))) {
                // 主机还要核最后一段，先别走。
                return;
            }
            done = true;
            client.stop();
            return;
        }
        Files.writeString(signal("host"), "ok");
        if (!Files.exists(signal("guest"))) {
            if (!guestProcess.isAlive()) {
                throw new IllegalStateException("客人中途退出，看 clienttest-guest/guest.log");
            }
            return;
        }
        Files.write(directory.resolve("shots.tsv"), shots);
        Files.writeString(Path.of(System.getProperty("kpa.clientTest.report")), "success=true\n两人互看 "
                + (BEATS.size() - 1) + " 段，两边看见的都对\n");
        done = true;
        client.stop();
    }

    private Path signal(String name) {
        return directory.resolve("duo-" + name + ".txt");
    }

    private static void run(Minecraft client, String... commands) {
        var server = client.getSingleplayerServer();
        server.execute(() -> {
            for (String command : commands) {
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
            }
        });
    }
}
