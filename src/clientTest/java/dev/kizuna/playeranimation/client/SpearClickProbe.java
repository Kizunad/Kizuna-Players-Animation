package dev.kizuna.playeranimation.client;

import dev.kizuna.playeranimation.mixin.LivingEntityAccessor;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 第三人称拿矛在真实客户端里连点、按住攻击 30 秒、挥到一半换兵器、急迫效果中途消失，
 * 每刻记下原版 oAttackAnim/attackAnim、本刻挥手时长和渲染时可能取到的最大戳刺进度
 * （getAttackAnim 在帧插值逼近 1 时的值）。逐行写到运行目录的 spear-click-probe.txt，
 * 渲染线程因此崩掉时也留得下实际值。
 */
final class SpearClickProbe {
    /** 一刻取样：渲染能取到的最大进度、崩溃报告那一帧的插值 0.8799614 下的进度。 */
    record Sample(String phase, int tick, float oAttackAnim, float attackAnim, int swingTime, int duration,
                  float atCrashDelta, float upperBound) { }

    static final List<Sample> SAMPLES = new ArrayList<>();
    static final Map<String, Float> MAX_BY_PHASE = new LinkedHashMap<>();
    static final float CRASH_DELTA = 0.8799614f;

    private static final Path LOG = Path.of("spear-click-probe.txt");
    private static final int SETTLE_TICKS = 20;
    private static final float NEAR_ONE = 0.99999f;
    private static final int SPEAR_SLOT = 0;
    private static final int SWORD_SLOT = 1;

    private enum Action { NONE, CLICK, HOLD_ON, HOLD_OFF, SPEAR, HASTE_ON, HASTE_OFF, LOAD, SCROLL, REPLACE, DROP }

    /** 先拿 from 挥，再按 mode 换成 to；clickAfter：换完接着再点一下（连点时的下一下）。 */
    private record Swap(String name, Item from, Item to, Action mode, boolean clickAfter) { }

    private static final List<Swap> SWAPS = List.of(
            new Swap("sword_then_spear", Items.NETHERITE_SWORD, Items.NETHERITE_SPEAR, Action.SCROLL, true),
            new Swap("empty_then_spear", Items.AIR, Items.NETHERITE_SPEAR, Action.SCROLL, true),
            new Swap("spear_then_empty", Items.NETHERITE_SPEAR, Items.AIR, Action.SCROLL, true),
            new Swap("spear_then_sword", Items.NETHERITE_SPEAR, Items.NETHERITE_SWORD, Action.SCROLL, true),
            new Swap("wooden_then_netherite_spear", Items.WOODEN_SPEAR, Items.NETHERITE_SPEAR, Action.SCROLL, true),
            new Swap("netherite_then_wooden_spear", Items.NETHERITE_SPEAR, Items.WOODEN_SPEAR, Action.SCROLL, true),
            new Swap("copper_then_diamond_spear", Items.COPPER_SPEAR, Items.DIAMOND_SPEAR, Action.SCROLL, true),
            new Swap("diamond_then_copper_spear", Items.DIAMOND_SPEAR, Items.COPPER_SPEAR, Action.SCROLL, true),
            new Swap("sword_replaced_by_spear", Items.NETHERITE_SWORD, Items.NETHERITE_SPEAR, Action.REPLACE, false),
            new Swap("sword_replaced_by_spear_click", Items.NETHERITE_SWORD, Items.NETHERITE_SPEAR, Action.REPLACE,
                    true),
            new Swap("wooden_replaced_by_netherite_spear", Items.WOODEN_SPEAR, Items.NETHERITE_SPEAR,
                    Action.REPLACE, false),
            new Swap("spear_dropped_next_sword", Items.NETHERITE_SPEAR, Items.NETHERITE_SWORD, Action.DROP, true),
            new Swap("sword_dropped_next_spear", Items.NETHERITE_SWORD, Items.NETHERITE_SPEAR, Action.DROP, true));

    private record Step(String phase, Action action, Swap swap) {
        Step(String phase, Action action) {
            this(phase, action, null);
        }
    }

    private final List<Step> plan = new ArrayList<>();
    private int index = -1;
    private PrintWriter log;
    private CameraType oldCamera;
    private boolean done;

    SpearClickProbe() {
        // 每种间隔连点 6 次，覆盖挥到一半前后重挥的全部时刻。
        for (int interval = 1; interval <= 14; interval++) {
            settle("click_every_" + interval);
            for (int click = 0; click < 6; click++) {
                add("click_every_" + interval, Action.CLICK);
                for (int wait = 1; wait < interval; wait++) {
                    add("click_every_" + interval, Action.NONE);
                }
            }
        }
        settle("hold");
        add("hold", Action.HOLD_ON);
        // 用户那条路径：创造模式拿矛按住攻击 30 秒（全套附属里自动攻击也在）。
        for (int tick = 0; tick < 600; tick++) {
            add("hold", Action.NONE);
        }
        add("hold", Action.HOLD_OFF);
        // 挥到第 k 刻换掉主手物品：挥手时长中途变化。滚快捷栏、直接替换主手（挂件轮盘、创造中键取物都是这样换的）、Q 丢出。
        for (Swap swap : SWAPS) {
            for (int at = 1; at <= 8; at++) {
                String phase = swap.name() + "_at_" + at;
                settle(phase);
                plan.add(new Step(phase, Action.LOAD, swap));
                add(phase, Action.NONE);
                add(phase, Action.CLICK);
                for (int wait = 1; wait < at; wait++) {
                    add(phase, Action.NONE);
                }
                plan.add(new Step(phase, swap.mode(), swap));
                if (swap.clickAfter()) {
                    add(phase, Action.CLICK);
                }
                for (int wait = 0; wait < 12; wait++) {
                    add(phase, Action.NONE);
                }
            }
        }
        for (int at = 1; at <= 8; at++) {
            String phase = "haste_ends_at_" + at;
            settle(phase);
            add(phase, Action.HASTE_ON);
            add(phase, Action.NONE);
            add(phase, Action.CLICK);
            for (int wait = 1; wait < at; wait++) {
                add(phase, Action.NONE);
            }
            add(phase, Action.HASTE_OFF);
            for (int wait = 0; wait < 12; wait++) {
                add(phase, Action.NONE);
            }
        }
    }

    private void settle(String phase) {
        add(phase, Action.SPEAR);
        for (int tick = 0; tick < SETTLE_TICKS; tick++) {
            add(phase, Action.NONE);
        }
    }

    private void add(String phase, Action action) {
        plan.add(new Step(phase, action));
    }

    boolean tick(Minecraft client) {
        if (done) {
            return true;
        }
        if (client.gui.screen() != null) {
            return false;
        }
        var player = client.player;
        if (index == -1) {
            try {
                log = new PrintWriter(Files.newBufferedWriter(LOG), true /* autoFlush */);
            } catch (IOException failure) {
                throw new IllegalStateException("无法写入矛连点取样", failure);
            }
            log.println("phase\ttick\toAttackAnim\tattackAnim\tswingTime\tduration\tatDelta0.88\tupperBound");
            oldCamera = client.options.getCameraType();
            client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            player.getInventory().setItem(SPEAR_SLOT, new ItemStack(Items.NETHERITE_SPEAR));
            player.getInventory().setItem(SWORD_SLOT, new ItemStack(Items.NETHERITE_SWORD));
            index = 0;
        }
        // 上一刻的动作已经过了一次完整的客户端刻，这里记下的是渲染下一帧前的原版状态。
        if (index > 0) {
            record(player, plan.get(index - 1).phase(), index - 1);
        }
        if (index >= plan.size()) {
            client.options.keyAttack.setDown(false);
            client.options.setCameraType(oldCamera);
            player.getInventory().setSelectedSlot(SPEAR_SLOT);
            player.removeEffectNoUpdate(MobEffects.HASTE);
            log.close();
            done = true;
            return true;
        }
        switch (plan.get(index).action()) {
            case CLICK -> KeyMapping.click(client.options.keyAttack.getDefaultKey());
            case HOLD_ON -> client.options.keyAttack.setDown(true);
            case HOLD_OFF -> client.options.keyAttack.setDown(false);
            case SPEAR -> {
                player.getInventory().setItem(SPEAR_SLOT, new ItemStack(Items.NETHERITE_SPEAR));
                player.getInventory().setSelectedSlot(SPEAR_SLOT);
            }
            case LOAD -> {
                // 第 0 格放挥的那件、第 1 格放换上的那件，选中第 0 格。
                Swap swap = plan.get(index).swap();
                player.getInventory().setItem(SPEAR_SLOT, new ItemStack(swap.from()));
                player.getInventory().setItem(SWORD_SLOT, new ItemStack(swap.to()));
                player.getInventory().setSelectedSlot(SPEAR_SLOT);
            }
            case SCROLL -> player.getInventory().setSelectedSlot(SWORD_SLOT);
            case REPLACE -> player.getInventory().setItem(player.getInventory().getSelectedSlot(),
                    new ItemStack(plan.get(index).swap().to()));
            case DROP -> {
                // Q 丢出整组，空出的格子由下一格补上（快捷栏补位附属的做法）。
                player.drop(true);
                player.getInventory().setItem(player.getInventory().getSelectedSlot(),
                        new ItemStack(plan.get(index).swap().to()));
            }
            case HASTE_ON -> player.forceAddEffect(new MobEffectInstance(MobEffects.HASTE, 200, 2), null);
            case HASTE_OFF -> player.removeEffectNoUpdate(MobEffects.HASTE);
            case NONE -> { }
        }
        index++;
        return false;
    }

    private void record(net.minecraft.client.player.LocalPlayer player, String phase, int tick) {
        int duration = ((LivingEntityAccessor) player).kpa$getHandSwingDuration();
        var sample = new Sample(phase, tick, player.oAttackAnim, player.attackAnim, player.swingTime, duration,
                player.getAttackAnim(CRASH_DELTA), player.getAttackAnim(NEAR_ONE));
        SAMPLES.add(sample);
        MAX_BY_PHASE.merge(phase, sample.upperBound(), Math::max);
        log.println(phase + "\t" + tick + "\t" + sample.oAttackAnim() + "\t" + sample.attackAnim() + "\t"
                + sample.swingTime() + "\t" + duration + "\t" + sample.atCrashDelta() + "\t" + sample.upperBound());
    }
}
