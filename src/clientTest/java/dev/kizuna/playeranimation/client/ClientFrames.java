package dev.kizuna.playeranimation.client;

import com.mojang.blaze3d.systems.RenderSystem;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/** 录像截帧：在客户端线程按指定尺寸把当前画面重画一遍再存图，世界不多走一刻，相邻两帧就是相邻两刻。 */
final class ClientFrames {
    private ClientFrames() { }

    static void capture(Minecraft client, Path path, int width, int height) {
        capture(client, path, width, height, DeltaTracker.ONE);
    }

    /** 画上一刻到这一刻之间 {@code partial} 处的样子：一刻里多画几张，放慢看也连贯。 */
    static void capture(Minecraft client, Path path, int width, int height, float partial) {
        capture(client, path, width, height, new DeltaTracker() {
            @Override
            public float getGameTimeDeltaTicks() {
                return partial;
            }

            @Override
            public float getGameTimeDeltaPartialTick(boolean ignoreFrozen) {
                return partial;
            }

            @Override
            public float getRealtimeDeltaTicks() {
                return partial;
            }
        });
    }

    /** 只画不存。 */
    static void draw(Minecraft client, int width, int height) {
        capture(client, null, width, height, DeltaTracker.ONE);
    }

    private static void capture(Minecraft client, Path path, int width, int height, DeltaTracker time) {
        var renderer = client.gameRenderer;
        var window = client.getWindow();
        int shownWidth = window.getWidth();
        int shownHeight = window.getHeight();
        var target = renderer.mainRenderTarget();
        try {
            window.setWidth(width);
            window.setHeight(height);
            target.resize(width, height);
            renderer.update(time);
            renderer.extract(time, true /* renderLevel */);
            renderer.render(time, true /* renderLevel */);
            RenderSystem.getDevice().createCommandEncoder().submit();
            if (path == null) {
                return;
            }
            Screenshot.takeScreenshot(target, image -> {
                try (image) {
                    image.writeToFile(path);
                } catch (IOException error) {
                    throw new UncheckedIOException(error);
                }
            });
        } finally {
            window.setWidth(shownWidth);
            window.setHeight(shownHeight);
            target.resize(shownWidth, shownHeight);
        }
    }
}
