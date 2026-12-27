package dev.kizuna.playeranimation.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 第一人称吃喝挡屏取样：每种情形先拍一张持物不用的底片，再按住使用键逐帧拍到用完，
 * 按与底片不同的像素算出手和手持物盖住的画面比例；底部快捷栏一带不计。
 * 帧另存到运行目录的 eatview-frames/，供前后对比片使用。
 */
final class EatViewProbe {
    enum Case {
        BREAD_MAIN("bread_main", InteractionHand.MAIN_HAND),
        POTION_MAIN("potion_main", InteractionHand.MAIN_HAND),
        BREAD_OFF("bread_off", InteractionHand.OFF_HAND);

        final String id;
        final InteractionHand hand;

        Case(String id, InteractionHand hand) {
            this.id = id;
            this.hand = hand;
        }

        ItemStack stack() {
            return this == POTION_MAIN ? new ItemStack(Items.POTION) : new ItemStack(Items.BREAD);
        }
    }

    /** 一帧取样：使用了几刻、盖住的比例。 */
    record Sample(int frame, int usedTicks, double coverage) { }

    record Result(List<Sample> samples, boolean released, boolean vanillaHandsAfter) {
        double maxCoverage() {
            return samples.stream().mapToDouble(Sample::coverage).max().orElse(0);
        }

        int maxUsedTicks() {
            return samples.stream().mapToInt(Sample::usedTicks).max().orElse(0);
        }
    }

    static final Map<Case, Result> RESULTS = new LinkedHashMap<>();

    private static final Path FRAMES = Path.of("eatview-frames");
    // 物品栏切换后的物品名约两秒淡出，底片等它消失再拍。
    private static final int SETTLE_TICKS = 60;
    private static final int MAX_USE_TICKS = 60;
    private static final int AFTER_TICKS = 10;
    // 机器忙时服务端会落后几秒，使用被同步打断后按住键又从头吃起；这样的一轮作废重来。
    private static final int MAX_ATTEMPTS = 4;
    private static final int RESTART_BELOW = 16;
    // 每个颜色通道差值之和超过它才算被盖住，避开抗锯齿和雾的细小抖动。
    private static final int PIXEL_THRESHOLD = 60;
    // 界面缩放取 1，快捷栏和物品名都在底部这么多像素内。
    private static final int HUD_ROWS = 60;

    private final List<Sample> samples = new ArrayList<>();
    private int[] baseline;
    private int caseIndex;
    private int tick = -1;
    private boolean started;
    private boolean released;
    private int afterStart;
    private int pending;
    private int written;
    private CameraType oldCamera;
    private int oldScale;
    private ChatVisiblity oldChat;
    private boolean oldHudHidden;
    private boolean done;
    private int attempts;
    private int lastUsed;
    private volatile boolean serverCaughtUp;

    boolean tick(Minecraft client) {
        if (done) {
            return true;
        }
        if (client.gui.screen() != null) {
            return false;
        }
        if (tick == -1 && caseIndex == 0) {
            prepare(client);
        }
        if (caseIndex >= Case.values().length) {
            if (pending > 0) {
                return false;
            }
            finish(client);
            return true;
        }
        Case current = Case.values()[caseIndex];
        tick++;
        var player = client.player;
        if (tick == 0 && pending > 0) {
            // 作废那一轮还有帧在写，等它们落地再清样本。
            tick = -1;
            return false;
        }
        if (tick == 0) {
            client.options.keyUse.setDown(false);
            player.stopUsingItem();
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            player.setItemInHand(current.hand, current.stack());
            var server = client.getSingleplayerServer();
            var stack = current.stack();
            server.execute(() -> server.getPlayerList().getPlayers().forEach(p -> {
                p.getInventory().clearContent();
                p.setItemInHand(current.hand, stack.copy());
            }));
            samples.clear();
            baseline = null;
            started = false;
            released = false;
            lastUsed = 0;
            serverCaughtUp = false;
            return false;
        }
        if (tick == SETTLE_TICKS - 20) {
            client.getSingleplayerServer().execute(() -> serverCaughtUp = true);
        }
        if (tick == SETTLE_TICKS && !serverCaughtUp) {
            // 等服务端把换手持物那一刻处理完再按键，不然它的同步会打断这一口。
            tick--;
            return false;
        }
        if (tick < SETTLE_TICKS) {
            return false;
        }
        if (tick == SETTLE_TICKS) {
            capture(client, current, -1);
            client.options.keyUse.setDown(true);
            return false;
        }
        int frame = tick - SETTLE_TICKS - 1;
        if (!released) {
            if (player.isUsingItem()) {
                started = true;
            }
            int used = player.isUsingItem() ? player.getTicksUsingItem() : 0;
            if (started && used < lastUsed && lastUsed < RESTART_BELOW && attempts + 1 < MAX_ATTEMPTS) {
                client.options.keyUse.setDown(false);
                player.stopUsingItem();
                attempts++;
                tick = -1;
                return false;
            }
            if (started && used < lastUsed && lastUsed >= RESTART_BELOW) {
                // 这一口已过半，服务端先吃完、客户端没看见停下就按着键又开了一口；
                // 新一口头几刻满屏是上一口收尾的碎屑，不属于这一口，到此为止。
                client.options.keyUse.setDown(false);
                player.stopUsingItem();
                released = true;
                afterStart = tick;
                return false;
            }
            lastUsed = used;
            capture(client, current, frame);
            if (started && !player.isUsingItem() || frame >= MAX_USE_TICKS) {
                // 用完立刻松键，原版按住会再吃一口。
                client.options.keyUse.setDown(false);
                released = true;
                afterStart = tick;
            }
            return false;
        }
        if (tick - afterStart < AFTER_TICKS) {
            return false;
        }
        if (pending > 0) {
            return false;
        }
        RESULTS.put(current, new Result(List.copyOf(samples), started,
                FirstPersonBody.vanillaHands(player)));
        caseIndex++;
        attempts = 0;
        tick = -1;
        return false;
    }

    private void prepare(Minecraft client) {
        try {
            Files.createDirectories(FRAMES);
        } catch (IOException failure) {
            throw new IllegalStateException("无法创建吃喝取样帧目录", failure);
        }
        var server = client.getSingleplayerServer();
        server.execute(() -> {
            var source = server.createCommandSourceStack();
            for (String command : List.of("gamerule spawn_mobs false", "time set noon", "weather clear", "gamemode creative @a", "execute at @p run fill ~-12 ~-1 ~-12 ~12 ~-1 ~24 smooth_sandstone",
                    "execute at @p run fill ~-12 ~ ~-12 ~12 ~4 ~24 air",
                    "execute at @p run tp @p ~ ~ ~ 0 0")) {
                server.getCommands().performPrefixedCommand(source, command);
            }
            // 超平坦世界会自然刷史莱姆，蹦到镜头前就算进覆盖面积；直接移除，用 kill 大史莱姆会分裂。
            List<Mob> mobs = new ArrayList<>();
            for (var entity : source.getLevel().getAllEntities()) {
                if (entity instanceof Mob mob) {
                    mobs.add(mob);
                }
            }
            mobs.forEach(Mob::discard);
        });
        // 界面藏着时原版连第一人称的手也不画，取样会只剩云和碎屑；不靠前面的录制留下什么状态，自己打开。
        oldHudHidden = client.gui.hud.isHidden();
        if (oldHudHidden) {
            client.gui.hud.toggle();
        }
        oldCamera = client.options.getCameraType();
        oldScale = client.options.guiScale().get();
        client.options.setCameraType(CameraType.FIRST_PERSON);
        client.options.guiScale().set(1);
        client.resizeGui();
        // 聊天栏淡出会被算成画面变化，取样期间藏起来。
        oldChat = client.options.chatVisibility().get();
        client.options.chatVisibility().set(ChatVisiblity.HIDDEN);
        client.player.setXRot(0);
        client.player.setYRot(0);
    }

    private void finish(Minecraft client) {
        client.options.keyUse.setDown(false);
        client.player.stopUsingItem();
        client.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        client.player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        if (client.gui.hud.isHidden() != oldHudHidden) {
            client.gui.hud.toggle();
        }
        client.options.setCameraType(oldCamera);
        client.options.guiScale().set(oldScale);
        client.options.chatVisibility().set(oldChat);
        client.resizeGui();
        done = true;
    }

    private void capture(Minecraft client, Case current, int frame) {
        int used = client.player.isUsingItem() ? client.player.getTicksUsingItem() : 0;
        Path path = FRAMES.resolve("%s-%s.png".formatted(current.id,
                frame < 0 ? "base" : "%03d".formatted(frame)));
        pending++;
        Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                int[] pixels = image.getPixels();
                if (frame < 0) {
                    baseline = pixels;
                } else {
                    samples.add(new Sample(frame, used, coverage(image.getWidth(), image.getHeight(), pixels)));
                }
                image.writeToFile(path);
                written++;
            } catch (IOException failure) {
                throw new IllegalStateException("无法写入吃喝取样帧 " + path, failure);
            } finally {
                pending--;
            }
        });
    }

    private double coverage(int width, int height, int[] pixels) {
        if (baseline == null || baseline.length != pixels.length) {
            throw new IllegalStateException("吃喝取样缺少同尺寸底片");
        }
        int rows = height - HUD_ROWS;
        int changed = 0;
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < width; x++) {
                int i = y * width + x;
                if (difference(pixels[i], baseline[i]) > PIXEL_THRESHOLD) {
                    changed++;
                }
            }
        }
        return changed / (double) (rows * width);
    }

    private static int difference(int a, int b) {
        int sum = 0;
        for (int shift = 0; shift < 24; shift += 8) {
            sum += Math.abs((a >> shift & 0xFF) - (b >> shift & 0xFF));
        }
        return sum;
    }
}
