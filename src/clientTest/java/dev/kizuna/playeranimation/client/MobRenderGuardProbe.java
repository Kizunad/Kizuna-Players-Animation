package dev.kizuna.playeranimation.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntitySpawnRequest;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 生物提交段兜底实拍：玩家面前摆四只登记了 PA 几何的生物，依次在各自专属的提交入口注入故障——
 * 村民的职业覆盖层（mob_overlay）、铜傀儡的发光眼（mob_emissive）、戴铁盔的僵尸的盔甲（armor）、
 * 尸壳的图层判断（layer）。每只出错后黏在原版上，每 tick 查一次没有挂回 PA 帧（不闪），各拍一张；
 * 四只都黏住后再隔一秒拍一张。图存运行目录 render-guard-frames/。
 */
final class MobRenderGuardProbe {
    /** 一只生物和打在它身上的提交入口。 */
    record Target(String type, int id, String entry, float lateral) { }

    static final List<Target> TARGETS = List.of(
            new Target("villager", 700101, "mob_overlay", -4.5f),
            new Target("copper_golem", 700102, "mob_emissive", -2f),
            new Target("zombie", 700103, "armor", 2f),
            new Target("husk", 700104, "layer", 4.5f));

    /** 画面中段与没摆生物的底片不同的像素比例。 */
    static final Map<String, Double> VISIBLE = new LinkedHashMap<>();
    /** 摆好后各生物是否挂着 PA 帧（注入前应全为 true，否则测不到提交段）。 */
    static final Map<String, Boolean> ATTACHED_BEFORE = new LinkedHashMap<>();
    /** 注入后第几 tick 黏到原版上（-1 即没黏住）。 */
    static final Map<String, Integer> STUCK_AFTER = new LinkedHashMap<>();
    /** 黏住之后又挂回 PA 帧的 tick 数（应为 0）。 */
    static final Map<String, Integer> ATTACHED_WHILE_STUCK = new LinkedHashMap<>();
    static Set<String> faulted = Set.of();
    static boolean playerStuck;
    static int warnedKinds = -1;
    static boolean done;

    private static final Path FRAMES = Path.of("render-guard-frames");
    private static final int SETTLE_TICKS = 20;
    private static final int PIXEL_THRESHOLD = 60;
    private static final float AHEAD = 5f;

    private static final String HOLD_CLIP = "walk";
    private final List<LivingEntity> mobs = new java.util.ArrayList<>();
    private int tick = -1;
    private int pending;
    private int[] empty;
    private int stepStart = -1;
    private CameraType oldCamera;

    boolean tick(Minecraft client) {
        if (done) {
            return true;
        }
        if (client.gui.screen() != null) {
            return false;
        }
        tick++;
        int steps = TARGETS.size();
        // 时间线：0 准备 → S 拍空底片 → S+1 摆生物 → 2S 拍正常 → 每段 S tick 注入一只 → 末尾再等 S 拍一张。
        if (tick == 0) {
            try {
                Files.createDirectories(FRAMES);
            } catch (IOException failure) {
                throw new IllegalStateException("无法创建兜底实拍目录", failure);
            }
            oldCamera = client.options.getCameraType();
            client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            RenderGuard.resetForTest();
            RenderGuard.strictOverride(false);
        } else if (tick == SETTLE_TICKS) {
            capture(client, "mob-empty");
        } else if (tick == SETTLE_TICKS + 1) {
            spawn(client);
        } else if (tick == SETTLE_TICKS * 2) {
            for (Target target : TARGETS) {
                ATTACHED_BEFORE.put(target.type(), attached(client, target.id()));
            }
            capture(client, "mob-normal");
        }
        for (int step = 0; step < steps; step++) {
            int start = SETTLE_TICKS * (2 + step) + 1;
            Target target = TARGETS.get(step);
            if (tick == start) {
                stepStart = tick;
                STUCK_AFTER.put(target.type(), -1);
                ATTACHED_WHILE_STUCK.put(target.type(), 0);
                RenderGuard.submitFaultForTest(target.entry(), target.id(),
                        () -> new IllegalStateException("测试注入的生物提交段故障"));
            }
            if (tick > start && tick < start + SETTLE_TICKS) {
                watch(client, target);
            }
            if (tick == start + SETTLE_TICKS - 1) {
                capture(client, "mob-" + target.entry() + "-fallback");
            }
        }
        int after = SETTLE_TICKS * (2 + steps) + 1;
        if (tick > SETTLE_TICKS * 2 && tick < after + SETTLE_TICKS) {
            // 已经黏住的生物在后面几段里一直盯着，不许挂回 PA（会闪）。
            for (Target target : TARGETS) {
                Integer stuck = STUCK_AFTER.get(target.type());
                if (stuck != null && stuck >= 0 && attached(client, target.id())) {
                    ATTACHED_WHILE_STUCK.merge(target.type(), 1, Integer::sum);
                }
            }
        }
        if (tick == after + SETTLE_TICKS - 1) {
            capture(client, "mob-later");
        }
        if (tick == after + SETTLE_TICKS) {
            faulted = RenderGuard.faultedForTest();
            playerStuck = RenderGuard.stuckToVanilla(client.player.getId());
            warnedKinds = RenderGuard.warnedKinds();
            RenderGuard.submitFaultForTest(null);
            RenderGuard.releaseStuck();
            RenderGuard.strictOverride(null);
            for (LivingEntity mob : mobs) {
                PlayerAnimationClient.PLAYBACK.remove(mob.getId());
                client.level.removeEntity(mob.getId(), Entity.RemovalReason.DISCARDED);
            }
            client.options.setCameraType(oldCamera);
        }
        if (tick > after + SETTLE_TICKS && pending == 0) {
            done = true;
            return true;
        }
        return false;
    }

    private void watch(Minecraft client, Target target) {
        if (STUCK_AFTER.get(target.type()) < 0) {
            if (RenderGuard.stuckToVanilla(target.id())) {
                STUCK_AFTER.put(target.type(), tick - stepStart);
                // 故障只打一次就撤掉：若兜底只退 200ms，之后 PA 会回来、画面来回跳，下面就数得到。
                RenderGuard.submitFaultForTest(null);
            }
        }
    }

    private void spawn(Minecraft client) {
        // 只验证帧接管和兜底；几何借玩家骨架，原版模型才是兜底后应看到的样子。
        try (var stream = client.getResourceManager()
                .getResourceOrThrow(PlayerAssets.id("geo/player_skeleton.geo.json")).open()) {
            MobAnimationRegistry.register(new MobAnimationRegistry.Registration("geometry.player.classic",
                    stream.readAllBytes(), TARGETS.stream().map(t -> "minecraft:" + t.type()).toList(), ""));
        } catch (IOException failure) {
            throw new IllegalStateException("无法读取测试几何", failure);
        }
        var player = client.player;
        float yaw = player.getYRot();
        double radians = Math.toRadians(yaw);
        double forwardX = -Math.sin(radians);
        double forwardZ = Math.cos(radians);
        for (Target target : TARGETS) {
            EntitySpawnRequest request = new EntitySpawnRequest(EntitySpawnReason.COMMAND, true /* ignoreChecks */);
            LivingEntity mob = (LivingEntity) BuiltInRegistries.ENTITY_TYPE
                    .getOptional(Identifier.fromNamespaceAndPath("minecraft", target.type()))
                    .orElseThrow()
                    .create(client.level, request);
            mob.setId(target.id());
            // 站在玩家前方一排，面朝镜头。
            double x = player.getX() + forwardX * AHEAD - forwardZ * target.lateral();
            double z = player.getZ() + forwardZ * AHEAD + forwardX * target.lateral();
            mob.setPos(x, player.getY(), z);
            mob.setYRot(yaw + 180f);
            mob.setYBodyRot(yaw + 180f);
            mob.setYHeadRot(yaw + 180f);
            if ("armor".equals(target.entry())) {
                mob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
                mob.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            }
            client.level.addEntity(mob);
            mobs.add(mob);
        }
        // 帧接管要有播放源；别的附属只给部分生物起自动层（铜傀儡没有），这里统一定在公共步行池的同一帧上。
        for (Target target : TARGETS) {
            PlayerAnimationClient.PLAYBACK.scrubEntity(target.id(), HOLD_CLIP, 0.25f);
        }
    }

    private static boolean attached(Minecraft client, int id) {
        Entity entity = client.level.getEntity(id);
        if (entity == null) {
            return false;
        }
        var renderer = client.getEntityRenderDispatcher().getRenderer(entity);
        return EntityFrame.of(renderer.createRenderState(entity, 0.5f)) != null;
    }

    private void capture(Minecraft client, String name) {
        pending++;
        Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                int[] pixels = image.getPixels();
                if (empty == null) {
                    empty = pixels;
                } else {
                    VISIBLE.put(name, changed(image.getWidth(), image.getHeight(), pixels));
                }
                image.writeToFile(FRAMES.resolve(name + ".png"));
            } catch (IOException failure) {
                throw new IllegalStateException("无法写入生物兜底实拍 " + name, failure);
            } finally {
                pending--;
            }
        });
    }

    private double changed(int width, int height, int[] pixels) {
        // 生物站在画面中段一排；数中间一半高度、全宽（玩家两张都在，抵消）。
        int changed = 0;
        int total = 0;
        for (int y = height / 4; y < height * 3 / 4; y++) {
            for (int x = 0; x < width; x++) {
                int a = empty[y * width + x];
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
