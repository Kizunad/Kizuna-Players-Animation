package dev.kizuna.playeranimation.client;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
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
import net.minecraft.world.phys.Vec3;

/**
 * 藤牌实拍：举起、举稳、挡一下（整幅、半幅各一次）、放下，一口气连播。站着的三组画面左边是正面、右边是侧面；走着的一组一个人横穿画面。
 * 机器慢的时候客户端画一帧要追好几刻，等正常出画会漏刻，所以每刻自己重画一遍再截，帧名 <组>-<序号>.png，相邻两帧就是相邻两刻。
 * 只在设了 KPA_SHIELD_FRAMES 时录。
 */
final class ShieldRecording {
    /** 起播后第几刻停掉 stop、播 play，混合权重多少。 */
    private record Step(int tick, String stop, String play, float strength) { }
    private record Take(String name, String suffix, String mainModel, String offModel, boolean walking) { }
    private record Figure(UUID id, double side, float yaw) { }

    private static final String SHIELD = "rattan_shield";
    private static final String CLIP = "rattan_shield_";
    private static final List<Take> TAKES = List.of(
            new Take("right", "", SHIELD, null, false),
            new Take("left", "_off", null, SHIELD, false),
            new Take("left_sword", "_off", "dingda_sword", SHIELD, false),
            new Take("left_sword_walk", "_off", "dingda_sword", SHIELD, true));
    private static final List<Step> STEPS = List.of(
            new Step(0, null, "raise", 1),
            new Step(8, "raise", "hold", 1),
            new Step(36, null, "hit", 1),
            new Step(62, null, "hit", 0.5F),
            new Step(88, "hold", "lower", 1));
    private static final double DISTANCE = 4.6;
    private static final double SIDE = 1.7;
    /** 站在画面两边的人各转这么多，正面才正对镜头，侧面才是正侧。 */
    private static final float SIDE_ANGLE = (float) Math.toDegrees(Math.atan2(SIDE, DISTANCE));
    // 26.2 按 UUID 选默认皮肤，这两个账号都取粗臂 Steve（每 18 个一轮）。
    private static final UUID FIRST = UUID.fromString("00000000-0000-0000-0000-00000000000f");
    private static final UUID SECOND = UUID.fromString("00000000-0000-0000-0000-000000000021");
    private static final List<Figure> STANDING = List.of(
            new Figure(FIRST, SIDE, 180 - SIDE_ANGLE), new Figure(SECOND, -SIDE, 90 + SIDE_ANGLE));
    /** 朝 -X 走，从画面左边进、右边出。 */
    private static final double WALK_START = 5;
    private static final double WALK_STEP = 0.09;
    private static final double WALK_DISTANCE = 6.5;
    private static final List<Figure> WALKING = List.of(new Figure(FIRST, WALK_START, 90));
    private static final int FIRST_ENTITY_ID = Integer.MAX_VALUE - 4;
    private static final int WARMUP_TICKS = 80;
    private static final int LEAD_TICKS = 8;
    private static final int LENGTH_TICKS = LEAD_TICKS + 88 + 12 + 8;
    private static final float CAMERA_PITCH = 6;
    private static final int FOV = 50;
    private final Path directory;
    private int take;
    private int local = -WARMUP_TICKS;
    private int taken;
    private int saved;
    private RecordingView before;

    private ShieldRecording(Path directory) {
        this.directory = directory;
    }

    static ShieldRecording requested() {
        String output = System.getenv("KPA_SHIELD_FRAMES");
        return output == null ? null : new ShieldRecording(Path.of(output));
    }

    boolean tick(Minecraft client) {
        if (client.gui.screen() != null) {
            return false;
        }
        if (take == TAKES.size()) {
            // 异步回读全部落盘后才放测试继续。
            return saved == taken;
        }
        if (local == -WARMUP_TICKS) {
            prepare(client);
        }
        if (local >= 0) {
            Take current = TAKES.get(take);
            if (local == 0) {
                stage(client, current);
            }
            if (current.walking()) {
                Vec3 target = client.player.position().add(WALK_START - WALK_STEP * local, 0, WALK_DISTANCE);
                client.level.getEntity(FIRST_ENTITY_ID).moveOrInterpolateTo(target, 90, 0);
            }
            play(current);
            capture(client, current);
            if (local + 1 == LENGTH_TICKS) {
                take++;
                local = -1;
                if (take == TAKES.size()) {
                    clear(client);
                    before.restore(client);
                }
            }
        }
        local++;
        return false;
    }

    private static List<Figure> figures(Take take) {
        return take.walking() ? WALKING : STANDING;
    }

    private void play(Take current) {
        for (Step step : STEPS) {
            if (local != LEAD_TICKS + step.tick()) {
                continue;
            }
            for (Figure figure : figures(current)) {
                if (step.stop() != null) {
                    PlayerAnimations.stop(figure.id(), CLIP + step.stop() + current.suffix());
                }
                PlayerAnimationClient.PLAYBACK.play(figure.id(), CLIP + step.play() + current.suffix(),
                        null, "shield-" + step.tick(), 1, step.strength());
            }
        }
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
        before = RecordingView.hideHud(client);
        client.options.keyUp.setDown(false /* down */);
        client.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        client.options.setCameraType(CameraType.FIRST_PERSON);
        client.options.fov().set(FOV);
    }

    private static void clear(Minecraft client) {
        for (int index = 0; index < STANDING.size(); index++) {
            PlayerAnimations.stopAll(STANDING.get(index).id());
            if (client.level.getEntity(FIRST_ENTITY_ID + index) != null) {
                client.level.removeEntity(FIRST_ENTITY_ID + index, Entity.RemovalReason.DISCARDED);
            }
        }
    }

    private static void stage(Minecraft client, Take take) {
        clear(client);
        List<Figure> figures = figures(take);
        for (int index = 0; index < figures.size(); index++) {
            Figure figure = figures.get(index);
            var subject = new RemotePlayer(client.level, new GameProfile(figure.id(), "Shield" + index));
            subject.setId(FIRST_ENTITY_ID + index);
            subject.snapTo(client.player.position().add(figure.side(), 0, take.walking() ? WALK_DISTANCE : DISTANCE),
                    figure.yaw(), 0);
            subject.setYHeadRot(figure.yaw());
            subject.setYBodyRot(figure.yaw());
            subject.setOldPosAndRot();
            // 头和身子上一刻的朝向也要对上，不然第一帧从正南转过来。
            subject.yHeadRotO = figure.yaw();
            subject.yBodyRotO = figure.yaw();
            subject.setMainArm(HumanoidArm.RIGHT);
            subject.setItemInHand(InteractionHand.MAIN_HAND, modelled(take.mainModel()));
            subject.setItemInHand(InteractionHand.OFF_HAND, modelled(take.offModel()));
            client.level.addEntity(subject);
        }
        client.setCameraEntity(client.player);
        client.player.setYRot(0);
        client.player.setXRot(CAMERA_PITCH);
    }

    private static ItemStack modelled(String model) {
        if (model == null) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = new ItemStack(Items.IRON_SWORD);
        stack.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath("meridian_forge", model));
        return stack;
    }

    private void capture(Minecraft client, Take current) {
        Path path = directory.resolve("%s-%04d.png".formatted(current.name(), local));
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
