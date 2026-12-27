"""四足门禁的反例：每种毛病造一段剪辑，对应的那道门必须拦下；干净的同类剪辑必须放行。"""
from __future__ import annotations

import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

from animation_analysis import AnimationSampler, SkeletonModel, load_json, sample_times  # noqa: E402
import analyze_quadruped as gates  # noqa: E402

MODEL = Path(__file__).resolve().parents[1] / "models/quadruped/ravager.bbmodel"


def clip(bones: dict, length: float = 1.0, loop=False) -> AnimationSampler:
    """bones: {骨: {通道: {时刻: [x, y, z]}}}。"""
    tracks = {bone: {channel: {f"{time:.4f}": list(value) for time, value in frames.items()}
                     for channel, frames in channels.items()} for bone, channels in bones.items()}
    document = {"format_version": "1.8.0",
                "animations": {"animation.test.case": {"animation_length": length, "loop": loop, "bones": tracks}}}
    return AnimationSampler(SkeletonModel(load_json(MODEL)), document, "animation.test.case")


def held(value) -> dict:
    return {0.0: value, 1.0: value}


def ramp(start, end) -> dict:
    return {0.0: start, 1.0: end}


def bodies(sampler):
    times = sample_times(sampler, gates.HZ)
    return [gates.Body(sampler, time) for time in times], times


def ground(sampler, airborne=()):
    frames, times = bodies(sampler)
    return gates.ground_and_balance_gates(sampler, frames, times, list(airborne))


def angles(sampler):
    frames, times = bodies(sampler)
    return gates.angle_gates(sampler, frames, times)


def clipping(sampler):
    frames, times = bodies(sampler)
    rest = gates.Body(clip({}), 0.0)
    return gates.clipping_gates(sampler, frames, times, rest)


# 干净的对照：颈、头左右摆。原版劫掠兽的头挂在前腿正前方，低头会绕颈根往后压进前腿（那是真穿模），对照不用低头。
# 颈也不左右摆：颈根两侧本来就压着前腿顶端 1 px，摆 8° 就穿进去 2 px（原版劫掠兽的颈从不转）。
CLEAN = {"head": {"rotation": {0.0: [0, 0, 0], 0.5: [0, 4, 0], 1.0: [0, 0, 0]}},
         "jaw": {"rotation": {0.0: [0, 0, 0], 0.5: [5, 0, 0], 1.0: [0, 0, 0]}}}


class QuadrupedGateTest(unittest.TestCase):
    def test_clean_clip_passes_ground_angles_and_clipping(self):
        sampler = clip(CLEAN)
        self.assertTrue(ground(sampler)["pass"], ground(sampler)["failures"])
        self.assertTrue(angles(sampler)["pass"], angles(sampler)["failures"])
        self.assertTrue(clipping(sampler)["pass"], clipping(sampler)["failures"])

    def test_floating_hoof_is_caught(self):
        result = ground(clip({"l_fore_foot": {"position": held([0, 1, 0])}}))
        self.assertFalse(result["pass"])
        self.assertIn("l_fore_foot", result["hovering_px"])

    def test_sliding_hoof_is_caught(self):
        result = ground(clip({"root": {"position": ramp([0, 0, 0], [0, 0, 4])}}))
        self.assertFalse(result["pass"])
        self.assertTrue(any(value > gates.MAX_HOOF_SLIP_PX for value in result["max_slip_px"].values()))

    def test_hoof_through_ground_is_caught(self):
        result = ground(clip({"root": {"position": held([0, -2, 0])}}))
        self.assertFalse(result["pass"])
        self.assertGreater(result["max_penetration_px"], gates.MAX_PENETRATION_PX)

    def test_whole_body_off_ground_needs_an_airborne_window(self):
        jump = clip({"root": {"position": {0.0: [0, 0, 0], 0.4: [0, 0, 0], 0.5: [0, 8, 0], 0.6: [0, 0, 0],
                                           1.0: [0, 0, 0]}}})
        self.assertGreater(ground(jump)["unsupported_frames"], 0)
        self.assertFalse(ground(jump)["pass"])
        self.assertEqual(0, ground(jump, [(0.4, 0.6)])["unsupported_frames"])

    def test_center_of_mass_off_the_support_is_caught(self):
        # 两条后腿抬起向后甩：只剩前蹄着地，重心在前蹄后面。
        lifted = {"l_hind_upper": {"rotation": held([70, 0, 0])}, "r_hind_upper": {"rotation": held([70, 0, 0])}}
        result = ground(clip(lifted))
        self.assertFalse(result["pass"])
        self.assertGreater(result["max_balance_outside_px"], gates.BALANCE_MARGIN_PX)
        self.assertEqual({}, result["hovering_px"])

    def test_unbalanced_window_only_excuses_its_own_span(self):
        lifted = {"l_hind_upper": {"rotation": {0.0: [0, 0, 0], 0.4: [0, 0, 0], 0.5: [70, 0, 0], 0.6: [70, 0, 0],
                                                0.7: [0, 0, 0], 1.0: [0, 0, 0]}},
                  "r_hind_upper": {"rotation": {0.0: [0, 0, 0], 0.4: [0, 0, 0], 0.5: [70, 0, 0], 0.6: [70, 0, 0],
                                                0.7: [0, 0, 0], 1.0: [0, 0, 0]}}}
        sampler = clip(lifted)
        frames, times = bodies(sampler)
        self.assertFalse(gates.ground_and_balance_gates(sampler, frames, times, [])["pass"])
        covered = gates.ground_and_balance_gates(sampler, frames, times, [], [(0.4, 0.7)])
        self.assertEqual(0.0, covered["max_balance_outside_px"])
        short = gates.ground_and_balance_gates(sampler, frames, times, [], [(0.4, 0.55)])
        self.assertGreater(short["max_balance_outside_px"], gates.BALANCE_MARGIN_PX)
        with self.assertRaises(SystemExit):
            gates._unbalanced({"unbalanced_windows": [[0.1, 0.5]]})

    def test_burst_window_is_one_short_span(self):
        gates._check_bursts({"burst_windows": [[0.4, 0.48]]})
        for bad in ([[0.4, 0.6]], [[0.1, 0.15], [0.4, 0.45]]):
            with self.assertRaises(SystemExit):
                gates._check_bursts({"burst_windows": bad})

    def test_knee_bends_only_its_own_way(self):
        # 同样 30° 的前腿膝弯：让蹄往前去的那个方向必须被拦，往后去的放行。
        results = {}
        for sign in (1, -1):
            sampler = clip({"l_fore_lower": {"rotation": held([30 * sign, 0, 0])}})
            frame = gates.Body(sampler, 0.5)
            forward = frame.pivots["l_fore_foot"][2] < frame.pivots["l_fore_lower"][2]
            results[forward] = angles(sampler)
        self.assertEqual({True, False}, set(results))
        self.assertFalse(results[True]["pass"])
        self.assertTrue(any("反折" in failure for failure in results[True]["failures"]))
        self.assertTrue(results[False]["pass"], results[False]["failures"])

    def test_hind_hock_bends_forward_not_backward(self):
        results = {}
        for sign in (1, -1):
            sampler = clip({"r_hind_lower": {"rotation": held([30 * sign, 0, 0])}})
            frame = gates.Body(sampler, 0.5)
            forward = frame.pivots["r_hind_foot"][2] < frame.pivots["r_hind_lower"][2]
            results[forward] = angles(sampler)
        self.assertTrue(results[True]["pass"], results[True]["failures"])
        self.assertFalse(results[False]["pass"])

    def test_fetlock_may_extend_under_load_but_not_fold_forward(self):
        # 球节往前背屈 20° 放行（负重常态），45° 拦。
        for degrees, passes in ((20, True), (45, False)):
            outcome = {}
            for sign in (1, -1):
                sampler = clip({"l_fore_foot": {"rotation": held([degrees * sign, 0, 0])}})
                frame = gates.Body(sampler, 0.5)
                forward = frame.sole("l_fore_foot")[2] < gates.Body(clip({}), 0.0).sole("l_fore_foot")[2]
                outcome[forward] = angles(sampler)
            self.assertEqual(passes, outcome[True]["pass"], outcome[True]["failures"])

    def test_joint_angle_limit(self):
        self.assertFalse(angles(clip({"neck": {"rotation": held([70, 0, 0])}}))["pass"])

    def test_parts_through_each_other_are_caught(self):
        # 头往下压进前腿。
        result = clipping(clip({"neck": {"rotation": held([48, 0, 0])}, "head": {"rotation": held([58, 0, 0])}}))
        self.assertFalse(result["pass"])

    def test_moving_ground_accepts_hooves_that_travel_with_it(self):
        # 四蹄跟着地面匀速后退 4 px/s：声明了步速就不算滑；步速写错一倍、或蹄子原地不动，都拦。
        sampler = clip({"root": {"position": ramp([0, 0, 0], [0, 0, 4])}})
        frames, times = bodies(sampler)
        check = lambda speed, s=sampler, f=frames: gates.ground_and_balance_gates(s, f, times, [], (), speed)
        self.assertLess(max(check(4.0)["max_slip_px"].values()), 0.05)
        self.assertGreater(max(check(8.0)["max_slip_px"].values()), gates.MAX_HOOF_SLIP_PX)
        still = clip(CLEAN)
        self.assertGreater(max(check(4.0, still, bodies(still)[0])["max_slip_px"].values()), gates.MAX_HOOF_SLIP_PX)

    def test_ground_speed_is_only_for_loops(self):
        for speed in (4, -1):
            with self.assertRaises(SystemExit):
                gates._ground_speed(clip(CLEAN), {"ground_speed_px_s": speed})
        self.assertEqual(0, gates._ground_speed(clip(CLEAN), {}))

    def test_paws_may_extend_further_than_hooves(self):
        # 同一个踝背屈：45° 爪可以、蹄不行；60° 都不行。
        for degrees, paws_pass in ((45, True), (60, False)):
            results = []
            for sign in (1, -1):
                sampler = clip({"l_fore_foot": {"rotation": held([sign * degrees, 0, 0])}})
                frames, times = bodies(sampler)
                results.append([gates.angle_gates(sampler, frames, times, paws) for paws in (False, True)])
            # 两个方向里有一个是背屈，另一个是本来的方向。
            hoof, paw = max(results, key=lambda pair: pair[0]["max_reverse_bend_deg"]["l_fore_foot"])
            self.assertFalse(hoof["pass"])
            self.assertEqual(paws_pass, paw["pass"], paw["failures"])

    def test_fall_window_is_short_and_only_for_held_clips(self):
        held_clip = clip(CLEAN, loop="hold_on_last_frame")
        self.assertIsNone(gates._fall(held_clip, {}))
        self.assertEqual((0.1, 0.8), gates._fall(held_clip, {"fall_window": [0.1, 0.8]}))
        for sampler, window in ((clip(CLEAN), [0.1, 0.8]), (held_clip, [0.1, 0.95]), (held_clip, [0.4, 1.0])):
            with self.assertRaises(SystemExit):
                gates._fall(sampler, {"fall_window": window})

    def test_lying_body_must_rest_on_the_ground_without_sinking(self):
        def lying(bones):
            frames, times = bodies(clip(bones, loop="hold_on_last_frame"))
            return gates.lying_gates(frames, times, (0.1, 0.6))

        # 还站着就算躺稳了：躯干没贴地。整个身子沉下去：穿地。
        standing = lying(CLEAN)
        self.assertTrue(any("没贴地" in failure for failure in standing["failures"]))
        self.assertFalse(any("穿地" in failure for failure in standing["failures"]))
        sunk = lying({"root": {"position": ramp([0, 0, 0], [0, -4, 0])}})
        self.assertTrue(any("穿地" in failure for failure in sunk["failures"]))
        # 不写窗口的剪辑不查这一项。
        frames, times = bodies(clip(CLEAN))
        self.assertTrue(gates.lying_gates(frames, times, None)["pass"])

    def test_lying_window_starts_at_zero_and_loops_lie_throughout(self):
        self.assertIsNone(gates._lying(clip(CLEAN), {}))
        self.assertEqual((0.0, 0.6), gates._lying(clip(CLEAN), {"lying_window": [0, 0.6]}))
        self.assertEqual((0.0, 1.0), gates._lying(clip(CLEAN, loop=True), {"lying_window": [0, 1.0]}))
        held_clip = clip(CLEAN, loop="hold_on_last_frame")
        for sampler, entry in ((clip(CLEAN), {"lying_window": [0.1, 0.6]}), (clip(CLEAN), {"lying_window": [0, 1.2]}),
                               (clip(CLEAN, loop=True), {"lying_window": [0, 0.6]}),
                               (held_clip, {"lying_window": [0, 0.6]}),
                               (clip(CLEAN), {"lying_window": [0, 0.6], "fall_window": [0.1, 0.8]})):
            with self.assertRaises(SystemExit):
                gates._lying(sampler, entry)

    def test_lying_window_only_checks_its_own_span(self):
        # 前半段身子沉到胸口贴地，后半段站着：窗口盖到站起来以后就该报「没贴地」。
        frames, times = bodies(clip(CLEAN))
        standing = gates.lying_gates(frames, times, None, (0.0, 0.5))
        self.assertTrue(any("没贴地" in failure for failure in standing["failures"]))
        low = min(p[1] for bone in ("chest", "hips") for box in frames[0].boxes[bone] for p in frames[0].corners(box))
        rising = {"root": {"position": {0.0: [0, -low, 0], 0.5: [0, -low, 0], 0.6: [0, 0, 0], 1.0: [0, 0, 0]}}}
        frames, times = bodies(clip(rising))
        resting = lambda end: [f for f in gates.lying_gates(frames, times, None, (0.0, end))["failures"] if "没贴地" in f]
        self.assertEqual([], resting(0.5))
        self.assertTrue(resting(1.0))

    def test_rolling_over_is_excused_only_inside_unbalanced_windows(self):
        # 身子侧倾悬着，重心不在贴地面里；豁免窗口盖住就不算，盖不全照样报。
        tilted = {"root": {"rotation": held([0, 0, 40])}}
        frames, times = bodies(clip(tilted))
        outside = lambda windows: gates.lying_gates(frames, times, None, (0.0, 0.5), windows)["max_balance_outside_px"]
        self.assertGreater(outside([]), gates.BALANCE_MARGIN_PX)
        self.assertGreater(outside([(0.0, 0.3)]), gates.BALANCE_MARGIN_PX)
        self.assertEqual(0.0, outside([(0.0, 0.5)]))

    def test_real_death_clip_rests_and_is_caught_when_lifted(self):
        root = Path(__file__).resolve().parents[1]
        model = SkeletonModel(load_json(root / "models/quadruped/mountain_wolf.bbmodel"))
        document = load_json(root / "src/main/resources/assets/kizuna_players_animation/animations"
                             / "mountain_wolf_death.animation.json")
        name = next(iter(document["animations"]))
        frames, times = bodies(AnimationSampler(model, document, name))
        self.assertTrue(gates.lying_gates(frames, times, (0.52, 1.2))["pass"])
        root_track = document["animations"][name]["bones"].setdefault("root", {})
        self.assertIn("position", root_track)
        root_track["position"] = {time: [v[0], v[1] + 2, v[2]] for time, v in root_track["position"].items()}
        frames, times = bodies(AnimationSampler(model, document, name))
        self.assertFalse(gates.lying_gates(frames, times, (0.52, 1.2))["pass"])


HORSE = Path(__file__).resolve().parents[1] / "models/quadruped/zaohong.bbmodel"


def horse(bones: dict, loop=False) -> AnimationSampler:
    sampler = clip(bones, loop=loop)
    return AnimationSampler(SkeletonModel(load_json(HORSE)), {"animations": {"animation.test.case": sampler.animation}},
                            "animation.test.case")


class HoofedGateTest(unittest.TestCase):
    """四节腿（肘、腕、球节；膝、飞节、球节）：蹄骨着地，弯折方向另列。"""

    def test_standing_horse_passes_on_its_hooves(self):
        still = horse(CLEAN)
        result = ground(still)
        self.assertTrue(result["pass"], result["failures"])
        self.assertEqual({f"{side}_{leg}_hoof" for side in "lr" for leg in ("fore", "hind")}, set(result["max_slip_px"]))
        self.assertTrue(angles(still)["pass"], angles(still)["failures"])

    def test_hoof_faults_are_caught_on_the_hoof_bone(self):
        # 管骨不动、只有蹄骨离地或打滑，也要拦在蹄骨上。
        self.assertIn("l_fore_hoof", ground(horse({"l_fore_hoof": {"position": held([0, 1, 0])}}))["hovering_px"])
        slid = ground(horse({"r_hind_hoof": {"position": ramp([0, 0, 0], [0, 0, 3])}}))
        self.assertGreater(slid["max_slip_px"]["r_hind_hoof"], gates.MAX_HOOF_SLIP_PX)
        self.assertGreater(ground(horse({"root": {"position": held([0, -2, 0])}}))["max_penetration_px"],
                           gates.MAX_PENETRATION_PX)

    def test_each_joint_bends_only_its_own_way(self):
        # 四个不许反折的关节：同样 70° 一正一反，恰好放行往本来方向的那个。
        for bone, end, forward_ok in (("l_fore_lower", "l_fore_foot", True), ("l_fore_foot", "l_fore_hoof", False),
                                      ("l_hind_lower", "l_hind_foot", False), ("l_hind_foot", "l_hind_hoof", True)):
            results = {}
            for sign in (1, -1):
                sampler = horse({bone: {"rotation": held([70 * sign, 0, 0])}})
                frame, rest = gates.Body(sampler, 0.5), gates.Body(horse({}), 0.0)
                results[frame.pivots[end][2] < rest.pivots[end][2]] = angles(sampler)
            self.assertEqual({True, False}, set(results), bone)
            self.assertTrue(results[forward_ok]["pass"], (bone, results[forward_ok]["failures"]))
            self.assertTrue(any(f"{bone} 反折" in failure for failure in results[not forward_ok]["failures"]), bone)

    def test_fetlock_extends_under_load_up_to_a_limit(self):
        rest = gates.Body(horse({}), 0.0).sole("l_fore_hoof")[2]
        for degrees, passes in ((25, True), (60, False)):
            outcome = {}
            for sign in (1, -1):
                sampler = horse({"l_fore_hoof": {"rotation": held([degrees * sign, 0, 0])}})
                outcome[gates.Body(sampler, 0.5).sole("l_fore_hoof")[2] < rest] = angles(sampler)
            self.assertEqual(passes, outcome[True]["pass"], outcome[True]["failures"])

    def test_elbow_may_slide_along_the_barrel_but_cannon_may_not_enter_it(self):
        self.assertTrue(gates._socket("l_fore_lower", "hips", True))
        self.assertFalse(gates._socket("l_fore_lower", "hips"))
        self.assertFalse(gates._socket("l_fore_foot", "hips", True))
        # 后腿整条往上提进肚子：管骨、蹄穿进躯干，照拦。
        lifted = clipping(horse({"l_hind_lower": {"position": held([0, 9, -5])}}))
        self.assertTrue(any("hoof" in failure or "foot" in failure for failure in lifted["failures"]), lifted["failures"])

    def test_empty_hoof_bone_keeps_the_foot_on_the_ground(self):
        self.assertEqual("l_fore_foot", gates.ground_bone({"l_fore_foot": [1]}, "l_fore"))
        self.assertEqual("l_fore_hoof", gates.ground_bone({"l_fore_foot": [1], "l_fore_hoof": [1]}, "l_fore"))

    def test_fast_depth_matches_the_plain_overlap(self):
        # 提前收手的求交和原来的逐轴求交同值。
        from analyze_animation import _obb_overlap
        bodies_ = [gates.Body(horse({"neck": {"rotation": held([30, 10, 0])}}), 0.5)]
        boxes = [box for name in ("chest", "neck", "neck_b", "l_fore_upper", "jaw") for box in bodies_[0].boxes[name]]
        for index, first in enumerate(boxes):
            for second in boxes[index + 1:]:
                self.assertAlmostEqual(_obb_overlap(first, second), gates._deeper(first, second, 0.0), places=9)

    def test_shared_clips_are_checked_on_every_rig_that_plays_them(self):
        # 白额虎王放虎的剪辑：虎的每一段都要再按它的骨架查一遍；没人借的、指定了 --model 的只查一副。
        shared = {"tiger": ["white_brow_tiger"]}
        self.assertEqual(["tiger", "white_brow_tiger"], gates.rigs_for({"rig_model": "tiger"}, shared))
        self.assertEqual(["leopard"], gates.rigs_for({"rig_model": "leopard"}, shared))
        self.assertEqual(["ravager"], gates.rigs_for({}, shared))
        root = Path(__file__).resolve().parents[1] / "models/quadruped"
        for owner, others in load_json(root / "shared_rigs.json").items():
            for name in (owner, *others):
                self.assertTrue((root / f"{name}.bbmodel").is_file(), name)


if __name__ == "__main__":
    unittest.main()
