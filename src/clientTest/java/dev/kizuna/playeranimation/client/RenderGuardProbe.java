package dev.kizuna.playeranimation.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/**
 * 总兜底实拍：切到「正式」行为，在取样入口注入故障，第三人称和第一人称各拍一张，
 * 与玩家隐身的底片比，确认玩家没有从画面上消失、游戏没崩。图存运行目录 render-guard-frames/。
 */
final class RenderGuardProbe {
    /** 画面中央区域里与隐身底片不同的像素比例。 */
    static final Map<String, Double> VISIBLE = new LinkedHashMap<>();
    static int warnedKinds = -1;
    static boolean fellBack;

    private static final Path FRAMES = Path.of("render-guard-frames");
    private static final int SETTLE_TICKS = 20;
    private static final int PIXEL_THRESHOLD = 60;

    private int tick = -1;
    private int pending;
    private int[] hidden;
    private CameraType oldCamera;
    private boolean done;

    boolean tick(Minecraft client) {
        if (done) {
            return true;
        }
        if (client.gui.screen() != null) {
            return false;
        }
        var player = client.player;
        tick++;
        switch (tick) {
            case 0 -> {
                try {
                    Files.createDirectories(FRAMES);
                } catch (IOException failure) {
                    throw new IllegalStateException("无法创建兜底实拍目录", failure);
                }
                oldCamera = client.options.getCameraType();
                client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                player.setInvisible(true);
            }
            case SETTLE_TICKS -> capture(client, "hidden");
            case SETTLE_TICKS + 1 -> player.setInvisible(false);
            case SETTLE_TICKS * 2 -> capture(client, "normal");
            case SETTLE_TICKS * 2 + 1 -> {
                RenderGuard.resetForTest();
                RenderGuard.strictOverride(false);
                RenderGuard.faultForTest(() -> new IllegalStateException("测试注入的取样故障"));
            }
            case SETTLE_TICKS * 3 -> {
                capture(client, "fallback");
                fellBack = RenderGuard.fellBackRecently(player.getId());
            }
            case SETTLE_TICKS * 3 + 1 -> client.options.setCameraType(CameraType.FIRST_PERSON);
            case SETTLE_TICKS * 4 -> capture(client, "fallback-first-person");
            case SETTLE_TICKS * 4 + 1 -> {
                warnedKinds = RenderGuard.warnedKinds();
                RenderGuard.faultForTest(null);
                RenderGuard.strictOverride(null);
                client.options.setCameraType(oldCamera);
            }
            default -> { }
        }
        if (tick > SETTLE_TICKS * 4 + 1 && pending == 0) {
            done = true;
            return true;
        }
        return false;
    }

    private void capture(Minecraft client, String name) {
        pending++;
        Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                int[] pixels = image.getPixels();
                if (hidden == null) {
                    hidden = pixels;
                } else {
                    VISIBLE.put(name, changed(image.getWidth(), image.getHeight(), pixels));
                }
                image.writeToFile(FRAMES.resolve(name + ".png"));
            } catch (IOException failure) {
                throw new IllegalStateException("无法写入兜底实拍 " + name, failure);
            } finally {
                pending--;
            }
        });
    }

    private double changed(int width, int height, int[] pixels) {
        // 第三人称玩家在画面正中；只数中间三分之一。
        int changed = 0;
        int total = 0;
        for (int y = height / 3; y < height * 2 / 3; y++) {
            for (int x = width / 3; x < width * 2 / 3; x++) {
                int a = hidden[y * width + x];
                int b = pixels[y * width + x];
                int diff = Math.abs((a & 0xff) - (b & 0xff)) + Math.abs((a >> 8 & 0xff) - (b >> 8 & 0xff))
                        + Math.abs((a >> 16 & 0xff) - (b >> 16 & 0xff));
                if (diff > PIXEL_THRESHOLD) {
                    changed++;
                }
                total++;
            }
        }
        return (double) changed / total;
    }
}
