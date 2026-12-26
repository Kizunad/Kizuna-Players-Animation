package dev.kizuna.playeranimation.client;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;

/**
 * 实拍录制开拍前的界面、镜头和视野，拍完还原一次。
 * 界面藏着时原版不画第一人称的手，不还原的话后面的吃喝取样会取到没有手的画面。
 */
final class RecordingView {
    private final boolean hudHidden;
    private final CameraType camera;
    private final int fov;
    private boolean restored;

    private RecordingView(Minecraft client) {
        hudHidden = client.gui.hud.isHidden();
        camera = client.options.getCameraType();
        fov = client.options.fov().get();
    }

    /** 记下现状，然后藏起界面。 */
    static RecordingView hideHud(Minecraft client) {
        RecordingView before = new RecordingView(client);
        if (!before.hudHidden) {
            client.gui.hud.toggle();
        }
        return before;
    }

    /** 录制结束后每刻都会走到这里，只有第一次生效，免得盖掉后面取样自己设的镜头。 */
    void restore(Minecraft client) {
        if (restored) {
            return;
        }
        restored = true;
        if (client.gui.hud.isHidden() != hudHidden) {
            client.gui.hud.toggle();
        }
        client.options.setCameraType(camera);
        client.options.fov().set(fov);
    }
}
