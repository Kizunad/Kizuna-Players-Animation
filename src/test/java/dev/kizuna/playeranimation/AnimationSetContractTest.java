package dev.kizuna.playeranimation;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.kizuna.playeranimation.animation.AnimationClip;
import dev.kizuna.playeranimation.animation.AnimationEntry;
import dev.kizuna.playeranimation.animation.AnimationPlayer;
import dev.kizuna.playeranimation.animation.ItemStates;
import dev.kizuna.playeranimation.animation.PlayerAnimationAction;
import dev.kizuna.playeranimation.animation.StanceCatalog;
import dev.kizuna.playeranimation.model.BoneId;
import dev.kizuna.playeranimation.model.Pose;
import dev.kizuna.playeranimation.model.Rig;
import dev.kizuna.playeranimation.model.Skeleton;
import dev.kizuna.playeranimation.model.Vec3;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnimationSetContractTest {
    private static final Path INDEX = Path.of(
            "src/main/resources/assets/kizuna_players_animation/player_anim_index.json");
    private static final String KEY_PREFIX = "animation.kizuna_players_animation.player.";
    private static final BigDecimal TICKS_PER_SECOND = BigDecimal.valueOf(20);
    private static final float POSE_EPSILON = 0.0001f;
    private static final double BREATH_PERIOD = 1.60;
    private static final double MID_BREATH = 0.75;
    private static final double SETTLED_GUARD = 0.40;
    private static final double MID_HIT = 0.10;
    private static final double AFTER_HIT = 0.32;

    @Test
    void everyIndexedClipIsInTheActionCatalogOrRegisteredOutsideIt() throws Exception {
        // 12-16：轻功 9 段进了索引却没进动作目录，覆盖口一请求就在服务端 find 出 null 崩服。
        // 索引里每一段要么在 PlayerAnimationAction 里，要么登记在 clips-outside-action-catalog.txt（由附属按 ID 直接播）。
        Path registry = Path.of("src/test/resources/clips-outside-action-catalog.txt");
        Set<String> outside = new java.util.TreeSet<>();
        for (String line : Files.readAllLines(registry)) {
            String id = line.strip();
            if (!id.isEmpty() && !id.startsWith("#")) {
                outside.add(id);
            }
        }
        JsonObject index = JsonParser.parseString(Files.readString(INDEX)).getAsJsonObject();
        // 战斗架势的变体由 StanceCatalog 按类选用，不进动作目录，也不算目录外。
        Set<String> stances = Set.copyOf(StanceCatalog.clips());
        Set<String> indexed = new java.util.TreeSet<>();
        java.util.List<String> missing = new java.util.ArrayList<>();
        for (var element : index.getAsJsonArray("animations")) {
            String id = element.getAsJsonObject().get("id").getAsString();
            indexed.add(id);
            if (PlayerAnimationAction.find(id) == null && !outside.contains(id) && !stances.contains(id)) {
                missing.add(id);
            }
        }
        assertTrue(missing.isEmpty(), "这些剪辑既不在动作目录里，也没登记为目录外：" + missing);
        for (String id : stances) {
            assertTrue(indexed.contains(id), "架势名录里有索引没有的剪辑：" + id);
            assertFalse(outside.contains(id), "架势名录会选用的剪辑不要再登记为目录外：" + id);
        }
        for (String id : outside) {
            assertTrue(indexed.contains(id), "目录外登记了索引里没有的剪辑：" + id);
            assertNull(PlayerAnimationAction.find(id), "已在动作目录里的剪辑不要再登记为目录外：" + id);
        }
    }

    @Test
    void naturalDurationTicksCoverTheClipThroughItsLastFrame() throws Exception {
        // 受击和放下必须自行播完，即使误删了时长登记，也要用剪辑核对这四段。
        var guardReactions = Set.of(PlayerAnimationAction.GUARD_ARMS_HIT, PlayerAnimationAction.GUARD_ARMS_LOWER,
                PlayerAnimationAction.GUARD_WEAPON_HIT, PlayerAnimationAction.GUARD_WEAPON_LOWER);
        JsonObject index = JsonParser.parseString(Files.readString(INDEX)).getAsJsonObject();
        for (var element : index.getAsJsonArray("animations")) {
            JsonObject entry = element.getAsJsonObject();
            String id = entry.get("id").getAsString();
            PlayerAnimationAction action = PlayerAnimationAction.find(id);
            if (action == null || (!action.naturallyEnds() && !guardReactions.contains(action))) {
                continue;
            }
            Path file = INDEX.getParent().resolve(entry.get("file").getAsString());
            JsonObject document = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            JsonObject clip = document.getAsJsonObject("animations").getAsJsonObject(KEY_PREFIX + id);
            // 直接用资源里的十进制秒数，只有末帧落在两个 tick 之间时才向上取整。
            BigDecimal seconds = clip.get("animation_length").getAsBigDecimal();
            int expectedTicks = seconds.multiply(TICKS_PER_SECOND).setScale(0, RoundingMode.CEILING).intValueExact();
            assertEquals(expectedTicks, action.naturalDurationTicks(), id);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"guard_arms", "guard_weapon"})
    void guardBreathRepeatsAndLateObserversSeeTheSamePose(String id) throws Exception {
        // 两种守姿的自由循环必须覆盖抬手之后的完整呼吸。
        var guard = resource(id);
        assertEquals(SETTLED_GUARD, guard.loopRegionStart(), POSE_EPSILON);
        assertEquals(guard.clip().duration(), guard.loopRegionEnd(), POSE_EPSILON);
        var request = new AnimationPlayer.PlaybackRequest(0, AnimationPlayer.Handedness.RIGHT, "guard", null);
        var continuous = new AnimationPlayer();
        continuous.play(guard, 0, request);
        var late = new AnimationPlayer();
        double now = MID_BREATH + 2 * BREATH_PERIOD;
        late.synchronize(guard, now, request, now);
        var chest = BoneId.CHEST.ordinal();
        var breath = visible(continuous, MID_BREATH);
        assertNotEquals(visible(continuous, SETTLED_GUARD)[chest], breath[chest]);
        var repeated = visible(continuous, now);
        assertEquals(breath[chest].rotation().x(), repeated[chest].rotation().x(), POSE_EPSILON);
        assertArrayEquals(repeated, visible(late, now));
    }

    @Test
    void legacyBlockFreezesAtTheEnd() throws Exception {
        var legacy = resource("block_two_hand");
        var old = new AnimationPlayer();
        var request = new AnimationPlayer.PlaybackRequest(0, AnimationPlayer.Handedness.RIGHT, "guard", null);
        double now = MID_BREATH + 2 * BREATH_PERIOD;
        old.play(legacy, 0, request);
        float end = legacy.clip().duration();
        assertEquals(end, old.active(now).getFirst().time(), POSE_EPSILON);
        assertArrayEquals(visible(old, end), visible(old, now));
    }

    @ParameterizedTest
    @ValueSource(strings = {"guard_arms", "guard_weapon"})
    void guardReactionKeepsBreathingAndWalking(String id) throws Exception {
        var guard = resource(id);
        var hit = resource(id + "_hit");
        var walk = resource("stance_walk_forward");
        var request = new AnimationPlayer.PlaybackRequest(0, AnimationPlayer.Handedness.LEFT, null, null);
        var player = new AnimationPlayer();
        player.play(walk, 0, request);
        var legs = new AnimationPlayer();
        legs.play(walk, 0, request);
        player.play(guard, 0, request);
        var reference = new AnimationPlayer();
        reference.play(walk, 0, request);
        reference.play(guard, 0, request);
        var contact = new AnimationPlayer.PlaybackRequest(MID_BREATH, request.handedness(), null, null);
        player.play(hit, MID_BREATH, contact);
        double recoil = MID_BREATH + MID_HIT;
        var impact = visible(player, recoil);
        var stride = visible(legs, recoil);
        for (BoneId bone : BoneId.values()) {
            if (AnimationEntry.Mask.LOWER.includes(bone)) {
                assertEquals(stride[bone.ordinal()], impact[bone.ordinal()], bone.name());
            }
        }
        int chest = BoneId.CHEST.ordinal();
        assertNotEquals(visible(reference, recoil)[chest], impact[chest]);
        double recovered = MID_BREATH + AFTER_HIT;
        assertArrayEquals(visible(reference, recovered), visible(player, recovered));
    }

    private static Pose[] visible(AnimationPlayer player, double seconds) {
        return player.sample(Rig.zeroPose(), seconds, false /* firstPerson */);
    }
    private static final double[] HERB_KNIFE_CUT_MOMENTS = {0.20, 0.55, 0.75};
    private static final Set<BoneId> TORSO = Set.of(BoneId.PELVIS, BoneId.WAIST, BoneId.CHEST, BoneId.HEAD);
    private static final double SWING_LEAD_SECONDS = 0.1;
    private static final float SWING_PROGRESS = 0.3f;
    private static final Map<String, Double> DOOR_HITS = Map.of(
            "door_breaker_knock", 1.25, "door_breaker_cleave", 1.6, "door_breaker_ram", 1.65,
            "door_breaker_hook", 1.05, "door_breaker_sweep", 2.05, "door_breaker_close", 2.3,
            "door_breaker_chain", 4.25, "door_breaker_finale", 2.9);

    @Test
    void explicitUnitStrengthChangesNothing() throws Exception {
        // 缺省 1：姿势、权重、时刻逐帧和旧构造完全一样，淡入淡出那几帧也算在内。
        AnimationEntry entry = resource("wayfarer_full_draw");
        AnimationPlayer original = new AnimationPlayer();
        AnimationPlayer explicit = new AnimationPlayer();
        original.play(entry, 0, new AnimationPlayer.PlaybackRequest(
                0, AnimationPlayer.Handedness.RIGHT, null, null, 0.8, null));
        explicit.play(entry, 0, new AnimationPlayer.PlaybackRequest(
                0, AnimationPlayer.Handedness.RIGHT, null, null, 0.8, null, 1));
        for (int frame = 0; frame <= 600; frame++) {
            double time = frame / 60.0;
            assertArrayEquals(original.sample(Rig.zeroPose(), time, false /* firstPerson */),
                    explicit.sample(Rig.zeroPose(), time, false /* firstPerson */));
            assertEquals(original.active(time), explicit.active(time));
        }
    }

    @Test
    void halfStrengthStopsHalfwayAndKeepsTheClock() throws Exception {
        // 减半只减动作幅度：每根骨停在底下那层和整段的正中间，剪辑时刻、结束时刻不变。
        AnimationEntry entry = resource("guard_arms_hit");
        AnimationPlayer full = new AnimationPlayer();
        AnimationPlayer half = new AnimationPlayer();
        full.play(entry, 0, new AnimationPlayer.PlaybackRequest(
                0, AnimationPlayer.Handedness.RIGHT, null, null));
        half.play(entry, 0, new AnimationPlayer.PlaybackRequest(
                0, AnimationPlayer.Handedness.RIGHT, null, null, 1, null, 0.5));
        Pose[] rest = Rig.zeroPose();
        double deepest = 0.1;
        Pose[] whole = full.sample(rest, deepest, false /* firstPerson */);
        Pose[] mid = half.sample(rest, deepest, false /* firstPerson */);
        int chest = BoneId.CHEST.ordinal();
        assertNotEquals(rest[chest], whole[chest]);
        for (int joint = 0; joint < rest.length; joint++) {
            assertEquals(rest[joint].blend(whole[joint], 0.5f).rotation().x(), mid[joint].rotation().x(), 1.0e-3);
        }
        assertEquals(full.active(deepest).getFirst().time(), half.active(deepest).getFirst().time());
        double after = entry.clip().duration() + entry.blendOut() + 0.01;
        assertTrue(full.active(after).isEmpty());
        assertTrue(half.active(after).isEmpty());
        for (double strength : new double[]{0, -1, Double.NaN, 1.01}) {
            assertThrows(IllegalArgumentException.class, () -> new AnimationPlayer.PlaybackRequest(
                    0, AnimationPlayer.Handedness.RIGHT, null, null, 1, null, strength));
        }
    }

    @Test
    void explicitUnitRatePreservesPoseWeightsAndEvents() throws Exception {
        // 用正式轨道核对旧重载与显式原速，浮点采样和事件序列必须完全一致。
        AnimationEntry entry = resource("wayfarer_full_draw");
        AnimationPlayer original = new AnimationPlayer();
        AnimationPlayer explicit = new AnimationPlayer();
        original.play(entry, 0, new AnimationPlayer.PlaybackRequest(
                0, AnimationPlayer.Handedness.RIGHT, null, null));
        explicit.play(entry, 0, new AnimationPlayer.PlaybackRequest(
                0, AnimationPlayer.Handedness.RIGHT, null, null, 1));
        var originalEvents = new ArrayList<String>();
        var explicitEvents = new ArrayList<String>();
        for (int frame = 0; frame <= 130; frame++) {
            double time = frame / 20.0;
            assertArrayEquals(original.sample(Rig.zeroPose(), time, false /* firstPerson */),
                    explicit.sample(Rig.zeroPose(), time, false /* firstPerson */));
            assertEquals(original.active(time), explicit.active(time));
            original.advance(time, (id, event) -> originalEvents.add(event));
            explicit.advance(time, (id, event) -> explicitEvents.add(event));
        }
        assertEquals(originalEvents, explicitEvents);
    }

    @Test
    void slowedItemStatesUseTheSameClipClockAsTheBody() throws Exception {
        // 半速的真实时刻对应原速的一半，弓弦与箭状态不能沿真实秒提前变化。
        AnimationEntry entry = resource("wayfarer_full_draw");
        AnimationPlayer original = new AnimationPlayer();
        AnimationPlayer slowed = new AnimationPlayer();
        original.play(entry, 0, new AnimationPlayer.PlaybackRequest(
                0, AnimationPlayer.Handedness.RIGHT, null, null));
        slowed.play(entry, 0, new AnimationPlayer.PlaybackRequest(
                0, AnimationPlayer.Handedness.RIGHT, null, null, 0.5));
        for (double time : new double[]{1.5, 3, 7, 10}) {
            for (ItemStates.Channel channel : ItemStates.Channel.values()) {
                assertEquals(original.itemValue(entry.hand(), channel, time / 2),
                        slowed.itemValue(entry.hand(), channel, time), channel.key);
            }
            assertEquals(original.active(time / 2).getFirst().time(), slowed.active(time).getFirst().time());
        }
    }

    @Test
    void herbKnifeBladeFollowsTheDrawClipAndTheCutTakesOverAtHalfWeight() throws Exception {
        // 刀刃值只来自剪辑的 open 轨道：开刃 0.20 → 0.26 s 由合到开，切药全程开，副手和播完都交回物品定义。
        AnimationEntry draw = resource("herb_knife_draw");
        AnimationEntry cut = resource("herb_knife_cut");
        AnimationPlayer player = new AnimationPlayer();
        player.play(draw, 0, false);
        // 从原版淡入还不到一半时已按剪辑首值，换刀第一帧刀是合的。
        assertEquals(0f, player.itemValue(AnimationEntry.Hand.MAIN, ItemStates.Channel.OPEN, 0.01));
        assertEquals(0f, player.itemValue(AnimationEntry.Hand.MAIN, ItemStates.Channel.OPEN, 0.1));
        assertEquals(0.5f, player.itemValue(AnimationEntry.Hand.MAIN, ItemStates.Channel.OPEN, 0.23), 0.0001f);
        assertEquals(1f, player.itemValue(AnimationEntry.Hand.MAIN, ItemStates.Channel.OPEN, 0.4));
        assertNull(player.itemValue(AnimationEntry.Hand.OFF, ItemStates.Channel.OPEN, 0.4));
        assertNull(player.itemValue(AnimationEntry.Hand.MAIN, ItemStates.Channel.OPEN, 2));
        // 停止淡出不过半就交回物品定义，不算淡入。
        player.play(draw, 5, false);
        player.stop(draw.id(), 5.4);
        assertEquals(1f, player.itemValue(AnimationEntry.Hand.MAIN, ItemStates.Channel.OPEN, 5.45));
        assertNull(player.itemValue(AnimationEntry.Hand.MAIN, ItemStates.Channel.OPEN, 5.55));
        // 开刃没播完就切：切药淡入过半之前仍按开刃，过半后刀刃直接是开的。
        player.play(draw, 10, false);
        player.play(cut, 10.05, false);
        assertEquals(0f, player.itemValue(AnimationEntry.Hand.MAIN, ItemStates.Channel.OPEN, 10.08));
        assertEquals(1f, player.itemValue(AnimationEntry.Hand.MAIN, ItemStates.Channel.OPEN, 10.17));
        assertEquals(1f, player.itemValue(AnimationEntry.Hand.MAIN, ItemStates.Channel.OPEN, 10.9));
        assertEquals(20, PlayerAnimationAction.HERB_KNIFE_CUT.naturalDurationTicks());
        assertEquals(12, PlayerAnimationAction.HERB_KNIFE_DRAW.naturalDurationTicks());
    }

    @Test
    void everyRequestedActionIsIndexedAndParsesFromThePackagedResource() throws Exception {
        JsonObject index = JsonParser.parseString(Files.readString(INDEX)).getAsJsonObject();
        Set<String> ids = new HashSet<>();
        Map<String, AnimationClip> clips = new HashMap<>();
        List<String> rejected = new ArrayList<>();
        for (var element : index.getAsJsonArray("animations")) {
            JsonObject entry = element.getAsJsonObject();
            String id = entry.get("id").getAsString();
            assertTrue(ids.add(id), "重复动作: " + id);
            Path file = INDEX.getParent().resolve(entry.get("file").getAsString());
            JsonObject document = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            ArrayList<String> errors = new ArrayList<>();
            AnimationClip clip = AnimationClip.parse(document, KEY_PREFIX + id, errors::add,
                    AnimationEntry.rigOf(entry));
            assertTrue(clip.duration() > 0, id);
            assertTrue(errors.isEmpty(), id + ": " + errors);
            clip.tracks().keySet().forEach(bone -> assertFalse(bone.socket(), id + " 写入挂点"));
            clips.put(id, clip);
            // 播放参数也要照客户端加载时那样解析：有一条不合格，客户端就停用全部玩家动画。
            try {
                AnimationEntry.parse(entry, clip);
            } catch (IllegalArgumentException failure) {
                rejected.add(id + ": " + failure.getMessage());
            }
        }
        assertEquals(List.of(), rejected);
        // 索引只收实际打包片段；导出检查另行核对 .bbmodel 与 JSON 的全部轨道。
        assertEquals(Set.of("walk", "run", "meditate", "crouch_work", "calib_zero", "calib_axes",
                "calib_item", "calib_mirror", "calib_layer", "attack_main", "attack_off", "jump",
                "equip_chestplate", "equip_chestplate_off", "equip_helmet", "equip_helmet_off",
                "equip_leggings", "equip_leggings_off", "equip_boots", "equip_boots_off",
                "mine_main", "mine_off", "place_block", "place_block_off", "spyglass", "spyglass_off",
                "toot_horn", "toot_horn_off", "crossbow_charge", "crossbow_charge_off",
                "crossbow_hold", "crossbow_hold_off", "brush", "brush_off", "use_item", "use_item_off",
                "sneak", "sneak_walk", "eat", "eat_off", "drink", "drink_off",
                "head_follow", "head_follow_pitch", "block_shield", "block_shield_off",
                "bow_draw", "bow_draw_off", "trident_charge", "trident_charge_off",
                "spear_charge", "spear_charge_off", "spear_stab", "spear_stab_off",
                // 长兵器左键送远（long_reach 组）
                "spear_lunge", "spear_lunge_off",
                "spear_lunge_near", "spear_lunge_near_off",
                "attack_staff", "attack_staff_off",
                "attack_staff_near", "attack_staff_near_off",
                "attack_longaxe", "attack_longaxe_off",
                "attack_longaxe_near", "attack_longaxe_near_off",
                // 完：长兵器左键
                "ride", "sleep", "elytra", "climb", "swim",
                // 战斗架势变体（0.1.3）：每种进、循环、出，低伏扑击另有走、跑，玩家骨架。
                "stance_spear_level_enter", "stance_spear_level_exit", "stance_spear_level_idle", "stance_spear_low_enter",
                "stance_spear_low_exit", "stance_spear_low_idle", "stance_sword_high_enter", "stance_sword_high_exit",
                "stance_sword_high_idle", "stance_sword_level_enter", "stance_sword_level_exit", "stance_sword_level_idle",
                "stance_unarmed_ball_enter", "stance_unarmed_ball_exit", "stance_unarmed_ball_idle", "stance_unarmed_boxer_enter",
                "stance_unarmed_boxer_exit", "stance_unarmed_boxer_idle", "stance_unarmed_bridge_enter", "stance_unarmed_bridge_exit",
                "stance_unarmed_bridge_idle", "stance_unarmed_crane_enter", "stance_unarmed_crane_exit", "stance_unarmed_crane_idle",
                "stance_unarmed_drunk_enter", "stance_unarmed_drunk_exit", "stance_unarmed_drunk_idle", "stance_unarmed_elbow_enter",
                "stance_unarmed_elbow_exit", "stance_unarmed_elbow_idle", "stance_unarmed_longfist_enter", "stance_unarmed_longfist_exit",
                "stance_unarmed_longfist_idle", "stance_unarmed_santi_enter", "stance_unarmed_santi_exit", "stance_unarmed_santi_idle",
                "stance_unarmed_snake_enter", "stance_unarmed_snake_exit", "stance_unarmed_snake_idle", "stance_unarmed_tiger_enter",
                "stance_unarmed_tiger_exit", "stance_unarmed_tiger_idle", "stance_unarmed_beckon_enter", "stance_unarmed_beckon_idle",
                "stance_unarmed_beckon_exit", "stance_unarmed_folded_enter", "stance_unarmed_folded_idle", "stance_unarmed_folded_exit",
                "stance_unarmed_beast_enter", "stance_unarmed_beast_idle", "stance_unarmed_beast_exit", "stance_unarmed_beast_walk",
                "stance_unarmed_beast_run", "stance_unarmed_horse_enter", "stance_unarmed_horse_idle", "stance_unarmed_horse_exit",
                "stance_unarmed_grapple_enter", "stance_unarmed_grapple_idle", "stance_unarmed_grapple_exit", "stance_unarmed_wounded_enter",
                "stance_unarmed_wounded_idle", "stance_unarmed_wounded_exit", "stance_unarmed_brawler_enter", "stance_unarmed_brawler_idle",
                "stance_unarmed_brawler_exit", "stance_unarmed_slant_enter", "stance_unarmed_slant_idle", "stance_unarmed_slant_exit",
                "stance_unarmed_palm_enter", "stance_unarmed_palm_exit", "stance_unarmed_palm_idle", "stance_unarmed_hidden_enter",
                "stance_unarmed_hidden_idle", "stance_unarmed_hidden_exit", "stance_dagger_forward_enter", "stance_dagger_forward_exit",
                "stance_dagger_forward_idle", "stance_dagger_reverse_enter", "stance_dagger_reverse_exit", "stance_dagger_reverse_idle",
                "stance_dual_cross_enter", "stance_dual_cross_exit", "stance_dual_cross_idle", "stance_dual_stagger_enter",
                "stance_dual_stagger_exit", "stance_dual_stagger_idle", "stance_dual_wide_enter", "stance_dual_wide_exit",
                "stance_dual_wide_idle", "stance_heavy_overhead_enter", "stance_heavy_overhead_exit", "stance_heavy_overhead_idle",
                "stance_heavy_planted_enter", "stance_heavy_planted_exit", "stance_heavy_planted_idle", "stance_heavy_shoulder_enter",
                "stance_heavy_shoulder_exit", "stance_heavy_shoulder_idle", "stance_saber_cross_enter", "stance_saber_cross_exit",
                "stance_saber_cross_idle", "stance_saber_drag_enter", "stance_saber_drag_exit", "stance_saber_drag_idle",
                "stance_saber_high_enter", "stance_saber_high_exit", "stance_saber_high_idle", "stance_shield_front_enter",
                "stance_shield_front_exit", "stance_shield_front_idle", "stance_shield_open_enter", "stance_shield_open_exit",
                "stance_shield_open_idle", "stance_sword_back_enter", "stance_sword_back_exit", "stance_sword_back_idle",
                "stance_sword_low_enter", "stance_sword_low_exit", "stance_sword_low_idle", "stance_bow_half_enter",
                "stance_bow_half_exit", "stance_bow_half_idle", "stance_bow_low_enter", "stance_bow_low_exit",
                "stance_bow_low_idle", "stance_crossbow_aim_enter", "stance_crossbow_aim_exit", "stance_crossbow_aim_idle",
                "stance_crossbow_low_enter", "stance_crossbow_low_exit", "stance_crossbow_low_idle", "stance_dart_fingers_enter",
                "stance_dart_fingers_exit", "stance_dart_fingers_idle", "stance_dart_sleeve_enter", "stance_dart_sleeve_exit",
                "stance_dart_sleeve_idle", "stance_fan_point_enter", "stance_fan_point_exit", "stance_fan_point_idle",
                "stance_fan_veil_enter", "stance_fan_veil_exit", "stance_fan_veil_idle", "stance_prop_bench_enter",
                "stance_prop_bench_exit", "stance_prop_bench_idle", "stance_prop_gourd_enter", "stance_prop_gourd_exit",
                "stance_prop_gourd_idle", "stance_prop_hoe_enter", "stance_prop_hoe_exit", "stance_prop_hoe_idle",
                "stance_prop_lantern_enter", "stance_prop_lantern_exit", "stance_prop_lantern_idle", "stance_spear_back_enter",
                "stance_spear_back_exit", "stance_spear_back_idle", "stance_staff_armpit_enter", "stance_staff_armpit_exit",
                "stance_staff_armpit_idle", "stance_staff_brow_enter", "stance_staff_brow_exit", "stance_staff_brow_idle",
                "stance_staff_shoulders_enter", "stance_staff_shoulders_exit", "stance_staff_shoulders_idle", "stance_whip_swing_enter",
                "stance_whip_swing_exit", "stance_whip_swing_idle", "stance_whip_wrap_enter", "stance_whip_wrap_exit",
                "stance_whip_wrap_idle",
                "stance_idle", "stance_enter", "stance_exit", "stance_walk_forward", "stance_walk_back",
                "stance_walk_left", "stance_walk_right", "stance_run", "dodge_forward", "dodge_back",
                "dodge_left", "dodge_right", "technique_dash_forward", "technique_dash_back",
                "technique_dash_left", "technique_dash_right", "block_one_hand", "block_one_hand_hit",
                "block_two_hand", "block_two_hand_hit", "technique_breath", "technique_charge",
                "guard_arms", "guard_arms_lower", "guard_arms_hit",
                "guard_weapon", "guard_weapon_lower", "guard_weapon_hit",
                "door_breaker_knock", "door_breaker_knock_off", "door_breaker_cleave", "door_breaker_cleave_off",
                "door_breaker_ram", "door_breaker_ram_off", "door_breaker_hook", "door_breaker_hook_off",
                "door_breaker_sweep", "door_breaker_sweep_off", "door_breaker_close", "door_breaker_close_off",
                "door_breaker_chain", "door_breaker_chain_off", "door_breaker_finale", "door_breaker_finale_off",
                "changbing_chuo", "changbing_chuo_off",
                "changbing_sao", "changbing_sao_off",
                "changbing_tiao", "changbing_tiao_off",
                "changbing_huishen", "changbing_huishen_off",
                "door_breaker_guard", "door_breaker_guard_off", "technique_leap",
                "peddler_snap_kick", "peddler_push_kick", "peddler_roundhouse", "peddler_ground_sweep",
                "peddler_triple_kick", "peddler_mule_kick", "peddler_flying_kick",
                "peddler_axe_kick", "peddler_whirlwind", "peddler_horse_stance",
                "wayfarer_full_draw", "wayfarer_full_draw_off", "wayfarer_dry_draw", "wayfarer_dry_draw_off",
                "wayfarer_pearls", "wayfarer_pearls_off", "wayfarer_bow_strike", "wayfarer_bow_strike_off",
                "wayfarer_repeater", "wayfarer_repeater_off", "wayfarer_gale", "wayfarer_gale_off",
                "wayfarer_kneeling", "wayfarer_kneeling_off", "wayfarer_parthian", "wayfarer_parthian_off",
                "wayfarer_arrow_rain", "wayfarer_arrow_rain_off", "wayfarer_convergence", "wayfarer_convergence_off",
                "evoker_water_frost", "evoker_metal_edge", "evoker_earth_quake", "evoker_fire_burn",
                "evoker_wood_thunder", "evoker_fire_heart", "evoker_metal_arms", "evoker_earth_legs",
                "evoker_water_return", "evoker_wood_sinew", "evoker_refine_lung", "evoker_refine_spleen",
                "evoker_refine_liver", "evoker_refine_heart", "evoker_refine_kidney",
                "evoker_grip", "evoker_grip_off",
                "wj_chuanwei", "wj_chuanwei_off",
                "wj_yuebo", "wj_yuebo_off",
                "wj_dianshui", "wj_dianshui_off",
                "wj_tanwei", "wj_tanwei_off",
                "wj_cigen", "wj_cigen_off",
                "wj_pengjian", "wj_pengjian_off",
                "wj_fenwei", "wj_fenwei_off",
                "wj_juanye", "wj_juanye_off",
                "wj_tieshui", "wj_tieshui_off",
                "wj_huifeng", "wj_huifeng_off",
                "wj_baiwei", "wj_baiwei_off",
                "wj_chuansuo", "wj_chuansuo_off",
                "wj_hengzhou", "wj_hengzhou_off",
                "wj_jiaolang", "wj_jiaolang_off",
                "wj_chougao", "wj_chougao_off",
                "wj_huishen", "wj_huishen_off",
                "wj_raozhuang", "wj_raozhuang_off",
                "inner_lvxi",
                "inner_shouwan",
                "inner_anxiong",
                "inner_quxi",
                "inner_chuibi",
                "inner_xiedan",
                "chui_duanchui", "chui_duanchui_off",
                "chui_gouyan", "chui_gouyan_off",
                "chui_bengdi", "chui_bengdi_off",
                "chui_hengzhuang", "chui_hengzhuang_off",
                "chui_puzhuang", "chui_puzhuang_off",
                "chui_xuanzhen", "chui_xuanzhen_off",
                "dao_xiepi", "dao_xiepi_off",
                "dao_houliao", "dao_houliao_off",
                "dao_yexia", "dao_yexia_off",
                "dao_dingpi", "dao_dingpi_off",
                "dao_tiedi", "dao_tiedi_off",
                "dao_chantou", "dao_chantou_off",
                "dao_pumo", "dao_pumo_off",
                "dao_cebai", "dao_cebai_off",
                "dao_tuodao", "dao_tuodao_off",
                "dao_puliao", "dao_puliao_off",
                "dao_fenliao", "dao_fenliao_off",
                "dao_xuansao", "dao_xuansao_off",
                "dao_titiao", "dao_titiao_off",
                "dao_fanpi", "dao_fanpi_off",
                "dao_beiliao", "dao_beiliao_off",
                "xunxi_held_thrust", "xunxi_held_thrust_off",
                "xunxi_back_lift", "xunxi_back_lift_off",
                "witch_imbibe", "witch_anoint_arms", "witch_anoint_legs", "witch_lob_seed", "witch_fling_seed",
                "witch_spray_trigger", "witch_brew", "witch_brew_feed_off", "status_stagger",
                "herb_knife_draw", "herb_knife_cut",
                "gun_pi_tuishao", "gun_pi_tuishao_off",
                "gun_sao_zhuankua", "gun_sao_zhuankua_off",
                "gun_chuo_chouba", "gun_chuo_chouba_off",
                "gun_wuhua_suibu", "gun_wuhua_suibu_off",
                "gun_cheng_chenggao", "gun_cheng_chenggao_off",
                "gun_wuhua_celun", "gun_wuhua_celun_off",
                "gun_wuhua_xuanding", "gun_wuhua_xuanding_off",
                "gun_liao_fenshui", "gun_liao_fenshui_off",
                "gun_xuan_dutou", "gun_xuan_dutou_off",
                "gun_tui_dengbu", "gun_tui_dengbu_off",
                "gun_bo_lizhu", "gun_bo_lizhu_off",
                "gun_chu_chenxi", "gun_chu_chenxi_off",
                "gun_pi_fengpai", "gun_pi_fengpai_off",
                "gun_chuo_tuibu", "gun_chuo_tuibu_off",
                "gun_chuo_dianxi", "gun_chuo_dianxi_off",
                "gun_liao_dianjian", "gun_liao_dianjian_off",
                "gun_chuo_daoba", "gun_chuo_daoba_off",
                "quanjiao_zhua_banzhua", "quanjiao_zhua_banzhua_off",
                "quanjiao_zhua_guadi", "quanjiao_zhua_guadi_off",
                "quanjiao_dian_chuxiu", "quanjiao_dian_chuxiu_off",
                "quanjiao_zhua_fumian", "quanjiao_zhua_fumian_off",
                "quanjiao_zhua_yangshou", "quanjiao_zhua_yangshou_off",
                "quanjiao_zhua_hekou", "quanjiao_zhua_hekou_off",
                "quanjiao_zhua_raowan", "quanjiao_zhua_raowan_off",
                "quanjiao_baiquan_luannao", "quanjiao_baiquan_luannao_off",
                "quanjiao_zhua_chenjian", "quanjiao_zhua_chenjian_off",
                "quanjiao_zhua_ningwan", "quanjiao_zhua_ningwan_off",
                "quanjiao_zhua_jiuling", "quanjiao_zhua_jiuling_off",
                "quanjiao_dian_ningzhi", "quanjiao_dian_ningzhi_off",
                "quanjiao_dian_tanzhi", "quanjiao_dian_tanzhi_off",
                "quanjiao_tuizhang_fubing", "quanjiao_tuizhang_fubing_off",
                "quanjiao_dian_xunbi", "quanjiao_dian_xunbi_off",
                "quanjiao_dian_ningqi", "quanjiao_dian_ningqi_off",
                "quanjiao_dian_shanbei", "quanjiao_dian_shanbei_off",
                "quanjiao_dian_kouding", "quanjiao_dian_kouding_off",
                "quanjiao_dian_dianjian", "quanjiao_dian_dianjian_off",
                "quanjiao_dian_chuoxi", "quanjiao_dian_chuoxi_off",
                "quanjiao_dian_shuanglian", "quanjiao_dian_shuanglian_off",
                "quanjiao_dian_jiebei", "quanjiao_dian_jiebei_off",
                "quanjiao_dian_yuesuo", "quanjiao_dian_yuesuo_off",
                "quanjiao_tuizhang_tiexiong", "quanjiao_tuizhang_tiexiong_off",
                "quanjiao_tuizhang_shuangan", "quanjiao_tuizhang_shuangan_off",
                "quanjiao_pizhang_pailei", "quanjiao_pizhang_pailei_off",
                "quanjiao_tuizhang_fanan", "quanjiao_tuizhang_fanan_off",
                "quanjiao_tuizhang_hezhang", "quanjiao_tuizhang_hezhang_off",
                "quanjiao_baiquan_sanzhuang", "quanjiao_baiquan_sanzhuang_off",
                "dao_houliao_dicao", "dao_houliao_dicao_off",
                "dao_pumo_fanmo", "dao_pumo_fanmo_off",
                "dao_puliao_tiaohou", "dao_puliao_tiaohou_off",
                "inner_jishi",
                "inner_tahui",
                "inner_bengyan",
                "quanjiao_dian_zuanye", "quanjiao_dian_zuanye_off",
                "inner_tuimo",
                "inner_dangang",
                "inner_chenzhuang",
                "quanjiao_zhiquan_daofu", "quanjiao_zhiquan_daofu_off",
                "quanjiao_zhiquan_chonghe", "quanjiao_zhiquan_chonghe_off",
                "quanjiao_baiquan_hengbai", "quanjiao_baiquan_hengbai_off",
                "dao_pumo_beipai", "dao_pumo_beipai_off",
                "dao_xiepi_yaza", "dao_xiepi_yaza_off",
                "dao_tiedi_huansao", "dao_tiedi_huansao_off",
                "dao_cebai_jiehou", "dao_cebai_jiehou_off",
                "dao_puliao_kangzhuang", "dao_puliao_kangzhuang_off",
                "dao_dinghuan", "dao_dinghuan_off",
                "changbing_chuo_dianxi", "changbing_chuo_dianxi_off",
                "changbing_tiao_shudun", "changbing_tiao_shudun_off",
                "changbing_chuo_suohou", "changbing_chuo_suohou_off",
                "changbing_huishen_chema", "changbing_huishen_chema_off",
                "changbing_sao_tiedi", "changbing_sao_tiedi_off",
                "changbing_lun", "changbing_lun_off",
                "changbing_chuo_huagan", "changbing_chuo_huagan_off",
                "changbing_chuo_tabu", "changbing_chuo_tabu_off",
                "changbing_chuo_huidian", "changbing_chuo_huidian_off",
                "villager_crushing_fist", "villager_golem_lift", "villager_shoulder_throw", "villager_dummy_drill",
                "villager_inch_power", "villager_wrist_lock",
                "quanjiao_zhiquan", "quanjiao_zhiquan_off",
                "quanjiao_baiquan", "quanjiao_baiquan_off",
                "quanjiao_shanggou", "quanjiao_shanggou_off",
                "quanjiao_tuizhang", "quanjiao_tuizhang_off",
                "quanjiao_pizhang", "quanjiao_pizhang_off",
                "quanjiao_zhouji", "quanjiao_zhouji_off",
                "quanjiao_zhua", "quanjiao_zhua_off",
                "quanjiao_dian", "quanjiao_dian_off",
                "quanjiao_xizhuang", "quanjiao_xizhuang_off",
                "quanjiao_qiandeng", "quanjiao_qiandeng_off",
                "quanjiao_cechuai", "quanjiao_cechuai_off",
                "quanjiao_saotui", "quanjiao_saotui_off",
                "piglin_sword_wind_around", "piglin_sword_wind_around_off", "piglin_sword_quiver", "piglin_sword_quiver_off",
                "piglin_sword_spring_back", "piglin_sword_spring_back_off",
                "piglin_sword_coil", "piglin_sword_coil_off", "piglin_sword_molten", "piglin_sword_molten_off",
                "piglin_sword_gold_splash", "piglin_sword_gold_splash_off",
                "yunxi_wind_thrust", "yunxi_wind_thrust_off",
                "yunxi_moon_lift", "yunxi_moon_lift_off",
                "yunxi_cloud_cleaver", "yunxi_cloud_cleaver_off",
                "yunxi_flash_parry", "yunxi_flash_parry_off",
                "yunxi_flash_parry_hit", "yunxi_flash_parry_hit_off",
                "yunxi_flash_parry_lower", "yunxi_flash_parry_lower_off",
                "campfire_sit_down", "campfire_warm_loop", "campfire_hands_in_sleeves", "campfire_sleeves_loop",
                "campfire_stand_up", "campfire_stand_up_quick",
                "campfire_sit_down_robed", "campfire_warm_loop_robed", "campfire_hands_in_sleeves_robed",
                "campfire_sleeves_loop_robed", "campfire_stand_up_robed", "campfire_stand_up_quick_robed",
                "idle_akimbo_enter", "idle_akimbo", "idle_akimbo_exit",
                "idle_akimbo_enter_robed", "idle_akimbo_robed", "idle_akimbo_exit_robed",
                "idle_arms_crossed_enter", "idle_arms_crossed", "idle_arms_crossed_exit",
                "idle_arms_crossed_enter_robed", "idle_arms_crossed_robed", "idle_arms_crossed_exit_robed",
                "idle_squat_enter", "idle_squat", "idle_squat_exit",
                "idle_squat_enter_robed", "idle_squat_robed", "idle_squat_exit_robed",
                "idle_hands_behind_enter", "idle_hands_behind", "idle_hands_behind_exit",
                "idle_hands_behind_enter_robed", "idle_hands_behind_robed", "idle_hands_behind_exit_robed",
                "idle_lean_counter_enter", "idle_lean_counter", "idle_lean_counter_exit",
                "idle_lean_counter_enter_robed", "idle_lean_counter_robed", "idle_lean_counter_exit_robed",
                "yunxi_shadow_return", "yunxi_shadow_return_off",
                "yunxi_twin_pearls", "yunxi_twin_pearls_off",
                "taiji_yanzi_chaoshui", "taiji_yanzi_chaoshui_off",
                "taiji_huangfeng_rudong", "taiji_huangfeng_rudong_off",
                "taiji_lingmao_bushu", "taiji_lingmao_bushu_off",
                "taiji_qingting_dianshui", "taiji_qingting_dianshui_off",
                "taiji_yanzi_ruchao", "taiji_yanzi_ruchao_off",
                "taiji_fenghuang_zhanchi", "taiji_fenghuang_zhanchi_off",
                "taiji_zuoyou_xuanfeng", "taiji_zuoyou_xuanfeng_off",
                "taiji_wulong_baiwei", "taiji_wulong_baiwei_off",
                "taiji_fengjuan_heye", "taiji_fengjuan_heye_off",
                "taiji_qinglong_tanzhao", "taiji_qinglong_tanzhao_off",
                "taiji_sheyan", "taiji_sheyan_off",
                "taiji_baiyuan_xianguo", "taiji_baiyuan_xianguo_off",
                "taiji_yunv_chuansuo", "taiji_yunv_chuansuo_off",
                "taiji_baihu_jiaowei", "taiji_baihu_jiaowei_off",
                "taiji_yutiao_longmen", "taiji_yutiao_longmen_off",
                "taiji_wulong_jiaozhu", "taiji_wulong_jiaozhu_off",
                "taiji_fengsao_meihua", "taiji_fengsao_meihua_off",
                "taiji_qishi", "taiji_qishi_off",
                "taiji_shangbu_hejian", "taiji_shangbu_hejian_off",
                "taiji_xianren_zhilu", "taiji_xianren_zhilu_off",
                "taiji_da_kuixing", "taiji_da_kuixing_off",
                "taiji_yanzi_chaoshui_you", "taiji_yanzi_chaoshui_you_off",
                "taiji_xiao_kuixing", "taiji_xiao_kuixing_off",
                "taiji_songfeng_rulin", "taiji_songfeng_rulin_off",
                "taiji_sheyan_chou", "taiji_sheyan_chou_off",
                "taiji_baihe_zhanchi", "taiji_baihe_zhanchi_off",
                "taiji_zuoyou_kualan", "taiji_zuoyou_kualan_off",
                "taiji_xianren_tuojia", "taiji_xianren_tuojia_off",
                "taiji_shoupeng_yahu", "taiji_shoupeng_yahu_off",
                "taiji_baojian_guiyuan", "taiji_baojian_guiyuan_off",
                "undead_leap", "undead_bronze_hide", "undead_moon_bow", "undead_moon_bow_hold",
                "undead_throttle", "undead_throttle_hold", "undead_inhale", "undead_corpse_venom",
                "swallow_gold", "gold_cast",
                "golem_heave", "golem_flood", "golem_chisel_carve", "golem_guard", "golem_guard_hit",
                "golem_guard_lower", "golem_stagger", "golem_copper_heave", "golem_copper_flood", "golem_copper_guard",
                "golem_copper_guard_hit", "golem_copper_guard_lower",
                "calm_akimbo",
                "calm_akimbo_enter",
                "calm_akimbo_exit",
                "calm_arms_folded",
                "calm_arms_folded_enter",
                "calm_arms_folded_exit",
                "calm_belt",
                "calm_belt_enter",
                "calm_belt_exit",
                "calm_guard_down",
                "calm_guard_up",
                "calm_hands_behind",
                "calm_hands_behind_enter",
                "calm_hands_behind_exit",
                "calm_hands_down",
                "calm_sleeves",
                "calm_sleeves_enter",
                "calm_sleeves_exit",
                "calm_akimbo_enter_robed",
                "calm_akimbo_exit_robed",
                "calm_akimbo_robed",
                "calm_arms_folded_enter_robed",
                "calm_arms_folded_exit_robed",
                "calm_arms_folded_robed",
                "calm_belt_enter_robed",
                "calm_belt_exit_robed",
                "calm_belt_robed",
                "calm_guard_down_robed",
                "calm_guard_up_robed",
                "calm_hands_behind_enter_robed",
                "calm_hands_behind_exit_robed",
                "calm_hands_behind_robed",
                "calm_hands_down_robed",
                "calm_sleeves_enter_robed",
                "calm_sleeves_exit_robed",
                "calm_sleeves_robed",
                "gesture_escort_guard_scroll",
                "gesture_escort_patron_scroll",
                "gesture_frantic_fellow_scroll",
                "gesture_grave_friend_residue",
                "gesture_guan_bosheng_scroll",
                "gesture_jiang_zhaoyan_scroll",
                "gesture_ring_patron_scroll",
                "gesture_ring_patron_stone_scroll",
                "gesture_talk_nod",
                "gesture_talk_raise",
                "gesture_talk_wave",
                "gesture_ye_tingjiang_scroll",
                "gesture_bequest_disciple_scroll_robed",
                "gesture_escort_guard_scroll_robed",
                "gesture_escort_patron_scroll_robed",
                "gesture_fate_teller_stitch_robed",
                "gesture_frantic_fellow_scroll_robed",
                "gesture_peddler_lean_robed",
                "gesture_peddler_pack_robed",
                "gesture_peddler_thumb_robed",
                "gesture_peddler_tut_robed",
                "gesture_ring_patron_scroll_robed",
                "gesture_ring_patron_stone_scroll_robed",
                "gesture_rumor_eager_robed",
                "gesture_rumor_fate_greet_robed",
                "gesture_rumor_fate_told_robed",
                "gesture_rumor_fret_robed",
                "gesture_rumor_grave_greet_robed",
                "gesture_rumor_grave_told_robed",
                "gesture_rumor_hush_robed",
                "gesture_rumor_point_robed",
                "gesture_rumor_shrug_robed",
                "gesture_rumor_sweep_robed",
                "gesture_rumor_waveoff_robed",
                "gesture_talk_nod_robed",
                "gesture_talk_raise_robed",
                "gesture_talk_wave_robed",
                "idle_fame_challenger_enter", "idle_fame_challenger", "idle_fame_challenger_exit",
                "gesture_fame_challenger_arrive", "gesture_fame_challenger_talk", "gesture_fame_challenger_concede",
                "gesture_fame_challenger_triumph", "gesture_fame_challenger_farewell",
                "idle_fame_bounty_hunter_enter", "idle_fame_bounty_hunter", "idle_fame_bounty_hunter_exit",
                "gesture_fame_bounty_hunter_arrive", "gesture_fame_bounty_hunter_talk", "gesture_fame_bounty_hunter_pocket",
                "gesture_fame_bounty_hunter_yield", "gesture_fame_bounty_hunter_farewell",
                "idle_fame_admirer_enter", "idle_fame_admirer", "idle_fame_admirer_exit", "idle_fame_admirer_carry",
                "gesture_fame_admirer_arrive", "gesture_fame_admirer_talk", "gesture_fame_admirer_present",
                "gesture_fame_admirer_farewell",
                "ravager_surge", "ravager_charge", "ravager_toss", "ravager_roar", "ravager_gore",
                "ravager_trample",
                // 山狼五段循环（四足骨架）：站着张望、嗅地、走、小跑、奔。
                "mountain_wolf_idle", "mountain_wolf_sniff", "mountain_wolf_walk", "mountain_wolf_trot",
                "mountain_wolf_run", "mountain_wolf_stalk", "mountain_wolf_pounce", "mountain_wolf_rend",
                "mountain_wolf_howl", "mountain_wolf_land", "mountain_wolf_hurt_l", "mountain_wolf_hurt_r",
                "mountain_wolf_death",
                // 玄蛇（蛇骨架）。
                "dark_serpent_idle", "dark_serpent_walk", "dark_serpent_coil", "dark_serpent_hiss",
                "dark_serpent_strike", "dark_serpent_tail", "dark_serpent_hurt_l", "dark_serpent_hurt_r",
                "dark_serpent_death",
                // 金雕、丹顶鹤、白鹭、鱼鹰、红腹锦鸡（飞禽骨架）。
                "golden_eagle_perch", "golden_eagle_walk", "golden_eagle_flap", "golden_eagle_soar",
                "golden_eagle_stoop", "golden_eagle_fall", "golden_eagle_takeoff", "golden_eagle_land",
                "golden_eagle_strike", "golden_eagle_peck", "golden_eagle_call", "golden_eagle_hurt_l",
                "golden_eagle_hurt_r", "golden_eagle_air_hurt_l", "golden_eagle_air_hurt_r", "golden_eagle_death",
                "golden_eagle_mantle", "red_crowned_crane_perch", "red_crowned_crane_walk", "red_crowned_crane_flap",
                "red_crowned_crane_soar", "red_crowned_crane_fall", "red_crowned_crane_takeoff", "red_crowned_crane_land",
                "red_crowned_crane_call", "red_crowned_crane_hurt_l", "red_crowned_crane_hurt_r", "red_crowned_crane_air_hurt_l",
                "red_crowned_crane_air_hurt_r", "red_crowned_crane_death", "red_crowned_crane_peck", "red_crowned_crane_dance",
                "egret_perch", "egret_walk", "egret_flap", "egret_soar",
                "egret_fall", "egret_takeoff", "egret_land", "egret_call",
                "egret_hurt_l", "egret_hurt_r", "egret_air_hurt_l", "egret_air_hurt_r",
                "egret_death", "egret_fish", "cormorant_perch", "cormorant_walk",
                "cormorant_flap", "cormorant_soar", "cormorant_fall", "cormorant_takeoff",
                "cormorant_land", "cormorant_call", "cormorant_hurt_l", "cormorant_hurt_r",
                "cormorant_air_hurt_l", "cormorant_air_hurt_r", "cormorant_death", "cormorant_peck",
                "cormorant_dry", "golden_pheasant_perch", "golden_pheasant_walk", "golden_pheasant_flap",
                "golden_pheasant_soar", "golden_pheasant_fall", "golden_pheasant_takeoff", "golden_pheasant_land",
                "golden_pheasant_call", "golden_pheasant_hurt_l", "golden_pheasant_hurt_r", "golden_pheasant_air_hurt_l",
                "golden_pheasant_air_hurt_r", "golden_pheasant_death", "golden_pheasant_peck", "golden_pheasant_display",
                // 鹰（飞禽骨架）：循环六段、一次性十段。
                "eagle_perch", "eagle_walk", "eagle_flap", "eagle_soar",
                "eagle_stoop", "eagle_fall", "eagle_takeoff", "eagle_land",
                "eagle_strike", "eagle_peck", "eagle_call", "eagle_hurt_l",
                "eagle_hurt_r", "eagle_air_hurt_l", "eagle_air_hurt_r", "eagle_death",
                // 蛇（蛇骨架）：循环三段、一次性五段。
                "viper_idle", "viper_walk", "viper_coil", "viper_strike",
                "viper_hiss", "viper_hurt_l", "viper_hurt_r", "viper_death",
                // 昧妄（贡献者 NPC）：火边坐进入、循环、起身、挨打快起，坐着的八个手势，站着的打量和猫腰溜。
                "idle_meiwang_fireside_enter", "idle_meiwang_fireside", "idle_meiwang_fireside_exit",
                "idle_meiwang_fireside_exit_quick",
                "gesture_meiwang_pick_teeth", "gesture_meiwang_gourd_tap", "gesture_meiwang_toss_bean",
                "gesture_meiwang_wipe_hands", "gesture_meiwang_temple_tap", "gesture_meiwang_shrug",
                "gesture_meiwang_gourd_wave", "gesture_meiwang_gourd_give", "gesture_meiwang_size_up", "gesture_meiwang_slink",
                "qinggong_wall_climb", "qinggong_wall_kick",
                // 0.1.2 真炁轻功：踏空二段跳、水上漂、失速下沉；飞檐走壁左右、快速爬墙、滑翔展身/滑/落地。
                "qinggong_air_step", "qinggong_water_run", "qinggong_water_sink",
                "qinggong_wall_run_right", "qinggong_wall_run_left", "qinggong_wall_climb_fast",
                "qinggong_glide_open", "qinggong_glide", "qinggong_glide_land",
                "restraint_hands_bound", "restraint_hands_bound_robed",
                "restraint_struggle_hands", "restraint_struggle_hands_robed",
                "restraint_tethered", "restraint_tethered_robed",
                "restraint_struggle_legs", "restraint_struggle_legs_robed",
                "restraint_apply_cuffs",
                // 练身卷：举石锁、铁砂掌（起势+循环、收势）。
                "stone_lock_lift", "stone_lock_lift_exit", "sand_palm_strike", "sand_palm_strike_exit",
                // 练身卷第二批：平举水桶、蛙跳（起势+循环、收势）。
                "water_bucket_hold", "water_bucket_hold_exit", "frog_jump", "frog_jump_exit",
                // 练身卷第三门：踏阶（起势+循环、收势）。
                "step_up", "step_up_exit",
                // 练身卷：急踏调息（起势+循环、收势）。
                "high_knee_breath", "high_knee_breath_exit",
                // 暗器：袖箭、梅花镖、铁莲子、飞蝗石（Hidden-Weapons 按 ID 播）。
                "sleeve_arrow_raise", "sleeve_arrow_ready", "sleeve_arrow_level", "sleeve_arrow_aim",
                "sleeve_arrow_fire", "sleeve_arrow_snap", "sleeve_arrow_ease", "sleeve_arrow_lower",
                "plum_dart_draw", "plum_dart_aim", "plum_dart_throw", "plum_dart_toss",
                "plum_dart_gather", "plum_dart_cock", "plum_dart_fan", "plum_dart_lower",
                "iron_lotus_draw", "iron_lotus_aim", "iron_lotus_flick", "iron_lotus_lower",
                "locust_stone_draw", "locust_stone_aim", "locust_stone_hurl", "locust_stone_lower",
                "sleeve_arrow_raise_off", "sleeve_arrow_ready_off", "sleeve_arrow_level_off", "sleeve_arrow_aim_off",
                "sleeve_arrow_fire_off", "sleeve_arrow_snap_off", "sleeve_arrow_ease_off", "sleeve_arrow_lower_off",
                "sleeve_arrow_level_armed", "sleeve_arrow_aim_armed", "sleeve_arrow_fire_armed", "sleeve_arrow_ease_armed",
                "sleeve_arrow_level_armed_off", "sleeve_arrow_aim_armed_off", "sleeve_arrow_fire_armed_off", "sleeve_arrow_ease_armed_off",
                "draw_dart_pouch",
                // 藤牌：举起、举稳、挡一下、放下（Forge 按 ID 播）。
                "rattan_shield_raise", "rattan_shield_hold", "rattan_shield_hit", "rattan_shield_lower",
                "rattan_shield_raise_off", "rattan_shield_hold_off", "rattan_shield_hit_off", "rattan_shield_lower_off",
                // 真炁功法：苇间五剑、重脊四刀（整套一条，含副手）。
                "weijian_zhenqi_chain", "weijian_zhenqi_chain_off", "saber_zhenqi_chain", "saber_zhenqi_chain_off",
                "ferry_zhenqi_chain", "ferry_zhenqi_chain_off",
                "gate_zhenqi_chain", "gate_zhenqi_chain_off",
                "through_zhenqi_chain", "hammer_zhenqi_chain", "hammer_zhenqi_chain_off",
                // 神兵三个人物（0.1.2）：大头目四式和应战、认输，练功的人三掌，费听潮解剑、交剑，玩家骨架。
                "ember_chop", "ember_chop_off", "ember_sweep", "ember_sweep_off",
                "ember_spin", "ember_spin_off", "ember_upcut", "ember_upcut_off",
                "ice_sit_push", "ice_sit_press", "ice_sit_backhand", "gesture_fort_chief_accept",
                "gesture_fort_chief_yield", "gesture_fei_tingchao_lay_sword", "gesture_fei_tingchao_yield_sword",
                "seal_zhenqi_chain", "venom_zhenqi_chain", "legwork_zhenqi_chain",
                "wayfarer_zhenqi_chain", "wayfarer_zhenqi_chain_off",
                // 炼丹工序：掀盖、投药、掐诀控火（文、武）、封炉、开炉取丹、出丹渣。
                "alchemy_lid_open", "alchemy_feed", "alchemy_fire_seal_wen", "alchemy_fire_seal_wu",
                "alchemy_lid_close", "alchemy_pill_take", "alchemy_fail",
                // 二、三阶丹炉隔空托引炉盖：掀盖、封炉、开盖取丹、掀盖出渣。
                "alchemy_lid_raise", "alchemy_lid_lower", "alchemy_ding_take", "alchemy_ding_fail",
                "grave_scabbard_don", "grave_scabbard_doff", "grave_scabbard_draw",
                "whetstone_grind", "whetstone_slip",
                // 外治（医疗附属）：缠腿、缠臂、缠躯干、腿夹板、臂夹板，各有一版穿袍子的村民骨架。
                "medical_wrap_leg", "medical_wrap_arm", "medical_wrap_torso",
                "medical_splint_leg", "medical_splint_arm",
                "medical_wrap_arm_robed", "medical_wrap_torso_robed",
                "medical_splint_arm_robed",
                // 路人窃窃私语：夸、闲话、惧怕三组的说和听，偷看两段，散开两段；玩家版和村民骨架版。
                "gesture_whisper_praise_tell", "gesture_whisper_praise_hear",
                "gesture_whisper_plain_tell", "gesture_whisper_plain_hear",
                "gesture_whisper_dread_tell", "gesture_whisper_dread_hear",
                "gesture_whisper_peek", "gesture_whisper_peek_tell",
                "gesture_whisper_part_calm", "gesture_whisper_part_hurry",
                "gesture_whisper_praise_tell_robed", "gesture_whisper_praise_hear_robed",
                "gesture_whisper_plain_tell_robed", "gesture_whisper_plain_hear_robed",
                "gesture_whisper_dread_tell_robed", "gesture_whisper_dread_hear_robed",
                "gesture_whisper_peek_robed", "gesture_whisper_peek_tell_robed",
                "gesture_whisper_part_calm_robed", "gesture_whisper_part_hurry_robed",
                // 剧情 NPC 和路人挨打的反应（0.1.2 G 线）：惊慌、求饶、求饶起身、护物求饶、拔兵器、空手还手，玩家版和 _robed。
                "gesture_react_hunter_raise", "gesture_react_panic", "gesture_react_plead", "gesture_react_guard_plead", "gesture_react_draw", "gesture_react_draw_bare", "gesture_react_plead_rise",
                "gesture_react_panic_robed", "gesture_react_plead_robed", "gesture_react_guard_plead_robed", "gesture_react_draw_robed", "gesture_react_draw_bare_robed", "gesture_react_plead_rise_robed",
                // 车船器械（一档）：竹筏、渔船、床弩，玩家骨架。
                "vehicle_raft_stand", "vehicle_raft_push", "vehicle_raft_turn_l",
                "vehicle_raft_turn_r", "vehicle_raft_back", "vehicle_raft_drift",
                "vehicle_boat_sit", "vehicle_boat_row", "vehicle_boat_turn_l",
                "vehicle_boat_turn_r", "vehicle_boat_back", "vehicle_crossbow_aim",
                "vehicle_crossbow_crank", "vehicle_crossbow_load", "vehicle_crossbow_fire",
                // 床弩两个帮手推绞盘，玩家骨架。
                "vehicle_crossbow_help_l", "vehicle_crossbow_help_r",
                "vehicle_boat_fisher", "vehicle_crossbow_wait_l", "vehicle_crossbow_wait_r",
                // 铁匠：磨刀、回炉、接过看刃、对光、递还，玩家版和 _robed。
                "idle_smith_whet_enter", "idle_smith_whet", "idle_smith_whet_exit",
                "idle_smith_reforge_enter", "idle_smith_reforge", "idle_smith_reforge_exit",
                "gesture_smith_take", "gesture_smith_sight", "gesture_smith_hand_back",
                "idle_smith_whet_enter_robed", "idle_smith_whet_robed", "idle_smith_whet_exit_robed",
                "idle_smith_reforge_enter_robed", "idle_smith_reforge_robed", "idle_smith_reforge_exit_robed",
                "gesture_smith_take_robed", "gesture_smith_sight_robed", "gesture_smith_hand_back_robed",
                // 揭榜（第一步）：逃犯、差人、玩家，玩家骨架。
                "idle_fugitive_eat", "idle_fugitive_kneel", "gesture_fugitive_recognized",
                "gesture_fugitive_yield", "gesture_fugitive_explain", "gesture_fugitive_give_key",
                "gesture_fugitive_leave", "gesture_runner_greet", "gesture_runner_check_proof",
                "gesture_runner_pay", "gesture_runner_check_captive", "gesture_runner_take_chain",
                "player_take_notice", "player_compare_notice", "player_present_proof",
                // 埋人立碑：玩家动土、收遗物、立牌，亲友道谢、接遗物、质问，玩家骨架。
                "player_burial_dig_enter", "player_burial_dig", "player_burial_dig_exit",
                "player_burial_take_relic", "player_burial_set_marker", "gesture_burial_thanks",
                "gesture_burial_receive", "gesture_burial_confront",
                // 江湖往来（搭话）：公共交谈池的招呼、告辞（玩家版和村民骨架版），玩家自己的打招呼、告辞（空手、拿着东西）。
                // 日常公用：放下、拾取、递、接，玩家版和 _robed。
                "gesture_common_set_down", "gesture_common_pick_up",
                "gesture_common_give", "gesture_common_take",
                "gesture_common_set_down_robed", "gesture_common_pick_up_robed",
                "gesture_common_give_robed", "gesture_common_take_robed",
                "gesture_social_greet_nod", "gesture_social_greet_nod_off", "gesture_social_greet_palm",
                "gesture_social_greet_palm_off", "gesture_social_farewell_bow", "gesture_social_farewell_wave",
                "gesture_social_farewell_wave_off", "gesture_social_greet_nod_robed", "gesture_social_greet_nod_off_robed",
                "gesture_social_greet_palm_robed", "gesture_social_greet_palm_off_robed", "gesture_social_farewell_bow_robed",
                "gesture_social_farewell_wave_robed", "gesture_social_farewell_wave_off_robed", "social_hail",
                "social_hail_off", "social_hail_held", "social_hail_held_off",
                "social_part", "social_part_off", "social_part_held",
                "social_part_held_off",
                // 求签（0.1.2）：神龛前上香、摇签筒。
                "lots_shrine_incense", "lots_tube_shake",
                // 江湖往来（搭话）第二批：打量、见兵器一缩、扭头不理、指路五个方向（玩家版和村民骨架版）。
                "gesture_social_greet_wary", "gesture_social_flinch", "gesture_social_rebuff",
                "gesture_social_rebuff_off", "gesture_social_point_front", "gesture_social_point_front_off",
                "gesture_social_point_front_left", "gesture_social_point_front_left_off", "gesture_social_point_front_right",
                "gesture_social_point_front_right_off", "gesture_social_point_left", "gesture_social_point_left_off",
                "gesture_social_point_right", "gesture_social_point_right_off", "gesture_social_greet_wary_robed",
                "gesture_social_flinch_robed", "gesture_social_rebuff_robed", "gesture_social_rebuff_off_robed",
                "gesture_social_point_front_robed", "gesture_social_point_front_off_robed", "gesture_social_point_front_left_robed",
                "gesture_social_point_front_left_off_robed", "gesture_social_point_front_right_robed", "gesture_social_point_front_right_off_robed",
                "gesture_social_point_left_robed", "gesture_social_point_left_off_robed", "gesture_social_point_right_robed",
                "gesture_social_point_right_off_robed",
                // 白苇馆拜师（0.1.2）：关泊声收帖、点拨、送行，执事说话，玩家递帖行礼，玩家骨架。
                "idle_guan_watch", "idle_guan_watch_enter", "idle_guan_watch_exit",
                "gesture_guan_accept_card", "gesture_guan_decline_card", "gesture_guan_approve",
                "pupil_present_card", "pupil_bow_master",
                // 名声访客·苦主上门（0.1.2）：攥衣角等着，指面、说理、接回东西、作罢、被赶走，玩家骨架。
                "idle_fame_aggrieved", "idle_fame_aggrieved_enter", "idle_fame_aggrieved_exit",
                "gesture_fame_aggrieved_arrive", "gesture_fame_aggrieved_talk", "gesture_fame_aggrieved_take",
                "gesture_fame_aggrieved_relent", "gesture_fame_aggrieved_driven",
                // 比武围观（0.1.2）：踮脚张望、攥拳较劲两段活计，叫好、缩脖、护人、议论九样手势，玩家版和村民骨架版。
                "idle_onlook_crane", "idle_onlook_tense", "idle_onlook_crane_enter",
                "idle_onlook_crane_exit", "idle_onlook_tense_enter", "idle_onlook_tense_exit",
                "gesture_onlook_clap", "gesture_onlook_hail", "gesture_onlook_approve",
                "gesture_onlook_flinch", "gesture_onlook_shield", "gesture_onlook_point",
                "gesture_onlook_lean", "gesture_onlook_groan", "gesture_onlook_mimic",
                "idle_onlook_crane_robed", "idle_onlook_tense_robed", "idle_onlook_crane_enter_robed",
                "idle_onlook_crane_exit_robed", "idle_onlook_tense_enter_robed", "idle_onlook_tense_exit_robed",
                "gesture_onlook_clap_robed", "gesture_onlook_hail_robed", "gesture_onlook_approve_robed",
                "gesture_onlook_flinch_robed", "gesture_onlook_shield_robed", "gesture_onlook_point_robed",
                "gesture_onlook_lean_robed", "gesture_onlook_groan_robed", "gesture_onlook_mimic_robed",
                "gesture_guan_correct_wrist", "gesture_guan_correct_stance", "gesture_guan_receive_blade",
                "gesture_guan_slow_palm", "gesture_guan_give_copy", "gesture_guan_hang_plate",
                "gesture_guan_farewell_pupil", "pupil_offer_incense", "gesture_steward_address",
                "gesture_steward_note", "gesture_steward_doubt",
                // 旧包扎、上夹板四段的 _off（0.1.2）：伤在右边、左手干活，原段不动，玩家骨架。
                "medical_wrap_arm_off", "medical_wrap_leg_off", "medical_splint_arm_off",
                "medical_splint_leg_off",
                // 伤口和治疗物自用动作（0.1.2）：抹药、贴膏药、拔箭，手臂、腿、躯干各一，玩家骨架。
                "medical_salve_arm", "medical_salve_leg", "medical_salve_torso",
                "medical_plaster_arm", "medical_plaster_leg", "medical_plaster_torso",
                "medical_pull_arrow_arm", "medical_pull_arrow_leg", "medical_pull_arrow_torso",
                "medical_salve_arm_off", "medical_salve_leg_off", "medical_plaster_arm_off",
                "medical_plaster_leg_off", "medical_pull_arrow_arm_off", "medical_pull_arrow_leg_off",
                // 治疗物自用动作（0.1.2）：止血带臂、腿，挂吊臂带和吊臂姿态左、右，玩家骨架。
                "medical_sling_hold_left", "medical_sling_hold_right", "medical_tourniquet_arm",
                "medical_tourniquet_leg", "medical_sling_put_on_left", "medical_sling_put_on_right",
                "medical_tourniquet_arm_off", "medical_tourniquet_leg_off",
                // 取下绷带、取下夹板（0.1.2）：臂、腿（各带 _off）、躯干，玩家骨架。
                "medical_unwrap_arm", "medical_unwrap_leg", "medical_unwrap_torso",
                "medical_unsplint_arm", "medical_unsplint_leg", "medical_unwrap_arm_off",
                "medical_unwrap_leg_off", "medical_unsplint_arm_off", "medical_unsplint_leg_off",
                // 戴眼罩（带 _off，伤右眼）、蒙眼布（0.1.2），玩家骨架。
                "medical_eyepatch_on", "medical_eyepatch_on_off", "medical_blindfold_on",
                // 敷眼药（0.1.2）：左眼、右眼各一，玩家骨架。
                "medical_eye_salve_left", "medical_eye_salve_right",
                // 拄拐走路、拄拐站着（0.1.2）：伤左腿、伤右腿各一，循环，玩家骨架。
                "medical_crutch_walk_left", "medical_crutch_walk_right", "medical_crutch_idle_left",
                "medical_crutch_idle_right",
                // 江湖榜席主的活计（0.1.2）：压腿、撑篙、理缆绳、对桩试掌、坐石闭目，各进、循环、出，玩家骨架。
                "idle_he_leg_press", "idle_ye_pole_punt", "idle_ye_coil_rope",
                "idle_guan_palm_post", "idle_jiang_sit_rock", "idle_he_leg_press_enter",
                "idle_he_leg_press_exit", "idle_ye_pole_punt_enter", "idle_ye_pole_punt_exit",
                "idle_ye_coil_rope_enter", "idle_ye_coil_rope_exit", "idle_guan_palm_post_enter",
                "idle_guan_palm_post_exit", "idle_jiang_sit_rock_enter", "idle_jiang_sit_rock_exit",
                // 费听潮拭剑、走剑，渡口账房拨算盘、翻账（0.1.2），各进、循环、出，玩家骨架。
                "idle_fei_wipe_sword", "idle_fei_solo_sword", "idle_clerk_abacus",
                "idle_clerk_ledger", "idle_fei_wipe_sword_enter", "idle_fei_wipe_sword_exit",
                "idle_fei_solo_sword_enter", "idle_fei_solo_sword_exit", "idle_clerk_abacus_enter",
                "idle_clerk_abacus_exit", "idle_clerk_ledger_enter", "idle_clerk_ledger_exit",
                // 剧情人物的活计（0.1.2）：失主来回倒脚，山贼抛铜钱、磨刀，走火修士抱头，寻仇少年按剑手，各进、循环、出，玩家骨架。
                "idle_cartowner_pace", "idle_bandit_coin", "idle_bandit_whet",
                "idle_frantic_clutch", "idle_avenger_hilt", "idle_cartowner_pace_enter",
                "idle_cartowner_pace_exit", "idle_bandit_coin_enter", "idle_bandit_coin_exit",
                "idle_bandit_whet_enter", "idle_bandit_whet_exit", "idle_frantic_clutch_enter",
                "idle_frantic_clutch_exit", "idle_avenger_hilt_enter", "idle_avenger_hilt_exit",
                // 剧情人物的活计·第二批（0.1.2）：传功弟子扫地，黑店店家擦桌，柴房旅人捆着手，角落客人抿酒，各进、循环、出，玩家骨架。
                "idle_disciple_sweep", "idle_innkeeper_wipe", "idle_traveler_bound",
                "idle_guest_sip", "idle_disciple_sweep_enter", "idle_disciple_sweep_exit",
                "idle_innkeeper_wipe_enter", "idle_innkeeper_wipe_exit", "idle_traveler_bound_enter",
                "idle_traveler_bound_exit", "idle_guest_sip_enter", "idle_guest_sip_exit",
                // 镇场之宝（0.1.2）：拔惊蛰四段，守霜信的人坐着、睁眼、起身，玩家骨架。
                "player_thunder_strain", "idle_frost_keeper_sit", "player_thunder_grip",
                "player_thunder_jolt", "player_thunder_draw", "gesture_frost_keeper_stir",
                "gesture_frost_keeper_wake",
                // 揭榜（第二步）：大头目、盗墓贼，玩家骨架。
                "idle_outlaw_whet", "idle_outlaw_kneel", "idle_grave_robber_sift",
                "idle_grave_robber_cower", "gesture_outlaw_leave", "gesture_grave_robber_leave",
                "gesture_outlaw_recognized", "gesture_outlaw_yield", "gesture_outlaw_bargain",
                "gesture_outlaw_give_scarf", "gesture_grave_robber_throw_dirt", "gesture_grave_robber_yield",
                "gesture_grave_robber_confess", "gesture_grave_robber_give_spade",
                // 走镖（0.1.2）：镖局管事、镖师、托镖人、收货掌柜、劫道的和玩家，玩家骨架。
                "idle_client_hug_crate", "gesture_steward_assign_crate", "gesture_keeper_check_seal",
                "gesture_client_entrust", "gesture_client_refused", "player_present_crate",
                "player_set_down_crate", "gesture_passer_robber_seize_crate", "gesture_steward_no_work",
                "gesture_steward_take_payment", "gesture_steward_name_price", "gesture_steward_know_token",
                "gesture_steward_enrol", "gesture_steward_strike_name", "gesture_keeper_pay_carrier",
                "gesture_passer_robber_eye_cargo", "gesture_escort_cold_look", "player_sign_roll",
                // 自己治伤（怪、NPC、同伴共用）：坐、蹲、跪着包扎和上夹板，吞药，探头，甩布起身；_robed 是村民骨架。
                "medicine_swallow", "medical_look_out", "medical_look_out_robed",
                "medical_drop_and_rise", "medical_drop_and_rise_robed",
                "medical_wrap_leg_seated",
                "medical_wrap_arm_crouched", "medical_wrap_torso_kneeling",
                "eat_robed",
                "medical_wrap_arm_crouched_off",
                "medical_splint_leg_seated",
                "medical_salve_torso_robed",
                "medical_wrap_leg_seated_off",
                "medical_splint_leg_seated_off",
                "medical_salve_arm_robed", "drink_robed",
                "medical_splint_arm_seated", "medical_splint_arm_seated_off",
                "medical_wrap_leg_seated_robed", "medical_wrap_leg_seated_off_robed", "medical_splint_leg_seated_robed",
                "medical_splint_leg_seated_off_robed",
                // 取下治疗物（0.1.2）：揭膏药、解止血带、解吊臂带、摘眼罩、解蒙眼布，臂、腿和眼罩带 _off，玩家骨架。
                "medical_peel_plaster_arm", "medical_peel_plaster_leg", "medical_peel_plaster_torso",
                "medical_untie_tourniquet_arm", "medical_untie_tourniquet_leg", "medical_eyepatch_doff",
                "medical_blindfold_doff", "medical_sling_take_off_left", "medical_sling_take_off_right",
                "medical_peel_plaster_arm_off", "medical_peel_plaster_leg_off", "medical_untie_tourniquet_arm_off",
                "medical_untie_tourniquet_leg_off", "medical_eyepatch_doff_off",
                // 弩和猎弓（0.1.2）：手弩上弦、平举、射，连弩装匣、端着、扳杠射，猎弓拉弓撒放，各带副手版，玩家骨架。
                "hand_crossbow_hold", "repeating_crossbow_hold", "hand_crossbow_charge",
                "hand_crossbow_fire", "repeating_crossbow_load", "repeating_crossbow_fire",
                "hunting_bow_draw", "hand_crossbow_hold_off", "repeating_crossbow_hold_off",
                "hand_crossbow_charge_off", "hand_crossbow_fire_off", "repeating_crossbow_load_off",
                "repeating_crossbow_fire_off", "hunting_bow_draw_off",
                // 出身支线（0.1.2）：灯草鬼、卢婶、蒯家旺、孩子娘、贾铁口，活计进、循环、出和手势，玩家骨架。
                "idle_branch_roof_thief", "idle_branch_escort_mother", "idle_branch_escort_mother_bowl",
                "idle_branch_mill_owner", "idle_branch_mill_owner_heap", "idle_branch_sick_child_mother",
                "idle_branch_false_star", "idle_branch_roof_thief_enter", "idle_branch_roof_thief_exit",
                "idle_branch_escort_mother_enter", "idle_branch_escort_mother_exit", "idle_branch_mill_owner_enter",
                "idle_branch_mill_owner_exit", "idle_branch_sick_child_mother_enter", "idle_branch_sick_child_mother_exit",
                "idle_branch_false_star_enter", "idle_branch_false_star_exit", "gesture_branch_roof_thief_talk",
                "gesture_branch_roof_thief_giveup", "gesture_branch_escort_mother_talk", "gesture_branch_escort_mother_lift",
                "gesture_branch_escort_mother_bowl", "gesture_branch_mill_owner_talk", "gesture_branch_mill_owner_dump",
                "gesture_branch_sick_child_mother_talk", "gesture_branch_sick_child_mother_cup", "gesture_branch_false_star_talk",
                "gesture_branch_false_star_last", "gesture_branch_escort_mother_beckon", "gesture_branch_mill_owner_purse",
                "gesture_branch_false_star_bluff",
                // 出身支线（0.1.2）：韩掌鞭、老火、豆苗儿、岳守时、山雀、年轻镖师扒饭，活计进、循环、出和手势，玩家骨架。
                "idle_branch_mule_captain", "idle_branch_caravan_cook", "idle_branch_mule_boy",
                "idle_branch_caravan_timekeeper", "idle_branch_cliff_guide", "idle_branch_young_escort_eat",
                "idle_branch_mule_captain_enter", "idle_branch_mule_captain_exit", "idle_branch_caravan_cook_enter",
                "idle_branch_caravan_cook_exit", "idle_branch_mule_boy_enter", "idle_branch_mule_boy_exit",
                "idle_branch_caravan_timekeeper_enter", "idle_branch_caravan_timekeeper_exit", "idle_branch_cliff_guide_enter",
                "idle_branch_cliff_guide_exit", "idle_branch_young_escort_eat_enter", "idle_branch_young_escort_eat_exit",
                "gesture_branch_mule_captain_talk", "gesture_branch_mule_captain_bell", "gesture_branch_caravan_cook_talk",
                "gesture_branch_caravan_cook_spatula", "gesture_branch_mule_boy_talk", "gesture_branch_mule_boy_reins",
                "gesture_branch_caravan_timekeeper_talk", "gesture_branch_caravan_timekeeper_plaque", "gesture_branch_cliff_guide_talk",
                "gesture_branch_cliff_guide_crack",
                // 出身支线（0.1.2）：桑知苦、连横舟、来买消息的人、客栈伙计，活计进、循环、出和手势，玩家骨架。
                "idle_branch_lame_healer", "idle_branch_unsworn_brother", "idle_branch_tip_buyer",
                "idle_branch_inn_clerk", "idle_branch_lame_healer_enter", "idle_branch_lame_healer_exit",
                "idle_branch_unsworn_brother_enter", "idle_branch_unsworn_brother_exit", "idle_branch_tip_buyer_enter",
                "idle_branch_tip_buyer_exit", "idle_branch_inn_clerk_enter", "idle_branch_inn_clerk_exit",
                "gesture_branch_lame_healer_talk", "gesture_branch_lame_healer_offer", "gesture_branch_tip_buyer_talk",
                "gesture_branch_tip_buyer_pay", "gesture_branch_inn_clerk_talk", "gesture_branch_inn_clerk_mirror",
                "gesture_branch_unsworn_brother_talk", "gesture_branch_unsworn_brother_share",
                // 出身支线（0.1.2）：年轻镖师、老汉、船姑娘、白巾拳手，山雀、岳守时、连横舟后来加要的几段，玩家骨架。
                "idle_branch_young_escort", "idle_branch_village_spokesman", "idle_branch_cliff_guide_prone",
                "idle_branch_caravan_timekeeper_hurt", "idle_branch_unsworn_brother_sling", "idle_branch_boat_sister",
                "idle_branch_young_escort_enter", "idle_branch_young_escort_exit", "idle_branch_village_spokesman_enter",
                "idle_branch_village_spokesman_exit", "idle_branch_cliff_guide_prone_enter", "idle_branch_cliff_guide_prone_exit",
                "idle_branch_caravan_timekeeper_hurt_enter", "idle_branch_caravan_timekeeper_hurt_exit", "idle_branch_unsworn_brother_sling_enter",
                "idle_branch_unsworn_brother_sling_exit", "idle_branch_boat_sister_enter", "idle_branch_boat_sister_exit",
                "gesture_branch_young_escort_talk", "gesture_branch_village_spokesman_talk", "gesture_branch_caravan_timekeeper_cover",
                "gesture_branch_unsworn_brother_raise", "gesture_branch_boat_sister_talk", "gesture_branch_boat_sister_leave_boat",
                "gesture_branch_thin_boxer_split",
                // 出身支线（0.1.2）：里正褚有田、胖婶、何长脚，活计进、循环、出和手势，玩家骨架。
                "idle_branch_bell_headman", "idle_branch_bell_headman_measure", "idle_branch_feast_cook",
                "idle_branch_porter_head", "idle_branch_bell_headman_enter", "idle_branch_bell_headman_exit",
                "idle_branch_bell_headman_measure_enter", "idle_branch_bell_headman_measure_exit", "idle_branch_feast_cook_enter",
                "idle_branch_feast_cook_exit", "idle_branch_porter_head_enter", "idle_branch_porter_head_exit",
                "gesture_branch_bell_headman_talk", "gesture_branch_bell_headman_read", "gesture_branch_feast_cook_talk",
                "gesture_branch_feast_cook_pot", "gesture_branch_porter_head_talk", "gesture_branch_porter_head_abacus",
                // 出身支线（0.1.2）：阿樟、春苗，活计进、循环、出和手势，玩家骨架。
                "idle_branch_joiner", "idle_branch_joiner_wait", "idle_branch_tofu_girl",
                "idle_branch_joiner_enter", "idle_branch_joiner_exit", "idle_branch_tofu_girl_enter",
                "idle_branch_tofu_girl_exit", "gesture_branch_joiner_talk", "gesture_branch_joiner_chest",
                "gesture_branch_joiner_drop", "gesture_branch_tofu_girl_talk",
                // 出身支线（0.1.2）：闻素、路小棠，春苗坐箱子，活计进、循环、出和手势，玩家骨架。
                "idle_branch_manual_sister", "idle_branch_manual_brother", "idle_branch_tofu_girl_sit",
                "idle_branch_manual_sister_enter", "idle_branch_manual_sister_exit", "idle_branch_manual_brother_enter",
                "idle_branch_manual_brother_exit", "gesture_branch_manual_sister_talk", "gesture_branch_manual_sister_bow",
                "gesture_branch_manual_brother_talk", "gesture_branch_manual_brother_trace", "gesture_branch_tofu_girl_sit",
                // 出身支线（0.1.2）：看星星的外乡人，路小棠、毛豆、闻素后来加要的几段，活计进、循环、出和手势，玩家骨架。
                "idle_branch_star_seeker", "idle_branch_manual_brother_search", "idle_branch_manual_brother_pebble",
                "idle_branch_rope_boy_incense", "idle_branch_manual_sister_stand", "idle_branch_star_seeker_enter",
                "idle_branch_star_seeker_exit", "idle_branch_manual_brother_search_enter", "idle_branch_manual_brother_search_exit",
                "idle_branch_manual_brother_pebble_enter", "idle_branch_manual_brother_pebble_exit", "idle_branch_rope_boy_incense_enter",
                "idle_branch_rope_boy_incense_exit", "idle_branch_manual_sister_stand_enter", "idle_branch_manual_sister_stand_exit",
                "gesture_branch_star_seeker_talk", "gesture_branch_star_seeker_draw", "gesture_branch_rope_boy_flag",
                // 出身支线（0.1.2）：米三担、阿满，活计进、循环、出和手势，玩家骨架。
                "idle_branch_mule_driver", "idle_branch_bacon_boy", "idle_branch_bacon_boy_mimic",
                "idle_branch_bacon_boy_fallen", "idle_branch_bacon_boy_ready", "idle_branch_mule_driver_enter",
                "idle_branch_mule_driver_exit", "idle_branch_bacon_boy_enter", "idle_branch_bacon_boy_exit",
                "idle_branch_bacon_boy_mimic_enter", "idle_branch_bacon_boy_mimic_exit", "gesture_branch_mule_driver_talk",
                "gesture_branch_mule_driver_stroke", "gesture_branch_mule_driver_rise", "gesture_branch_bacon_boy_talk",
                "gesture_branch_bacon_boy_getup",
                // 出身支线（0.1.2）：钱串子、屠掌柜、谈砚农、毛豆、酒肆掌柜，活计进、循环、出和手势，玩家骨架。
                "idle_branch_coffin_debtor", "idle_branch_coffin_debtor_sit", "idle_branch_coffin_debtor_dead",
                "idle_branch_pork_creditor", "idle_branch_survey_clerk", "idle_branch_rope_boy",
                "idle_branch_wine_keeper", "idle_branch_pork_creditor_enter", "idle_branch_pork_creditor_exit",
                "idle_branch_survey_clerk_enter", "idle_branch_survey_clerk_exit", "idle_branch_rope_boy_enter",
                "idle_branch_rope_boy_exit", "idle_branch_wine_keeper_enter", "idle_branch_wine_keeper_exit",
                "gesture_branch_coffin_debtor_talk", "gesture_branch_coffin_debtor_dead", "gesture_branch_coffin_debtor_sneeze",
                "gesture_branch_pork_creditor_talk", "gesture_branch_pork_creditor_halt", "gesture_branch_survey_clerk_talk",
                "gesture_branch_survey_clerk_redraw", "gesture_branch_rope_boy_talk", "gesture_branch_rope_boy_stake",
                "gesture_branch_wine_keeper_talk", "gesture_branch_wine_keeper_page",
                // 踏江残页（0.1.2）：顿足生澜、推浪送舟，渡口老人背手站着、点水那一脚，玩家骨架。
                "idle_river_elder", "river_stomp_ring", "river_push_wave",
                "river_elder_part",
                // 新箱子（0.1.2）：喂饿匣、按冷蜡函、接气路，抱起放下和抱着走，放葫芦、塞塞子，玩家骨架。
                "player_hungry_box_feed", "player_wax_case_press", "player_qi_path_hold",
                "player_wax_case_carry", "player_hungry_box_feed_enter", "player_hungry_box_feed_exit",
                "player_hungry_box_feed_full", "player_wax_case_press_enter", "player_wax_case_press_exit",
                "player_wax_case_press_done", "player_qi_path_enter", "player_qi_path_turn",
                "player_qi_path_exit", "player_wax_case_lift", "player_wax_case_set_down",
                "player_qi_gourd_set_down", "player_qi_gourd_cork",
                // 新箱子补三组（0.1.2）：倒葫芦、撬饿匣、搬饿匣，玩家骨架。
                "player_qi_gourd_pour", "player_hungry_box_pry", "player_hungry_box_carry",
                "player_qi_gourd_pour_enter", "player_qi_gourd_pour_exit", "player_hungry_box_pry_enter",
                "player_hungry_box_pry_give", "player_hungry_box_lift", "player_hungry_box_set_down",
                // 好货在后堂（0.1.2）：铁匠上门板、拖长匣、开匣让人看，玩家骨架。
                "gesture_backroom_wait", "gesture_backroom_shutter", "gesture_backroom_drag_case",
                "gesture_backroom_open_case",
                // 埋一只匣（0.1.2）：徒手埋匣、起土、托着匣，守匣的人念字，玩家骨架。
                "player_cache_hold", "player_cache_bury", "player_cache_unearth",
                "gesture_cache_recite",
                // 地下水宫（0.1.2）：抱石匣、陆上走、水底走，盘闸轮，涉水，扔包，玩家骨架。
                "player_casket_hold", "player_casket_walk", "player_casket_wade",
                "player_sluice_turn", "player_wade_walk", "player_casket_lift",
                "player_casket_set", "player_sluice_turn_enter", "player_sluice_turn_exit",
                "player_pack_throw_off",
                // 移动（0.1.2 一档）：滑铲贴地、攀沿扒沿。
                "move_slide_enter", "move_slide", "move_slide_exit", "move_ledge_hang", "move_ledge_climb",
                // 往上练第一轮：让身、铲过坎、单手挂、看香头，陨铁、宿敌、宝物有主。
                "slip_left", "slip_right", "slip_back_left",
                "slip_back_right", "slip_forward", "slip_duck",
                "move_slide_hop", "move_ledge_hang_one", "idle_incense_gaze",
                "gesture_passer_seeker_shade", "gesture_passer_seeker_test_heat", "gesture_passer_seeker_tongs",
                "gesture_passer_nemesis_claim", "gesture_passer_nemesis_heft", "gesture_passer_nemesis_brandish",
                "gesture_passer_nemesis_yield", "gesture_passer_nemesis_offer", "player_filch_waist",
                "player_filch_caught", "gesture_treasure_ungird", "gesture_treasure_hand_sword",
                "gesture_treasure_hand_vial",
                "move_roll", "move_wall_run_up", "move_slide_jump",
                "weaponidle_sword_flourish", "weaponidle_sword_toss", "weaponidle_sword_form_one",
                "weaponidle_saber_spin", "weaponidle_spirit_orbit", "weaponidle_spirit_hover",
                "weaponidle_sword_listen", "weaponidle_sword_hide", "weaponidle_saber_thumb",
                "weaponidle_saber_shoulder", "weaponidle_dagger_knuckle", "weaponidle_dagger_swap",
                "weaponidle_dagger_nails", "weaponidle_heavy_heft", "weaponidle_heavy_rest",
                "weaponidle_heavy_level", "weaponidle_pole_orbit", "weaponidle_pole_spin",
                "weaponidle_pole_lean", "weaponidle_bow_pluck", "weaponidle_bow_smooth",
                "weaponidle_bow_spin",
                // 鞘（0.1.2）：四只鞘的拔、收，腰上系鞘、解鞘。
                "iron_hoop_sheath_draw", "iron_hoop_sheath_stow", "falling_star_sheath_draw",
                "falling_star_sheath_stow", "baleful_star_sheath_draw", "baleful_star_sheath_stow",
                "flowing_ember_yi_sheath_draw", "flowing_ember_yi_sheath_stow", "frost_letter_sheath_draw",
                "frost_letter_sheath_stow", "waking_thunder_sheath_draw", "waking_thunder_sheath_stow",
                "spring_mirror_sheath_draw", "spring_mirror_sheath_stow", "cold_halberd_sheath_draw",
                "cold_halberd_sheath_stow", "heat_halberd_sheath_draw", "heat_halberd_sheath_stow",
                "tide_bone_sheath_draw", "tide_bone_sheath_stow", "hip_sheath_don",
                "hip_sheath_doff",
                // 路人（0.1.2 路过的江湖人）：收旧货的、带伤赶路的、劫道头目和喽啰、被追杀的、追的人。
                "idle_passer_scrap_carry", "gesture_passer_scrap_set_down", "idle_passer_scrap",
                "gesture_passer_scrap_shoulder", "gesture_passer_scrap_appraise", "idle_passer_wounded_limp",
                "idle_passer_wounded_brace", "gesture_passer_wounded_reach", "gesture_passer_wounded_dress",
                "gesture_passer_wounded_thanks", "gesture_passer_robber_block", "idle_passer_robber",
                "gesture_passer_robber_weigh", "gesture_passer_robber_wave", "idle_passer_lackey",
                "gesture_passer_lackey_jeer", "gesture_passer_lackey_limp_off", "idle_passer_runaway",
                "gesture_passer_runaway_clutch", "idle_passer_runaway_hide", "gesture_passer_chaser_demand",
                "gesture_passer_chaser_stand_down", "gesture_passer_scrap_haggle",
                // 镖队商人（0.1.3）：牵骡子走、牵绳歇脚、开箱看货。
                "idle_passer_convoy_lead", "idle_passer_convoy_rest", "gesture_passer_convoy_show",
                "draw_sword_case", "draw_bow", "draw_crossbow",
                "draw_tool_roll", "draw_food_pouch", "draw_medicine_case", "draw_spear_strap",
                "draw_tool_roll_beside", "draw_food_pouch_beside",
                "gesture_fei_tingchao_scroll",
                "gesture_road_scout_block_robed", "gesture_baleful_stray_knuckle_robed",
                "gesture_fist_master_greet_robed",
                "gesture_fist_master_hand_outer_robed",
                "gesture_fist_master_pass_inner_robed",
                // 盲眼算命人（剧情 FateSeer）：生火，坐下摆卦（进入、循环、退出），坐着的五个手势；只出玩家骨架版。
                "gesture_seer_kindle", "idle_seer_divine", "idle_seer_divine_enter", "idle_seer_divine_exit",
                "gesture_seer_feel_collar", "gesture_seer_listen", "gesture_seer_nudge_bowl",
                "gesture_seer_recite", "gesture_seer_stoke",
                // 陈恪（守墓人线的剑客）：向碑行礼、认剑、问、约练成再来、约剑、口授、笑骂；抱剑等人的进、循环、出。
                "gesture_chenke_tomb_bow", "gesture_chenke_recognize", "gesture_chenke_ask",
                "gesture_chenke_promise", "gesture_chenke_invite", "gesture_chenke_teach",
                "gesture_chenke_laugh_curse", "idle_chenke_wait_enter", "idle_chenke_wait",
                "idle_chenke_wait_exit",
                // 子夜鬼市四个摊主：提灯照货、席地看书、称药、摸封银袋，各一段活计（进入、循环、退出）和一个手势。
                "idle_lamp_tend_enter", "idle_lamp_tend", "idle_lamp_tend_exit", "gesture_sleeve_pinch",
                "idle_read_ground_enter", "idle_read_ground", "idle_read_ground_exit", "gesture_spine_tap",
                "idle_weigh_herbs_enter", "idle_weigh_herbs", "idle_weigh_herbs_exit", "gesture_sigh_count",
                "idle_seal_pouch_enter", "idle_seal_pouch", "idle_seal_pouch_exit", "gesture_condition",
                "illager_evoker_fangs", "illager_evoker_summon", "illager_evoker_wololo", "illager_illusioner_mirror",
                "illager_illusioner_blind", "illager_vindicator_axe_ready",
                "skeleton_bow_shot", "skeleton_bow_shot_off", "rival_guard", "rival_guard_hit",
                "rival_guard_lower", "merchant_hand_over", "witch_brew_pour_off", "witch_brew_stoke_off",
                "witch_brew_rake_off", "suxi_enter", "xunxi_side_step_left", "xunxi_side_step_right",
                "xunxi_side_step_left_off", "xunxi_side_step_right_off",
                // 江湖野兽、马科。
                // 马的玩法动作和各匹马自己的一份起。
                "horse_halt", "horse_neigh", "horse_spook_l", "horse_spook_r",
                "horse_buck", "horse_collapse", "horse_collapse_lie", "horse_collapse_rise",
                "aijiao_graze", "aijiao_walk", "aijiao_trot", "aijiao_run",
                "aijiao_kick", "aijiao_land", "aijiao_hurt_l", "aijiao_hurt_r",
                "aijiao_death", "aijiao_halt", "aijiao_spook_l", "aijiao_spook_r",
                "aijiao_buck", "bailong_walk", "bailong_trot", "bailong_kick",
                "bailong_hurt_l", "bailong_halt", "bailong_spook_r", "bailong_buck",
                "bailong_collapse", "bailong_collapse_lie", "bailong_collapse_rise", "chitu_spook_l",
                "chitu_spook_r", "chitu_collapse", "chitu_collapse_rise", "dayuan_kick",
                "dayuan_death", "dayuan_halt", "dayuan_collapse_lie", "dayuan_collapse_rise",
                "dian_walk", "dian_trot", "dian_run", "dian_kick",
                "dian_buck", "dian_collapse", "dian_collapse_rise", "dilu_walk",
                "dilu_trot", "dilu_run", "dilu_kick", "dilu_hurt_r",
                "dilu_death", "dilu_spook_l", "dilu_collapse", "dilu_collapse_lie",
                "dilu_collapse_rise", "foal_walk", "foal_hurt_r", "foal_death",
                "foal_halt", "foal_buck", "heizong_hurt_r", "heizong_death",
                "heizong_spook_r", "heizong_buck", "heizong_collapse", "heizong_collapse_lie",
                "heizong_collapse_rise", "hequ_walk", "hequ_trot", "hequ_run",
                "hequ_hurt_r", "hequ_halt", "hequ_buck", "hequ_collapse",
                "hequ_collapse_rise", "huangbiao_death", "huangbiao_halt", "huangbiao_spook_r",
                "huangbiao_buck", "huangbiao_collapse", "huangbiao_collapse_lie", "huangbiao_collapse_rise",
                "huangmao_walk", "huangmao_halt", "huangmao_buck", "huangmao_collapse_rise",
                "jueying_trot", "jueying_kick", "jueying_hurt_r", "jueying_death",
                "jueying_collapse_lie", "jueying_collapse_rise", "junma_walk", "junma_trot",
                "junma_run", "junma_buck", "junma_collapse", "junma_collapse_rise",
                "mongol_walk", "mongol_trot", "mongol_run", "mongol_rear",
                "mongol_kick", "mongol_land", "mongol_hurt_l", "mongol_hurt_r",
                "mongol_death", "mongol_halt", "mongol_spook_l", "mongol_spook_r",
                "mongol_buck", "mongol_collapse", "mongol_collapse_lie", "mongol_collapse_rise",
                "nag_rear", "nag_death", "nag_halt", "nag_buck",
                "nag_collapse_lie", "nag_collapse_rise", "qingcong_death", "qingcong_collapse",
                "qingcong_collapse_lie", "qingcong_collapse_rise", "sichuan_walk", "sichuan_trot",
                "sichuan_run", "sichuan_hurt_r", "sichuan_death", "sichuan_buck",
                "sichuan_collapse", "sichuan_collapse_lie", "sichuan_collapse_rise", "taxue_walk",
                "taxue_trot", "taxue_neigh", "taxue_spook_l", "taxue_spook_r",
                "taxue_collapse_lie", "taxue_collapse_rise", "wuzhui_graze", "wuzhui_walk",
                "wuzhui_trot", "wuzhui_run", "wuzhui_kick", "wuzhui_hurt_l",
                "wuzhui_hurt_r", "wuzhui_death", "wuzhui_spook_l", "wuzhui_buck",
                "wuzhui_collapse", "wuzhui_collapse_lie", "wuzhui_collapse_rise", "yema_mu_walk",
                "yema_mu_trot", "yema_mu_run", "yema_mu_kick", "yema_mu_hurt_r",
                "yema_mu_death", "yema_mu_buck", "yema_mu_collapse", "yema_mu_collapse_lie",
                "yema_mu_collapse_rise", "yema_tou_graze", "yema_tou_walk", "yema_tou_trot",
                "yema_tou_run", "yema_tou_hurt_l", "yema_tou_hurt_r", "yema_tou_halt",
                "yema_tou_buck", "yema_tou_collapse", "yema_tou_collapse_rise", "yema_xiao_hurt_r",
                "yema_xiao_halt", "yema_xiao_buck", "yema_xiao_collapse", "yema_xiao_collapse_rise",
                "zhaoyebai_walk", "zhaoyebai_trot", "zhaoyebai_run", "zhaoyebai_hurt_l",
                "zhaoyebai_death", "zhaoyebai_buck", "zhaoyebai_collapse", "zhaoyebai_collapse_lie",
                "zhaoyebai_collapse_rise", "zhuahuang_walk", "zhuahuang_trot", "zhuahuang_run",
                "zhuahuang_buck", "zhuahuang_collapse", "zhuahuang_collapse_rise", "zhuifeng_walk",
                "zhuifeng_trot", "zhuifeng_run", "zhuifeng_rear", "zhuifeng_kick",
                "zhuifeng_buck", "zhuifeng_collapse", "zhuifeng_collapse_lie", "zhuifeng_collapse_rise",
                // 马的玩法动作和各匹马自己的一份止。
                "leopard_idle", "leopard_sniff", "leopard_walk", "leopard_trot",
                "leopard_run", "leopard_stalk", "leopard_pounce", "leopard_swipe",
                "leopard_land", "leopard_hurt_l", "leopard_hurt_r", "leopard_death",
                "tiger_idle",
                "tiger_sniff", "tiger_walk", "tiger_trot", "tiger_run",
                "tiger_stalk", "tiger_pounce", "tiger_swipe", "tiger_heave",
                "tiger_tail", "tiger_roar", "tiger_land", "tiger_hurt_l",
                "tiger_hurt_r", "tiger_death", "dhole_idle", "dhole_sniff",
                "dhole_walk", "dhole_trot", "dhole_run", "dhole_stalk",
                "dhole_pounce", "dhole_rend", "dhole_land", "dhole_hurt_l",
                "dhole_hurt_r", "dhole_death", "horse_idle", "horse_graze",
                "horse_walk", "horse_trot", "horse_run", "horse_rear",
                "horse_kick", "horse_land", "horse_hurt_l", "horse_hurt_r",
                "horse_death", "donkey_idle", "donkey_graze", "donkey_walk",
                "donkey_trot", "donkey_run", "donkey_rear", "donkey_kick",
                "donkey_land", "donkey_hurt_l", "donkey_hurt_r", "donkey_death",
                "mule_idle", "mule_graze", "mule_walk", "mule_trot",
                "mule_run", "mule_rear", "mule_kick", "mule_land",
                "mule_hurt_l", "mule_hurt_r", "mule_death", "bear_idle",
                "bear_sniff", "bear_walk", "bear_trot", "bear_run",
                "bear_stalk", "bear_rend", "bear_swipe", "bear_slam",
                "bear_roar", "bear_land", "bear_hurt_l", "bear_hurt_r",
                "bear_death"), ids);
        // 已交付标记必须与打包资源一致：调度只请求已交付动作，未打包的动作不得标为已交付。
        for (PlayerAnimationAction action : PlayerAnimationAction.values()) {
            assertEquals(ids.contains(action.id()), action.delivered(), action.id());
        }
    }

    @Test
    void miningPreservesVanillaCrouchWithoutASeparateSneakResource() throws Exception {
        Pose[] base = Rig.zeroPose();
        base[BoneId.PELVIS.ordinal()] = new Pose(new Vec3(0, -2, 1), new Vec3(-8, 0, 0));
        base[BoneId.R_SHIN.ordinal()] = new Pose(Vec3.ZERO, new Vec3(-65, 0, 0));
        base[BoneId.L_SHIN.ordinal()] = new Pose(Vec3.ZERO, new Vec3(-45, 0, 0));
        AnimationPlayer player = new AnimationPlayer();
        player.scrub(resource("mine_main"), 0, 0.22f, false);
        Pose[] crouched = player.sample(base, 1, false, true);
        for (BoneId bone : BoneId.ALL) {
            if (AnimationEntry.Mask.LOWER.includes(bone)) {
                assertEquals(base[bone.ordinal()], crouched[bone.ordinal()], bone.key);
            }
        }
        assertNotEquals(base[BoneId.R_FOREARM.ordinal()], crouched[BoneId.R_FOREARM.ordinal()]);
        assertNotEquals(base[BoneId.R_SHIN.ordinal()], player.sample(base, 1, false)[BoneId.R_SHIN.ordinal()]);
    }

    @Test
    void supportStartedAfterToolStillOwnsTheLegsAndSurvivesToolExit() throws Exception {
        AnimationPlayer combined = new AnimationPlayer();
        combined.scrub(resource("mine_main"), 0, 0.22f, false);
        combined.play(resource("crouch_work"), 0.1, false);
        AnimationPlayer support = new AnimationPlayer();
        support.play(resource("crouch_work"), 0.1, false);
        for (double time : new double[]{0.4, 0.8, 1.5}) {
            Pose[] expected = support.sample(Rig.zeroPose(), time, false);
            Pose[] actual = combined.sample(Rig.zeroPose(), time, false);
            for (BoneId bone : BoneId.ALL) {
                if (AnimationEntry.Mask.LOWER.includes(bone)) {
                    assertEquals(expected[bone.ordinal()], actual[bone.ordinal()], bone.key);
                }
            }
        }
        combined.stop("mine_main", 1.5);
        assertEquals(support.sample(Rig.zeroPose(), 2, false)[BoneId.R_SHIN.ordinal()],
                combined.sample(Rig.zeroPose(), 2, false)[BoneId.R_SHIN.ordinal()]);
    }

    @Test
    void stanceBasesKeepTheirLegsUnderVanillaOverlays() throws Exception {
        // 架势底层（含静止的 stance_idle）上，原版攻击、挖掘只取上身，错步的腿不被拖回并步。
        for (String base : new String[]{"stance_idle", "stance_walk_left", "stance_run"}) {
            AnimationPlayer combined = new AnimationPlayer();
            combined.play(resource(base), 0, false);
            combined.scrub(resource("attack_main"), 0, 0.12f, false);
            AnimationPlayer alone = new AnimationPlayer();
            alone.play(resource(base), 0, false);
            Pose[] expected = alone.sample(Rig.zeroPose(), 0.5, false);
            Pose[] actual = combined.sample(Rig.zeroPose(), 0.5, false);
            for (BoneId bone : BoneId.ALL) {
                if (AnimationEntry.Mask.LOWER.includes(bone)) {
                    assertEquals(expected[bone.ordinal()], actual[bone.ordinal()], base + ":" + bone.key);
                }
            }
            assertNotEquals(expected[BoneId.R_FOREARM.ordinal()], actual[BoneId.R_FOREARM.ordinal()], base);
        }
    }

    @Test
    void stanceOverlaysOwnTheLegsOnlyOnTheStationaryStance() throws Exception {
        // 格挡与功法的腿锁在架势踝位：静止架势上整段生效；移动架势底层上只取上身。
        AnimationPlayer still = new AnimationPlayer();
        still.play(resource("stance_idle"), 0, false);
        still.play(resource("block_one_hand"), 0, false);
        AnimationPlayer blockAlone = new AnimationPlayer();
        blockAlone.play(resource("block_one_hand"), 0, false);
        assertEquals(blockAlone.sample(Rig.zeroPose(), 1.0, false)[BoneId.R_SHIN.ordinal()],
                still.sample(Rig.zeroPose(), 1.0, false)[BoneId.R_SHIN.ordinal()]);
        AnimationPlayer walking = new AnimationPlayer();
        walking.play(resource("stance_walk_forward"), 0, false);
        walking.play(resource("technique_charge"), 0, false);
        AnimationPlayer walkAlone = new AnimationPlayer();
        walkAlone.play(resource("stance_walk_forward"), 0, false);
        Pose[] expected = walkAlone.sample(Rig.zeroPose(), 0.3, false);
        Pose[] actual = walking.sample(Rig.zeroPose(), 0.3, false);
        for (BoneId bone : BoneId.ALL) {
            if (AnimationEntry.Mask.LOWER.includes(bone)) {
                assertEquals(expected[bone.ordinal()], actual[bone.ordinal()], bone.key);
            }
        }
        assertNotEquals(expected[BoneId.R_FOREARM.ordinal()], actual[BoneId.R_FOREARM.ordinal()]);
    }

    @Test
    void leapKeepsItsLegsUnderUpperBodyActionsWithoutJumpBelow() throws Exception {
        // 怪物跃步下层没有 jump：攻击（20）与蓄力（17，后起）叠上来只取上身，腿仍是跃步。
        for (String upper : new String[]{"attack_main", "technique_charge"}) {
            AnimationPlayer combined = new AnimationPlayer();
            combined.play(resource("technique_leap"), 0, false);
            if (upper.equals("attack_main")) {
                combined.scrub(resource(upper), 0.1, 0.12f, false);
            } else {
                combined.play(resource(upper), 0.1, false);
            }
            AnimationPlayer alone = new AnimationPlayer();
            alone.play(resource("technique_leap"), 0, false);
            Pose[] expected = alone.sample(Rig.zeroPose(), 0.3, false);
            Pose[] actual = combined.sample(Rig.zeroPose(), 0.3, false);
            for (BoneId bone : BoneId.ALL) {
                if (AnimationEntry.Mask.LOWER.includes(bone)) {
                    assertEquals(expected[bone.ordinal()], actual[bone.ordinal()], upper + ":" + bone.key);
                }
            }
            assertNotEquals(expected[BoneId.R_FOREARM.ordinal()], actual[BoneId.R_FOREARM.ordinal()], upper);
        }
    }


    @Test
    void doorBreakerOwnsTheWholeBodyOverStanceAndVanillaSwing() throws Exception {
        // 原版挥手与专属动画在实际命中帧重叠时，不得接管专属动画的任何骨。
        for (var entry : DOOR_HITS.entrySet()) {
            for (String suffix : new String[]{"", "_off"}) {
                assertDoorPriority(entry.getKey() + suffix, entry.getValue());
            }
        }
    }

    private static void assertDoorPriority(String id, double hit) throws Exception {
        // 同时覆盖架势腿部、动作起手、命中以及后续收势，不只检查某一段上身。
        AnimationPlayer combined = new AnimationPlayer();
        combined.play(resource("stance_idle"), 0, false /* leftHanded */);
        combined.play(resource(id), 0, false /* leftHanded */);
        combined.scrub(resource("attack_main"), hit - SWING_LEAD_SECONDS,
                SWING_PROGRESS, false /* leftHanded */);
        AnimationPlayer alone = new AnimationPlayer();
        alone.play(resource("stance_idle"), 0, false /* leftHanded */);
        alone.play(resource(id), 0, false /* leftHanded */);
        for (double time : new double[]{SWING_LEAD_SECONDS, hit, hit + SWING_LEAD_SECONDS}) {
            Pose[] expected = alone.sample(Rig.zeroPose(), time, false /* riding */);
            Pose[] actual = combined.sample(Rig.zeroPose(), time, false /* riding */);
            for (BoneId bone : BoneId.ALL) {
                assertPose(expected[bone.ordinal()], actual[bone.ordinal()], id + "@" + time + ":" + bone.key);
            }
        }
        AnimationPlayer stance = new AnimationPlayer();
        stance.play(resource("stance_idle"), 0, false /* leftHanded */);
        assertNotEquals(stance.sample(Rig.zeroPose(), hit, false /* riding */)[BoneId.R_SHIN.ordinal()],
                alone.sample(Rig.zeroPose(), hit, false /* riding */)[BoneId.R_SHIN.ordinal()], id);
    }

    @Test
    void leftHandedPlayersMirrorBothDoorVariantsAtImpact() throws Exception {
        // 主副手各自使用原资源，再由运行时交换骨与旋转方向；禁止用副手资源冒充镜像。
        for (var entry : DOOR_HITS.entrySet()) {
            for (String suffix : new String[]{"", "_off"}) {
                AnimationEntry clip = resource(entry.getKey() + suffix);
                AnimationPlayer right = new AnimationPlayer();
                AnimationPlayer left = new AnimationPlayer();
                right.play(clip, 0, false /* leftHanded */);
                left.play(clip, 0, true /* leftHanded */);
                Pose[] original = right.sample(Rig.zeroPose(), entry.getValue(), false /* riding */);
                Pose[] mirrored = left.sample(Rig.zeroPose(), entry.getValue(), false /* riding */);
                for (BoneId bone : BoneId.ALL) {
                    Pose pose = original[bone.ordinal()];
                    Vec3 position = pose.position();
                    Vec3 rotation = pose.rotation();
                    Pose expected = new Pose(new Vec3(-position.x(), position.y(), position.z()),
                            new Vec3(rotation.x(), -rotation.y(), -rotation.z()));
                    assertPose(expected, mirrored[bone.mirrored().ordinal()], clip.id() + ":" + bone.key);
                }
            }
        }
    }

    private static void assertPose(Pose expected, Pose actual, String label) {
        // 混合与镜像允许浮点舍入误差，不能放过某个旋转或位移分量。
        assertEquals(expected.rotation().x(), actual.rotation().x(), POSE_EPSILON, label);
        assertEquals(expected.rotation().y(), actual.rotation().y(), POSE_EPSILON, label);
        assertEquals(expected.rotation().z(), actual.rotation().z(), POSE_EPSILON, label);
        assertEquals(expected.position().x(), actual.position().x(), POSE_EPSILON, label);
        assertEquals(expected.position().y(), actual.position().y(), POSE_EPSILON, label);
        assertEquals(expected.position().z(), actual.position().z(), POSE_EPSILON, label);
    }

    @Test
    void doorBreakerGuardOwnsOnlyTheHoldingArm() throws Exception {
        // 持物手覆盖层（优先级 25）叠在双手式上：收臂到位后持物臂 6 根骨等于覆盖层末帧，其余骨照该式单独播放；
        // 左主手玩家两层一起镜像，覆盖臂落到另一侧。
        String[][] layers = {{"door_breaker_cleave", "door_breaker_guard"}, {"door_breaker_cleave_off", "door_breaker_guard_off"}};
        for (String[] layer : layers) {
            AnimationEntry.Mask guardMask = resource(layer[1]).mask();
            for (boolean leftHanded : new boolean[]{false, true}) {
                AnimationPlayer combined = new AnimationPlayer();
                combined.play(resource("stance_idle"), 0, leftHanded);
                combined.play(resource(layer[0]), 0, leftHanded);
                combined.play(resource(layer[1]), 0, leftHanded);
                AnimationPlayer alone = new AnimationPlayer();
                alone.play(resource("stance_idle"), 0, leftHanded);
                alone.play(resource(layer[0]), 0, leftHanded);
                AnimationPlayer guard = new AnimationPlayer();
                guard.play(resource(layer[1]), 0, leftHanded);
                for (double time : new double[]{0.5, 1.7, 3.0}) {
                    Pose[] technique = alone.sample(Rig.zeroPose(), time, false);
                    Pose[] held = guard.sample(Rig.zeroPose(), time, false);
                    Pose[] actual = combined.sample(Rig.zeroPose(), time, false);
                    for (BoneId bone : BoneId.ALL) {
                        BoneId source = leftHanded ? bone.mirrored() : bone;
                        Pose want = guardMask.includes(source) ? held[bone.ordinal()] : technique[bone.ordinal()];
                        assertPose(want, actual[bone.ordinal()], layer[1] + (leftHanded ? "[左主手]@" : "@") + time + ":" + bone.key);
                    }
                }
                BoneId forearm = BoneId.named((guardMask == AnimationEntry.Mask.L_ARM) != leftHanded ? "l_forearm" : "r_forearm");
                assertNotEquals(alone.sample(Rig.zeroPose(), 1.7, false)[forearm.ordinal()],
                        combined.sample(Rig.zeroPose(), 1.7, false)[forearm.ordinal()], layer[1]);
            }
        }
    }


    @Test
    void sneakBasesKeepTheirLegsUnderToolOverlays() throws Exception {
        // 潜行与骑乘是移动/支撑底层：叠加挖掘时腿与胯仍取底层资源，工具只接管上身。
        for (String base : new String[]{"sneak", "sneak_walk", "ride"}) {
            AnimationPlayer combined = new AnimationPlayer();
            combined.play(resource(base), 0, false);
            combined.scrub(resource("mine_main"), 0, 0.22f, false);
            AnimationPlayer alone = new AnimationPlayer();
            alone.play(resource(base), 0, false);
            for (double time : new double[]{0.3, 0.9, 1.4}) {
                Pose[] expected = alone.sample(Rig.zeroPose(), time, false);
                Pose[] actual = combined.sample(Rig.zeroPose(), time, false);
                for (BoneId bone : BoneId.ALL) {
                    if (AnimationEntry.Mask.LOWER.includes(bone)) {
                        assertEquals(expected[bone.ordinal()], actual[bone.ordinal()], base + ":" + bone.key);
                    }
                }
                assertNotEquals(expected[BoneId.R_FOREARM.ordinal()], actual[BoneId.R_FOREARM.ordinal()], base);
            }
        }
    }

    @Test
    void eatingLoopCrossesItsSeamForwardInsteadOfReplayingTheChew() throws Exception {
        // 已使用 15 → 16 tick 时进度从 0.75 秒回绕到 0.40 秒；插值中点必须落在 0.775 秒（接缝前），
        // 而不是倒放经过 0.60 秒的咬下姿势。
        AnimationPlayer wrapped = new AnimationPlayer();
        // 先等淡入完成，只比较回绕插值本身。
        wrapped.scrub(resource("eat"), 0, 0.75f / 0.80f, false);
        wrapped.scrub(resource("eat"), 0.95, 0.75f / 0.80f, false);
        wrapped.scrub(resource("eat"), 1.0, 0.40f / 0.80f, false);
        AnimationPlayer expected = new AnimationPlayer();
        expected.scrub(resource("eat"), 0, 0.775f / 0.80f, false);
        Pose actualHead = wrapped.sample(Rig.zeroPose(), 1.025, false)[BoneId.HEAD.ordinal()];
        Pose expectedHead = expected.sample(Rig.zeroPose(), 1, false)[BoneId.HEAD.ordinal()];
        assertEquals(expectedHead.rotation().x(), actualHead.rotation().x(), 0.05f);
        assertEquals(0.5f, wrapped.normalizedProgress("eat", 1.025), 0.0001f);
    }

    @Test
    void loopingScrubTakesTheShortestWayAcrossTheSeam() throws Exception {
        // 攀爬相位 0.95 → 0.05（爬过一格接缝）沿正向插值到 1.0，而不是倒放整个循环；反向下滑同理。
        AnimationPlayer forward = new AnimationPlayer();
        forward.scrub(resource("climb"), 0, 0.95f, false);
        forward.scrub(resource("climb"), 0.5, 0.95f, false);
        forward.scrub(resource("climb"), 1.0, 0.05f, false);
        AnimationPlayer expected = new AnimationPlayer();
        expected.scrub(resource("climb"), 0, 0.0f, false);
        assertEquals(expected.sample(Rig.zeroPose(), 1, false)[BoneId.R_FOREARM.ordinal()].rotation().x(),
                forward.sample(Rig.zeroPose(), 1.025, false)[BoneId.R_FOREARM.ordinal()].rotation().x(), 0.05f);
        assertEquals(0.05f, forward.normalizedProgress("climb", 1.025), 0.0001f);
        AnimationPlayer backward = new AnimationPlayer();
        backward.scrub(resource("climb"), 0, 0.05f, false);
        backward.scrub(resource("climb"), 0.5, 0.05f, false);
        backward.scrub(resource("climb"), 1.0, 0.95f, false);
        assertEquals(expected.sample(Rig.zeroPose(), 1, false)[BoneId.R_FOREARM.ordinal()].rotation().x(),
                backward.sample(Rig.zeroPose(), 1.025, false)[BoneId.R_FOREARM.ordinal()].rotation().x(), 0.05f);
    }

    @Test
    void climbingKeepsTheOtherHandOnTheLadderDuringAnAttack() throws Exception {
        // 攀爬中攻击只接管右臂：左臂、躯干和双腿仍取攀爬资源。
        AnimationPlayer combined = new AnimationPlayer();
        combined.scrub(resource("climb"), 0, 0.3f, false);
        combined.scrub(resource("attack_main"), 0, 0.3f, false);
        AnimationPlayer alone = new AnimationPlayer();
        alone.scrub(resource("climb"), 0, 0.3f, false);
        Pose[] expected = alone.sample(Rig.zeroPose(), 1, false);
        Pose[] actual = combined.sample(Rig.zeroPose(), 1, false);
        for (BoneId bone : BoneId.ALL) {
            if (!AnimationEntry.Mask.R_ARM.includes(bone)) {
                assertEquals(expected[bone.ordinal()], actual[bone.ordinal()], bone.key);
            }
        }
        assertNotEquals(expected[BoneId.R_FOREARM.ordinal()], actual[BoneId.R_FOREARM.ordinal()]);
    }

    @Test
    void herbKnifeCutDropsOnlyTheTorsoInTheFirstPersonBody() throws Exception {
        // 全身第一人称不取切药的胯腰胸头：躯干等于底层，手臂和腿照第三人称，两个挂点的相对位置不变；开刃两种取样一样。
        AnimationEntry cut = resource("herb_knife_cut");
        AnimationEntry draw = resource("herb_knife_draw");
        assertFalse(cut.firstPersonTorso());
        assertTrue(draw.firstPersonTorso());
        Pose[] base = Rig.zeroPose();
        Skeleton skeleton = DeliveredRigTest.skeleton(false /* slim */);
        AnimationPlayer cutting = new AnimationPlayer();
        cutting.play(cut, 0, false /* leftHanded */);
        for (double time : HERB_KNIFE_CUT_MOMENTS) {
            Pose[] world = cutting.sample(base, time, false /* firstPerson */);
            Pose[] body = cutting.sampleFirstPersonBody(base, time, false /* crouching */);
            assertNotEquals(base[BoneId.CHEST.ordinal()], world[BoneId.CHEST.ordinal()]);
            for (BoneId bone : BoneId.values()) {
                Pose expected = world[bone.ordinal()];
                if (TORSO.contains(bone)) {
                    expected = base[bone.ordinal()];
                }
                assertEquals(expected, body[bone.ordinal()], bone + " @ " + time);
            }
            Matrix4f worldItems = itemsRelative(skeleton, world);
            Matrix4f bodyItems = itemsRelative(skeleton, body);
            assertTrue(worldItems.equals(bodyItems, POSE_EPSILON), "挂点相对位置 @ " + time);
        }
        AnimationPlayer drawing = new AnimationPlayer();
        drawing.play(draw, 0, false /* leftHanded */);
        assertArrayEquals(drawing.sample(base, 0.3, false /* firstPerson */),
                drawing.sampleFirstPersonBody(base, 0.3, false /* crouching */));
    }

    @Test
    void firstPersonBodyKeepsTheRootUnderTheCameraButKeepsItsRise() throws Exception {
        // 踏阶前移 0.56 格、升半格：全身第一人称里胯往前的位移取底层（身体留在镜头后方，不埋进胸口），
        // 左右、竖直照旧；别的骨和第三人称取样都不变。
        AnimationEntry step = resource("step_up");
        Pose[] base = Rig.zeroPose();
        AnimationPlayer stepping = new AnimationPlayer();
        stepping.play(step, 0, false /* leftHanded */);
        // 1.4 s：人站在台阶上，胯前移 9 像素、升 7.5 像素。
        double onTop = 1.4;
        Pose[] world = stepping.sample(base, onTop, false /* firstPerson */);
        Pose[] body = stepping.sampleFirstPersonBody(base, onTop, false /* crouching */);
        Pose worldPelvis = world[BoneId.PELVIS.ordinal()];
        Pose bodyPelvis = body[BoneId.PELVIS.ordinal()];
        assertTrue(worldPelvis.position().z() < -6, "第三人称胯前移: " + worldPelvis.position());
        assertTrue(worldPelvis.position().y() > 4, "第三人称胯升高: " + worldPelvis.position());
        assertEquals(worldPelvis.position().x(), bodyPelvis.position().x(), 1e-6f);
        assertEquals(base[BoneId.PELVIS.ordinal()].position().z(), bodyPelvis.position().z(), 1e-6f);
        assertEquals(worldPelvis.position().y(), bodyPelvis.position().y(), 1e-6f);
        assertEquals(worldPelvis.rotation(), bodyPelvis.rotation());
        for (BoneId bone : BoneId.values()) {
            if (bone != BoneId.PELVIS && bone != BoneId.ROOT) {
                assertEquals(world[bone.ordinal()], body[bone.ordinal()], bone.key);
            }
        }
        AnimationPlayer again = new AnimationPlayer();
        again.play(step, 0, false /* leftHanded */);
        assertArrayEquals(world, again.sample(base, onTop, false /* firstPerson */));
        // 往后坐胯（行者弓击后仰那一帧）不抵：第一人称和第三人称一样。
        AnimationPlayer bow = new AnimationPlayer();
        bow.play(resource("wayfarer_bow_strike"), 0, false /* leftHanded */);
        Pose[] bowWorld = bow.sample(base, 2.0833, false /* firstPerson */);
        assertTrue(bowWorld[BoneId.PELVIS.ordinal()].position().z() > 6, "弓击胯后移: " + bowWorld[BoneId.PELVIS.ordinal()]);
        assertArrayEquals(bowWorld, bow.sampleFirstPersonBody(base, 2.0833, false /* crouching */));
    }

    private static Matrix4f itemsRelative(Skeleton skeleton, Pose[] pose) {
        // 副手挂点在主手挂点坐标系里的变换：两只手都挂在胸下面，躯干怎么转都不该变。
        Matrix4f[] matrices = Rig.matrices(skeleton, pose);
        Matrix4f main = new Matrix4f(matrices[BoneId.R_ITEM.ordinal()]);
        return main.invert().mul(matrices[BoneId.L_ITEM.ordinal()]);
    }

    private static AnimationEntry resource(String id) throws Exception {
        // 直接读取打包资源，避免合成夹具掩盖实际 mask、循环和优先级问题。
        JsonObject index = JsonParser.parseString(Files.readString(INDEX)).getAsJsonObject();
        for (var element : index.getAsJsonArray("animations")) {
            JsonObject raw = element.getAsJsonObject();
            if (id.equals(raw.get("id").getAsString())) {
                JsonObject document = JsonParser.parseString(Files.readString(
                        INDEX.getParent().resolve(raw.get("file").getAsString()))).getAsJsonObject();
                AnimationClip clip = AnimationClip.parse(document, KEY_PREFIX + id,
                        error -> { throw new AssertionError(error); });
                return AnimationEntry.parse(raw, clip);
            }
        }
        throw new AssertionError("缺少动作: " + id);
    }
}
