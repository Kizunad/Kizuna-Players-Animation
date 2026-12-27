package dev.kizuna.playeranimation.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 神兵待机和鞘的拔收实拍：两个人并排同时播一段，画面左边是正面、右边是侧面，拿测试资源里的立体兵器；鞘的挂件在 Forge 仓，这里只看兵器的轨迹。
 * 机器慢的时候客户端画一帧要追好几刻，等正常出画会漏刻，所以每刻自己重画一遍再截，帧名 <剪辑>-<序号>.png，相邻两帧就是相邻两刻。
 * 只在设了 KPA_WEAPONIDLE_FRAMES 时录。
 */
final class WeaponIdleRecording {
    private record Clip(String id, double seconds, String model) { }
    private record Figure(UUID id, double side, float yaw) { }

    private static final List<Clip> CLIPS = List.of(
            new Clip("weaponidle_sword_flourish", 3.6, "dingda_sword"),
            new Clip("weaponidle_sword_toss", 3.1, "dingda_sword"),
            new Clip("weaponidle_sword_form_one", 8.2, "dingda_sword"),
            new Clip("weaponidle_sword_listen", 3.6, "dingda_sword"),
            new Clip("weaponidle_sword_hide", 3.8, "dingda_sword"),
            new Clip("weaponidle_saber_spin", 3.6, "menpai_saber"),
            new Clip("weaponidle_saber_thumb", 3.6, "menpai_saber"),
            new Clip("weaponidle_saber_shoulder", 3.8, "menpai_saber"),
            new Clip("weaponidle_dagger_knuckle", 3.3, "dingda_dagger"),
            new Clip("weaponidle_dagger_swap", 3.9, "dingda_dagger"),
            new Clip("weaponidle_dagger_nails", 3.8, "dingda_dagger"),
            new Clip("weaponidle_heavy_heft", 3.4, "dingda_hammer"),
            new Clip("weaponidle_heavy_rest", 4, "dingda_hammer"),
            new Clip("weaponidle_heavy_level", 4.4, "dingda_hammer"),
            new Clip("weaponidle_pole_orbit", 4.4, "dingda_spear"),
            new Clip("weaponidle_pole_spin", 4, "dingda_spear"),
            new Clip("weaponidle_pole_lean", 4.2, "dingda_spear"),
            new Clip("weaponidle_bow_pluck", 3.6, "dingda_bow"),
            new Clip("weaponidle_bow_smooth", 3.8, "dingda_bow"),
            new Clip("weaponidle_bow_spin", 3, "dingda_bow"),
            new Clip("weaponidle_spirit_orbit", 5.8, "dingda_sword"),
            new Clip("weaponidle_spirit_hover", 5.2, "dingda_sword"),
            new Clip("iron_hoop_sheath_draw", 1.45, "dingda_sword"),
            new Clip("iron_hoop_sheath_stow", 1.65, "dingda_sword"),
            new Clip("falling_star_sheath_draw", 1.65, "falling_star"),
            new Clip("falling_star_sheath_stow", 1.9, "falling_star"),
            new Clip("baleful_star_sheath_draw", 1.6, "baleful_star"),
            new Clip("baleful_star_sheath_stow", 1.8, "baleful_star"),
            new Clip("tide_bone_sheath_draw", 1.55, "tide_bone"),
            new Clip("tide_bone_sheath_stow", 1.8, "tide_bone"),
            new Clip("flowing_ember_yi_sheath_draw", 1.6, "flowing_ember_yi"),
            new Clip("flowing_ember_yi_sheath_stow", 1.75, "flowing_ember_yi"),
            new Clip("frost_letter_sheath_draw", 1.5, "frost_letter"),
            new Clip("frost_letter_sheath_stow", 1.7, "frost_letter"),
            new Clip("waking_thunder_sheath_draw", 1.75, "waking_thunder"),
            new Clip("waking_thunder_sheath_stow", 1.85, "waking_thunder"),
            new Clip("spring_mirror_sheath_draw", 1.15, "spring_mirror"),
            new Clip("spring_mirror_sheath_stow", 1.35, "spring_mirror"),
            new Clip("cold_halberd_sheath_draw", 1.75, "cold_halberd"),
            new Clip("cold_halberd_sheath_stow", 1.9, "cold_halberd"),
            new Clip("heat_halberd_sheath_draw", 1.7, "heat_halberd"),
            new Clip("heat_halberd_sheath_stow", 1.8, "heat_halberd"));
    private static final double DISTANCE = 4.6;
    private static final double SIDE = 1.7;
    /** 站在画面两边的人各转这么多，正面才正对镜头，侧面才是正侧。 */
    private static final float SIDE_ANGLE = (float) Math.toDegrees(Math.atan2(SIDE, DISTANCE));
    // 26.2 按 UUID 选默认皮肤，这两个账号都取粗臂 Steve（每 18 个一轮）。
    private static final List<Figure> FIGURES = List.of(
            new Figure(UUID.fromString("00000000-0000-0000-0000-00000000000f"), SIDE, 180 - SIDE_ANGLE),
            new Figure(UUID.fromString("00000000-0000-0000-0000-000000000021"), -SIDE, 90 + SIDE_ANGLE));
    private static final int FIRST_ENTITY_ID = Integer.MAX_VALUE - 4;
    private static final int WARMUP_TICKS = 80;
    /** 换人以后先站一会儿再播，播完多录一会儿看收势。 */
    static final int LEAD_TICKS = 6;
    private static final int TAIL_TICKS = 10;
    private static final float CAMERA_PITCH = 6;
    private static final int FOV = 50;
    private final Path directory;
    private final List<Clip> clips;
    private final List<RemotePlayer> subjects = new ArrayList<>();
    private final JsonObject heldMoments = readHeldMoments();
    private int clip;
    private int local = -WARMUP_TICKS;
    private int taken;
    private int saved;
    private boolean hudWasHidden;
    private int fovBefore;
    private CameraType cameraBefore;

    private WeaponIdleRecording(Path directory, List<Clip> clips) {
        this.directory = directory;
        this.clips = clips;
    }

    static WeaponIdleRecording requested() {
        String output = System.getenv("KPA_WEAPONIDLE_FRAMES");
        if (output == null) {
            return null;
        }
        // 只补拍几段时给逗号隔开的剪辑 id，不设就全录。
        String only = System.getenv("KPA_WEAPONIDLE_ONLY");
        List<Clip> clips = only == null ? CLIPS
                : CLIPS.stream().filter(clip -> List.of(only.split(",")).contains(clip.id())).toList();
        if (clips.isEmpty()) {
            throw new IllegalArgumentException("没有这些剪辑：" + only);
        }
        return new WeaponIdleRecording(Path.of(output), clips);
    }

    boolean tick(Minecraft client) {
        if (client.gui.screen() != null) {
            return false;
        }
        if (clip == clips.size()) {
            // 异步回读全部落盘后才放测试继续。
            return saved == taken;
        }
        if (local == -WARMUP_TICKS) {
            prepare(client);
        }
        if (local >= 0) {
            Clip current = clips.get(clip);
            if (local == 0) {
                stage(client, current);
            }
            hold(current);
            if (local == LEAD_TICKS) {
                FIGURES.forEach(figure -> PlayerAnimations.play(figure.id(), current.id()));
            }
            capture(client, current);
            if (local + 1 == LEAD_TICKS + (int) Math.ceil(current.seconds() * 20) + TAIL_TICKS) {
                clip++;
                local = -1;
                if (clip == clips.size()) {
                    clear(client);
                    restore(client);
                }
            }
        }
        local++;
        return false;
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
        hudWasHidden = client.gui.hud.isHidden();
        fovBefore = client.options.fov().get();
        cameraBefore = client.options.getCameraType();
        if (!hudWasHidden) {
            client.gui.hud.toggle();
        }
        client.options.keyUp.setDown(false /* down */);
        client.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        client.options.setCameraType(CameraType.FIRST_PERSON);
        client.options.fov().set(FOV);
    }

    /** 界面藏着时第一人称的手不画，后面的吃喝视角测试会取到空画面，所以录完要还原。 */
    private void restore(Minecraft client) {
        if (client.gui.hud.isHidden() != hudWasHidden) {
            client.gui.hud.toggle();
        }
        client.options.fov().set(fovBefore);
        client.options.setCameraType(cameraBefore);
    }

    private static void clear(Minecraft client) {
        for (int index = 0; index < FIGURES.size(); index++) {
            PlayerAnimations.stopAll(FIGURES.get(index).id());
            if (client.level.getEntity(FIRST_ENTITY_ID + index) != null) {
                client.level.removeEntity(FIRST_ENTITY_ID + index, Entity.RemovalReason.DISCARDED);
            }
        }
    }

    /** 拔剑到手以前、收剑离手以后手里是空的，时刻照 held_moments.json。 */
    private void hold(Clip clip) {
        double seconds = (local - LEAD_TICKS) / 20.0;
        JsonObject moments = heldMoments.getAsJsonObject(clip.id());
        boolean held = moments == null
                || (moments.has("equip") ? seconds >= moments.get("equip").getAsDouble()
                        : seconds < moments.get("release").getAsDouble());
        for (RemotePlayer subject : subjects) {
            var stack = ItemStack.EMPTY;
            if (held) {
                stack = new ItemStack(Items.IRON_SWORD);
                stack.set(DataComponents.ITEM_MODEL,
                        Identifier.fromNamespaceAndPath("meridian_forge", clip.model()));
            }
            if (subject.getMainHandItem().isEmpty() == held) {
                subject.setItemInHand(InteractionHand.MAIN_HAND, stack);
            }
        }
    }

    private static JsonObject readHeldMoments() {
        try (var stream = WeaponIdleRecording.class
                .getResourceAsStream("/assets/kizuna_players_animation/held_moments.json")) {
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException failure) {
            throw new IllegalStateException("读不了 held_moments.json", failure);
        }
    }

    private void stage(Minecraft client, Clip clip) {
        clear(client);
        subjects.clear();
        // 录一整趟要好几个游戏小时，每段都拨回正午，不然后面的段在夜里。
        var server = client.getSingleplayerServer();
        server.execute(() -> server.getCommands().performPrefixedCommand(
                server.createCommandSourceStack(), "time set noon"));
        for (int index = 0; index < FIGURES.size(); index++) {
            Figure figure = FIGURES.get(index);
            var subject = new RemotePlayer(client.level, new GameProfile(figure.id(), "Weapon" + index));
            subject.setId(FIRST_ENTITY_ID + index);
            subject.snapTo(client.player.position().add(figure.side(), 0, DISTANCE), figure.yaw(), 0);
            subject.setYHeadRot(figure.yaw());
            subject.setYBodyRot(figure.yaw());
            subject.setOldPosAndRot();
            // 头和身子上一刻的朝向也要对上，不然第一帧从正南转过来。
            subject.yHeadRotO = figure.yaw();
            subject.yBodyRotO = figure.yaw();
            subject.setMainArm(HumanoidArm.RIGHT);
            client.level.addEntity(subject);
            subjects.add(subject);
        }
        client.setCameraEntity(client.player);
        client.player.setYRot(0);
        client.player.setXRot(CAMERA_PITCH);
    }

    private void capture(Minecraft client, Clip clip) {
        Path path = directory.resolve("%s-%04d.png".formatted(clip.id(), local));
        var renderer = client.gameRenderer;
        renderer.update(DeltaTracker.ONE);
        renderer.extract(DeltaTracker.ONE, true /* renderLevel */);
        renderer.render(DeltaTracker.ONE, true /* renderLevel */);
        RenderSystem.getDevice().createCommandEncoder().submit();
        taken++;
        Screenshot.takeScreenshot(renderer.mainRenderTarget(), image -> {
            try (image) {
                image.writeToFile(path);
                saved++;
            } catch (IOException failure) {
                throw new IllegalStateException("无法写入实拍帧 " + path, failure);
            }
        });
    }
}
