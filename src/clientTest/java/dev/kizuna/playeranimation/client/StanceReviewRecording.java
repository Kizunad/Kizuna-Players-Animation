package dev.kizuna.playeranimation.client;

import dev.kizuna.playeranimation.animation.StanceCatalog;
import dev.kizuna.playeranimation.animation.StanceCatalog.StanceClass;
import dev.kizuna.playeranimation.server.ServerPlayerAnimations;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * 战斗架势接线实拍：同一个玩家空手切三种、拿剑切三种，每种走一遍进入、待机、走、跑、出一招、退出。
 * 选择、进出都走真实发包。每刻两张：front 斜前、side 侧面；shots.tsv 记每一刻在拍什么。只在设了 KPA_STANCE_FRAMES 时录，
 * 平时也跑一遍不存图，核对摆的是选的那一种。
 */
public final class StanceReviewRecording {
    private enum Step {
        BEFORE("站着", 10), ENTER("进入", 30), IDLE("待机", 40), WALK("走", 34), RUN("跑", 34), STOP("停步", 14),
        SWING("普攻", 8), SWUNG("收回架势", 16), FORM("出一招", 20), BACK("收回架势", 24), LEAVE("退出", 26);

        private final String label;
        private final int ticks;

        Step(String label, int ticks) {
            this.label = label;
            this.ticks = ticks;
        }
    }

    /** item 决定算哪一类，model 是画出来的兵器；空手两样都是空的。 */
    private record Take(StanceClass kind, String variant, String name, Item item, String model) {
        Take(StanceClass kind, String variant, String name) {
            this(kind, variant, name, kind == StanceClass.SWORD ? Items.IRON_SWORD : Items.AIR, "dingda_sword");
        }
    }

    /** 长剑、长刀的刃尖柄尾，锤子拄着和扛着；KPA_STANCE_SET=long 时录这一组。铁锹在测试资源里算单手刀。 */
    private static final List<Take> LONG = List.of(
            new Take(StanceClass.SWORD, "sword_back", "背剑（听松剑）", Items.IRON_SWORD, "menpai_sword"),
            new Take(StanceClass.SWORD, "sword_low", "垂剑斜指（听松剑）", Items.IRON_SWORD, "menpai_sword"),
            new Take(StanceClass.SABER, "saber_high", "举刀过头（流云雁翎刀）", Items.IRON_SHOVEL, "menpai_saber"),
            new Take(StanceClass.SABER, "saber_drag", "拖刀（流云雁翎刀）", Items.IRON_SHOVEL, "menpai_saber"),
            new Take(StanceClass.SABER, "saber_cross", "横刀胸前（流云雁翎刀）", Items.IRON_SHOVEL, "menpai_saber"),
            new Take(StanceClass.HEAVY, "heavy_planted", "拄地，走动扛肩（方头锻铁锤）", Items.IRON_AXE, "dingda_hammer"));
    private static final List<Take> TAKES = "long".equals(System.getenv("KPA_STANCE_SET")) ? LONG : List.of(
            new Take(StanceClass.UNARMED, "unarmed_santi", "三体式"),
            new Take(StanceClass.UNARMED, "unarmed_crane", "鹤形"),
            new Take(StanceClass.UNARMED, "unarmed_beast", "低伏扑击"),
            new Take(StanceClass.SWORD, "sword_level", "中平前指"),
            new Take(StanceClass.SWORD, "sword_high", "高举过头"),
            new Take(StanceClass.SWORD, "sword_back", "背剑"));
    private static final int WARMUP_TICKS = 240;
    /** 离测试场远些，光柱和结构框不进画面；到了那边区块画出来再铺地。 */
    private static final int AWAY = 600;
    private static final int FLOOR_TICKS = 60;
    private static final int LENGTH = java.util.Arrays.stream(Step.values()).mapToInt(step -> step.ticks).sum();
    private static final float FRONT = 35;
    private static final float SIDE = 90;
    private static final int WIDTH = 720;
    private static final int HEIGHT = 720;
    /** 存图时画两张要好几刻的工夫，服务端照常走的话一下挥手在两张之间就过完了；出手前后把两端都放慢。 */
    private static final int SLOW_RATE = 2;
    private static Float angle;
    private static Vec3 start;
    private static Vec3 home;

    private final Path directory = System.getenv("KPA_STANCE_FRAMES") == null ? null
            : Path.of(System.getenv("KPA_STANCE_FRAMES"));
    private final List<String> shots = new ArrayList<>();
    private int frame = -WARMUP_TICKS;
    private RecordingView before;
    /** 上一次收回架势以来看见过的出手剪辑。 */
    private final Set<String> strikes = new HashSet<>();

    /** 镜头此刻在玩家的哪一侧（相对视线的度数）；没在录是 null。 */
    public static Float angle() {
        return angle;
    }

    boolean tick(Minecraft client) {
        if (client.gui.screen() != null) {
            return false;
        }
        if (frame == -WARMUP_TICKS) {
            prepare(client);
        }
        if (frame == -FLOOR_TICKS) {
            command(client, "execute at @p run fill ~-8 ~-1 ~-8 ~8 ~-1 ~40 smooth_sandstone",
                    "execute at @p run fill ~-8 ~ ~-8 ~8 ~3 ~40 air");
        }
        if (frame >= 0 && frame < TAKES.size() * LENGTH) {
            Take take = TAKES.get(frame / LENGTH);
            int local = frame % LENGTH;
            Step step = Step.BEFORE;
            for (Step next : Step.values()) {
                step = next;
                if (local < next.ticks) {
                    break;
                }
                local -= next.ticks;
            }
            act(client, take, step, local);
            check(client, take, step, local);
            capture(client, take, step);
        }
        frame++;
        if (frame < TAKES.size() * LENGTH) {
            return false;
        }
        if (frame == TAKES.size() * LENGTH) {
            finish(client);
        }
        return true;
    }

    private void prepare(Minecraft client) {
        command(client, "time set noon", "weather clear", "gamemode creative @a",
                "difficulty peaceful");
        home = client.player.position();
        command(client, "tp @p %.2f %.2f %.2f 0 0".formatted(home.x - AWAY, home.y, home.z));
        before = RecordingView.hideHud(client);
        client.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
        client.options.fov().set(50);
        if (directory != null) {
            try {
                Files.createDirectories(directory);
            } catch (IOException failure) {
                throw new IllegalStateException("无法创建实拍帧目录", failure);
            }
        }
    }

    private static void command(Minecraft client, String... commands) {
        var server = client.getSingleplayerServer();
        server.execute(() -> {
            for (String command : commands) {
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
            }
        });
    }

    private void act(Minecraft client, Take take, Step step, int local) {
        client.player.setYRot(0);
        client.player.setXRot(0);
        press(client.options.keyUp, step == Step.WALK || step == Step.RUN);
        press(client.options.keySprint, step == Step.RUN);
        if (step == Step.RUN) {
            client.player.setSprinting(true);
        } else if (step == Step.STOP) {
            client.player.setSprinting(false);
        }
        if (local != 0) {
            return;
        }
        switch (step) {
            case BEFORE -> {
                hold(client, take);
                // 每一种都从同一处起步，跑不出铺好的地。
                if (start == null) {
                    start = client.player.position();
                }
                command(client, "tp @p %.2f %.2f %.2f 0 0".formatted(start.x, start.y, start.z));
                PlayerStances.choose(take.kind(), take.variant());
            }
            case ENTER -> PlayerStances.stand(true);
            case STOP -> rate(client, SLOW_RATE);
            case SWING -> client.player.swing(InteractionHand.MAIN_HAND);
            case FORM -> {
                var server = client.getSingleplayerServer();
                server.execute(() -> ServerPlayerAnimations.play(server.getPlayerList().getPlayers().getFirst(),
                        form(take)));
            }
            case LEAVE -> {
                rate(client, 20);
                PlayerStances.stand(false);
            }
            default -> { }
        }
    }

    private void rate(Minecraft client, int ticksPerSecond) {
        if (directory != null) {
            command(client, "tick rate " + ticksPerSecond);
        }
    }

    private static String form(Take take) {
        return take.kind() != StanceClass.UNARMED ? "taiji_huangfeng_rudong" : "quanjiao_zhiquan";
    }

    private static void press(KeyMapping key, boolean down) {
        key.setDown(down);
    }

    private static void hold(Minecraft client, Take take) {
        // 服务端按它自己那份背包认类别，两端都要换。
        var server = client.getSingleplayerServer();
        server.execute(() -> server.getPlayerList().getPlayers().getFirst()
                .setItemInHand(InteractionHand.MAIN_HAND, held(take)));
        client.player.setItemInHand(InteractionHand.MAIN_HAND, held(take));
    }

    private static ItemStack held(Take take) {
        if (take == null || take.item() == Items.AIR) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = new ItemStack(take.item());
        stack.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath("meridian_forge", take.model()));
        return stack;
    }

    private void check(Minecraft client, Take take, Step step, int local) {
        // 每一步末尾核一次：在播的架势只能是选的那一种，步子只在走跑时有；普攻和那一招都得真的播出来过。
        var playback = PlayerAnimationClient.PLAYBACK.player(client.player.getUUID());
        List<String> active = playback == null ? List.of() : playback.active(PlayerPlayback.now(0)).stream()
                .map(playing -> playing.entry().id()).toList();
        active.stream().filter(id -> !id.startsWith("stance_")).forEach(strikes::add);
        if (local != step.ticks - 1) {
            return;
        }
        if (step == Step.SWUNG || step == Step.BACK) {
            // 锹、斧顶替刀、锤，原版把它们的一挥算作采掘。
            String swing = take.item() == Items.IRON_SHOVEL || take.item() == Items.IRON_AXE ? "mine_main" : "attack_main";
            String strike = step == Step.SWUNG ? swing : form(take);
            // 原版一挥只有六刻，不放慢时掉一帧就看不见，只在录像那趟查；功法式每趟都查。
            boolean seen = strikes.contains(strike) || step == Step.SWUNG && directory == null;
            if (!seen || active.contains(strike)) {
                throw new IllegalStateException(take.variant() + " 应当播过并收掉 " + strike + "，见过 " + strikes
                        + "，还在播 " + active);
            }
            strikes.clear();
        }
        List<String> stances = active.stream().filter(id -> id.startsWith("stance_")).sorted().toList();
        String own = "stance_" + take.variant();
        boolean beast = take.variant().equals("unarmed_beast");
        // 拄地的走起来扛在肩上；刚停下那一会儿还在换，不核。
        boolean planted = take.variant().equals(StanceCatalog.PLANTED);
        if (planted && step == Step.STOP) {
            return;
        }
        String moving = "stance_" + (planted ? StanceCatalog.SHOULDERED : take.variant());
        List<String> expected = switch (step) {
            case BEFORE, LEAVE -> List.of();
            case WALK -> beast ? List.of(own + "_walk") : List.of(moving + "_idle", "stance_walk_forward");
            case RUN -> beast ? List.of(own + "_run") : List.of("stance_run", moving + "_idle");
            default -> List.of(own + "_idle");
        };
        if (!stances.equals(expected.stream().sorted().toList())) {
            throw new IllegalStateException(take.variant() + " " + step + " 应当在播 " + expected + "，实际 " + stances);
        }
    }

    private void capture(Minecraft client, Take take, Step step) {
        if (directory == null) {
            return;
        }
        for (float side : new float[] {FRONT, SIDE}) {
            angle = side;
            ClientFrames.capture(client, directory.resolve("%s-%05d.png".formatted(side == FRONT ? "front" : "side",
                    frame)), WIDTH, HEIGHT);
        }
        shots.add(frame + "\t" + take.variant() + "\t" + take.name() + "\t" + step.label);
    }

    private void finish(Minecraft client) {
        angle = null;
        press(client.options.keyUp, false);
        press(client.options.keySprint, false);
        hold(client, null);
        // 录得久会拍到半夜，后面几段兜底实拍按亮度数像素，天黑就数不够。
        command(client, "time set noon", "tp @p %.2f %.2f %.2f 0 0".formatted(home.x, home.y, home.z));
        before.restore(client);
        if (directory != null) {
            try {
                Files.write(directory.resolve("shots.tsv"), shots);
            } catch (IOException failure) {
                throw new IllegalStateException("无法写实拍清单", failure);
            }
        }
    }
}
