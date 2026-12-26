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
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 刀、锤、内功、苇间剑四族的客户端实拍（orch 12-04，BLADE-HEAVY-INNER-FAMILY-TASK.md 合并前补拍）。
 * 每族起手、中段、终式三式，每式侧面、正面各拍一段（旋锤、缠头另加背面），orch 审查后返工的几式也拍；一帧对应一个游戏 tick，帧名 <剪辑>-<视角>-<序号>.png。
 * 刀还没有物品，暂拿铁剑；锤拿原版重锤；内功空手。只在设了 KPA_FAMILY_FRAMES 时录。
 */
final class FamilyReviewRecording {
    private record Clip(String id, double seconds, Item item, List<String> views, String model) {
        Clip(String id, double seconds, Item item) {
            this(id, seconds, item, List.of("side", "front"), null);
        }
        Clip(String id, double seconds, Item item, List<String> views) {
            this(id, seconds, item, views, null);
        }
        /** 拿着测试资源里的立体兵器模型拍，正面在前。 */
        static Clip weapon(String id, double seconds, String model) {
            return new Clip(id, seconds, Items.IRON_SWORD, List.of("front", "side"), model);
        }
    }
    private record Shot(Clip clip, String view, float yaw, int start) { }

    private static final List<Clip> CLIPS = List.of(
            new Clip("dao_xiepi", 0.75, Items.IRON_SWORD),
            new Clip("dao_tuodao", 0.8, Items.IRON_SWORD),
            new Clip("dao_beiliao", 0.85, Items.IRON_SWORD),
            // 返工的重脊终式：缠头要看得出刀背绕过脑后
            new Clip("dao_chantou", 1.0, Items.IRON_SWORD, List.of("side", "front", "back")),
            new Clip("chui_duanchui", 1.1, Items.MACE),
            new Clip("chui_bengdi", 1.3, Items.MACE),
            // 旋锤锤头贴后背：正面、背面都拍，看有没有穿进身体
            new Clip("chui_xuanzhen", 1.3, Items.MACE, List.of("side", "front", "back")),
            new Clip("inner_lvxi", 4.3, null),
            new Clip("inner_anxiong", 4.55, null),
            new Clip("inner_xiedan", 5.7, null),
            new Clip("wj_chuanwei", 0.9, Items.IRON_SWORD),
            new Clip("wj_pengjian", 1.15, Items.IRON_SWORD),
            // 返工的两式：和跃波进刺、穿苇直刺对照
            new Clip("wj_tanwei", 1.25, Items.IRON_SWORD),
            new Clip("wj_chougao", 0.85, Items.IRON_SWORD),
            new Clip("wj_yuebo", 0.9, Items.IRON_SWORD),
            new Clip("wj_raozhuang", 1.2, Items.IRON_SWORD));
    /** 神兵待机六段样板，拿乙组定稿的折铁长剑、流云雁翎刀；只在设了 KPA_WEAPONIDLE_FRAMES 时录。 */
    private static final List<Clip> WEAPON_IDLE = List.of(
            Clip.weapon("weaponidle_sword_flourish", 3.6, "dingda_sword"),
            Clip.weapon("weaponidle_sword_toss", 3.1, "dingda_sword"),
            Clip.weapon("weaponidle_sword_form_one", 8.2, "dingda_sword"),
            Clip.weapon("weaponidle_saber_spin", 3.6, "menpai_saber"),
            Clip.weapon("weaponidle_spirit_orbit", 5.8, "dingda_sword"),
            Clip.weapon("weaponidle_spirit_hover", 5.2, "dingda_sword"),
            // 鞘的拔、收：这里只看剑在手里的轨迹，鞘的挂件在 Forge 仓。
            Clip.weapon("iron_hoop_sheath_draw", 1.45, "dingda_sword"),
            Clip.weapon("iron_hoop_sheath_stow", 1.65, "dingda_sword"),
            Clip.weapon("falling_star_sheath_draw", 1.65, "falling_star"),
            Clip.weapon("falling_star_sheath_stow", 1.9, "falling_star"),
            Clip.weapon("baleful_star_sheath_draw", 1.6, "baleful_star"),
            Clip.weapon("baleful_star_sheath_stow", 1.8, "baleful_star"),
            Clip.weapon("tide_bone_sheath_draw", 1.55, "tide_bone"),
            Clip.weapon("tide_bone_sheath_stow", 1.8, "tide_bone"));
    // 26.2 按 UUID 选默认皮肤，这个账号取粗臂 Steve（同 GuardReviewRecording）。
    private static final UUID WIDE_ID = UUID.fromString("00000000-0000-0000-0000-00000000000f");
    private static final int SUBJECT_ENTITY_ID = Integer.MAX_VALUE - 1;
    private static final int WARMUP_TICKS = 80;
    private static final int LEAD_TICKS = 10;
    private static final int TAIL_TICKS = 16;
    private static final double SUBJECT_DISTANCE = 3.6;
    private static final float SUBJECT_PITCH = 10;
    private static final int REVIEW_FOV = 50;
    private final Path directory;
    private final List<Shot> shots = new ArrayList<>();
    private final int total;
    private RemotePlayer subject;
    private int frame = -WARMUP_TICKS;
    private int saved;
    private RecordingView before;

    private FamilyReviewRecording(Path directory, List<Clip> clips) {
        this.directory = directory;
        int start = 0;
        for (Clip clip : clips) {
            for (String view : clip.views()) {
                float yaw = switch (view) {
                    case "side" -> 90;
                    case "front" -> 180;
                    default -> 0;   // back：背对镜头
                };
                shots.add(new Shot(clip, view, yaw, start));
                start += length(clip);
            }
        }
        total = start;
    }

    static FamilyReviewRecording requested() {
        String weapons = System.getenv("KPA_WEAPONIDLE_FRAMES");
        if (weapons != null) {
            return new FamilyReviewRecording(Path.of(weapons), WEAPON_IDLE);
        }
        String output = System.getenv("KPA_FAMILY_FRAMES");
        return output == null ? null : new FamilyReviewRecording(Path.of(output), CLIPS);
    }

    private static int length(Clip clip) {
        return LEAD_TICKS + (int) Math.ceil(clip.seconds() * 20) + TAIL_TICKS;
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
            if (saved == total && subject != null) {
                PlayerAnimations.stopAll(subject.getUUID());
                client.level.removeEntity(subject.getId(), Entity.RemovalReason.DISCARDED);
                subject = null;
            }
            if (saved == total) {
                before.restore(client);
            }
            return saved == total;
        }
        if (frame >= 0) {
            Shot shot = current();
            int local = frame - shot.start();
            if (local == 0) {
                film(client, shot);
            }
            if (local == LEAD_TICKS) {
                PlayerAnimations.play(WIDE_ID, shot.clip().id());
            }
            capture(client, shot, local);
        }
        frame++;
        return false;
    }

    private Shot current() {
        Shot found = shots.get(0);
        for (Shot shot : shots) {
            if (shot.start() <= frame) {
                found = shot;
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
        before = RecordingView.hideHud(client);
        client.options.keyUp.setDown(false /* down */);
        client.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        client.options.setCameraType(CameraType.FIRST_PERSON);
        client.options.fov().set(REVIEW_FOV);
    }

    private void film(Minecraft client, Shot shot) {
        // 观察者视角拍另一名客户端玩家（右手为主手），朝向固定：侧面让它面朝东，正面让它面朝镜头。
        if (subject != null) {
            PlayerAnimations.stopAll(subject.getUUID());
            client.level.removeEntity(subject.getId(), Entity.RemovalReason.DISCARDED);
        }
        subject = new RemotePlayer(client.level, new GameProfile(WIDE_ID, "Family"));
        subject.setId(SUBJECT_ENTITY_ID);
        subject.snapTo(client.player.position().add(0, 0, SUBJECT_DISTANCE), shot.yaw(), 0);
        subject.setYHeadRot(shot.yaw());
        subject.setYBodyRot(shot.yaw());
        subject.setOldPosAndRot();
        subject.setMainArm(HumanoidArm.RIGHT);
        Item item = shot.clip().item();
        ItemStack held = item == null ? ItemStack.EMPTY : new ItemStack(item);
        if (shot.clip().model() != null) {
            held.set(DataComponents.ITEM_MODEL,
                    Identifier.fromNamespaceAndPath("meridian_forge", shot.clip().model()));
        }
        subject.setItemInHand(InteractionHand.MAIN_HAND, held);
        client.level.addEntity(subject);
        PlayerAnimations.stopAll(WIDE_ID);
        PlayerAnimations.play(WIDE_ID, "stance_idle");
        client.setCameraEntity(client.player);
        client.player.setYRot(0);
        client.player.setXRot(SUBJECT_PITCH);
    }

    private void capture(Minecraft client, Shot shot, int local) {
        Path path = directory.resolve("%s-%s-%04d.png".formatted(shot.clip().id(), shot.view(), local));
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
