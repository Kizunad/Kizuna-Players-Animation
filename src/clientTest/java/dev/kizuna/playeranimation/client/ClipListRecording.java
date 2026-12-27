package dev.kizuna.playeranimation.client;

import com.mojang.authlib.GameProfile;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

/**
 * 照清单录人物动作的客户端实拍。只在设了 KPA_CLIP_LIST（清单）和 KPA_CLIP_FRAMES（帧目录）时录。
 * 清单一行一条片：<片名> <剪辑>:<秒> <剪辑>:<秒> …，几段接着放（起手、循环、收手）。
 * 画面里并排站两个人放同一段：左边斜对镜头，右边正侧。一帧一个游戏 tick，帧名 <片名>-<tick>.png。都空着手，道具不在这个仓里。
 */
final class ClipListRecording {
    private record Part(String id, int tick) { }
    private record Take(String name, List<Part> parts, int start, int length) { }

    // 26.2 按 UUID 取余选默认皮肤，相差 18 的两个账号都是粗臂 Steve。
    private static final List<UUID> ACTORS = List.of(
            UUID.fromString("00000000-0000-0000-0000-00000000000f"),
            UUID.fromString("00000000-0000-0000-0000-000000000021"));
    private static final float[] YAWS = {150, 90};
    private static final double[] OFFSETS = {1.15, -1.15};
    private static final int WARMUP_TICKS = 80;
    private static final int LEAD_TICKS = 6;
    private static final int TAIL_TICKS = 10;
    private static final double DISTANCE = 3.6;
    private static final int FOV = 45;
    private final Path directory;
    private final List<Take> takes = new ArrayList<>();
    private final List<RemotePlayer> actors = new ArrayList<>();
    private final int total;
    private int frame = -WARMUP_TICKS;
    private int saved;
    private boolean hudWasHidden;
    private CameraType oldCamera;
    private int oldFov;
    private boolean restored;

    private ClipListRecording(Path directory, List<String> lines) {
        this.directory = directory;
        int start = 0;
        for (String line : lines) {
            if (line.isBlank()) {
                continue;
            }
            String[] words = line.trim().split("\\s+");
            List<Part> parts = new ArrayList<>();
            double seconds = 0;
            for (int word = 1; word < words.length; word++) {
                String[] pair = words[word].split(":");
                parts.add(new Part(pair[0], LEAD_TICKS + (int) Math.round(seconds * 20)));
                seconds += Double.parseDouble(pair[1]);
            }
            int length = LEAD_TICKS + (int) Math.ceil(seconds * 20) + TAIL_TICKS;
            takes.add(new Take(words[0], List.copyOf(parts), start, length));
            start += length;
        }
        total = start;
    }

    static ClipListRecording requested() {
        String list = System.getenv("KPA_CLIP_LIST");
        String frames = System.getenv("KPA_CLIP_FRAMES");
        if (list == null || frames == null) {
            return null;
        }
        try {
            return new ClipListRecording(Path.of(frames), Files.readAllLines(Path.of(list)));
        } catch (IOException failure) {
            throw new IllegalStateException("读不了实拍清单 " + list, failure);
        }
    }

    boolean tick(Minecraft client) {
        // 等区块和相机稳定再开始；异步回读全部落盘后才放测试继续。
        if (client.gui.screen() != null) {
            return false;
        }
        if (frame == -WARMUP_TICKS) {
            prepare(client);
        }
        if (frame >= total) {
            if (saved == total && !restored) {
                restore(client);
            }
            return restored;
        }
        if (frame >= 0) {
            Take take = current();
            int local = frame - take.start();
            if (local == 0) {
                stage(client);
            }
            for (Part part : take.parts()) {
                if (part.tick() == local) {
                    ACTORS.forEach(actor -> PlayerAnimations.play(actor, part.id()));
                }
            }
            capture(client, directory.resolve("%s-%04d.png".formatted(take.name(), local)));
        }
        frame++;
        return false;
    }

    private Take current() {
        Take found = takes.get(0);
        for (Take take : takes) {
            if (take.start() <= frame) {
                found = take;
            }
        }
        return found;
    }

    private void prepare(Minecraft client) {
        try {
            Files.createDirectories(directory);
        } catch (IOException failure) {
            throw new IllegalStateException("无法创建实拍帧目录", failure);
        }
        var server = client.getSingleplayerServer();
        server.execute(() -> {
            var source = server.createCommandSourceStack();
            for (String command : List.of("time set noon", "weather clear", "gamemode creative @a",
                    "execute at @p run fill ~-10 ~1 ~-10 ~10 ~1 ~18 smooth_sandstone",
                    "execute at @p run tp @p ~ ~2 ~ 0 0")) {
                server.getCommands().performPrefixedCommand(source, command);
            }
        });
        var hud = client.gui.hud;
        hudWasHidden = hud.isHidden();
        oldCamera = client.options.getCameraType();
        oldFov = client.options.fov().get();
        if (!hudWasHidden) {
            hud.toggle();
        }
        client.options.keyUp.setDown(false /* down */);
        client.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        client.options.setCameraType(CameraType.FIRST_PERSON);
        client.options.fov().set(FOV);
    }

    /** 界面藏着时原版不画第一人称的手，后面的吃喝取样会看不到手，录完必须还原。 */
    private void restore(Minecraft client) {
        clear(client);
        if (client.gui.hud.isHidden() != hudWasHidden) {
            client.gui.hud.toggle();
        }
        client.options.setCameraType(oldCamera);
        client.options.fov().set(oldFov);
        client.player.setXRot(0);
        restored = true;
    }

    private void clear(Minecraft client) {
        for (RemotePlayer actor : actors) {
            PlayerAnimations.stopAll(actor.getUUID());
            client.level.removeEntity(actor.getId(), Entity.RemovalReason.DISCARDED);
        }
        actors.clear();
    }

    /** 每条片换一对新的人，上一条的残留不会带过来。 */
    private void stage(Minecraft client) {
        clear(client);
        // 清单长时会从正午拍到半夜，每条都拨回正午。
        var server = client.getSingleplayerServer();
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "time set noon"));
        for (int index = 0; index < ACTORS.size(); index++) {
            RemotePlayer actor = new RemotePlayer(client.level, new GameProfile(ACTORS.get(index), "Actor" + index));
            actor.setId(Integer.MAX_VALUE - 1 - index);
            actor.snapTo(client.player.position().add(OFFSETS[index], 0, DISTANCE), YAWS[index], 0);
            actor.setYHeadRot(YAWS[index]);
            actor.setYBodyRot(YAWS[index]);
            actor.setOldPosAndRot();
            client.level.addEntity(actor);
            actors.add(actor);
        }
        client.setCameraEntity(client.player);
        client.player.setYRot(0);
        client.player.setXRot(10);
    }

    private void capture(Minecraft client, Path path) {
        Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                image.writeToFile(path);
                saved++;
            } catch (IOException failure) {
                throw new IllegalStateException("无法写入实拍帧 " + path, failure);
            }
        });
    }
}
