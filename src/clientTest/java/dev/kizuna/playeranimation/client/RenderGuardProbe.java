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
 * 与玩家隐身的底片比，确认玩家没有从画面上消失、游戏没崩。
 * 第二段在提交段注入一次故障：玩家黏在原版上（下一帧起不挂 PA 帧、整只按原版画），隔一秒再拍一张，
 * 期间每 tick 查一次没有回到 PA（不闪）。图存运行目录 render-guard-frames/。
 */
final class RenderGuardProbe {
    /** 画面中央区域里与隐身底片不同的像素比例。 */
    static final Map<String, Double> VISIBLE = new LinkedHashMap<>();
    static int warnedKinds = -1;
    static boolean fellBack;
    /** 提交段故障后：第几 tick 黏到原版上；之后还挂着 PA 帧的 tick 数（应为 0，即不闪）。 */
    static int stuckAfterTicks = -1;
    static int attachedWhileStuck;
    static int submitWarnedKinds = -1;
    static boolean recovered;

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
                // 注入故障前刚清过账，只要这一段里退回过就算数；200ms 墙钟窗口在慢机器上会漏看。
                fellBack = RenderGuard.fellBackSinceReset(player.getId());
            }
            case SETTLE_TICKS * 3 + 1 -> client.options.setCameraType(CameraType.FIRST_PERSON);
            case SETTLE_TICKS * 4 -> capture(client, "fallback-first-person");
            case SETTLE_TICKS * 4 + 1 -> {
                warnedKinds = RenderGuard.warnedKinds();
                RenderGuard.faultForTest(null);
                // 第二段：取样照常，提交段（装备/拖影、手持物、蒙皮绘制共用的 submitFrame）注入一次故障。
                RenderGuard.resetForTest();
                RenderGuard.submitFaultForTest(() -> new IllegalStateException("测试注入的提交段故障"));
                client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            }
            case SETTLE_TICKS * 5 -> capture(client, "submit-fallback");
            case SETTLE_TICKS * 6 -> capture(client, "submit-fallback-later");
            case SETTLE_TICKS * 6 + 1 -> {
                submitWarnedKinds = RenderGuard.warnedKinds();
                // 资源重载后放开，玩家重新挂上 PA 帧。
                RenderGuard.releaseStuck();
                recovered = attached(client);
                RenderGuard.strictOverride(null);
                client.options.setCameraType(oldCamera);
            }
            default -> { }
        }
        if (tick > SETTLE_TICKS * 4 + 1 && tick <= SETTLE_TICKS * 6) {
            watchSubmitFallback(client);
        }
        if (tick > SETTLE_TICKS * 6 + 1 && pending == 0) {
            done = true;
            return true;
        }
        return false;
    }

    private void watchSubmitFallback(Minecraft client) {
        var player = client.player;
        if (stuckAfterTicks < 0) {
            if (RenderGuard.stuckToVanilla(player.getId())) {
                stuckAfterTicks = tick - (SETTLE_TICKS * 4 + 1);
                // 故障只发生一次就撤掉：若兜底只退 200ms，之后 PA 会回来、画面来回跳，这里就数得到。
                RenderGuard.submitFaultForTest(null);
            }
            return;
        }
        if (attached(client)) {
            attachedWhileStuck++;
        }
    }

    private static boolean attached(Minecraft client) {
        var player = client.player;
        var renderer = client.getEntityRenderDispatcher().getPlayerRenderer(player);
        return EntityFrame.of(renderer.createRenderState(player, 0.5f)) != null;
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
