"""四足门禁的反例：每种毛病造一段剪辑，对应的那道门必须拦下；干净的同类剪辑必须放行。"""
from __future__ import annotations

import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

from animation_analysis import AnimationSampler, SkeletonModel, load_json, sample_times  # noqa: E402
import analyze_quadruped as gates  # noqa: E402

MODEL = Path(__file__).resolve().parents[1] / "models/quadruped/ravager.bbmodel"


def clip(bones: dict, length: float = 1.0) -> AnimationSampler:
    """bones: {骨: {通道: {时刻: [x, y, z]}}}。"""
    tracks = {bone: {channel: {f"{time:.4f}": list(value) for time, value in frames.items()}
                     for channel, frames in channels.items()} for bone, channels in bones.items()}
    document = {"format_version": "1.8.0",
                "animations": {"animation.test.case": {"animation_length": length, "bones": tracks}}}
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


if __name__ == "__main__":
    unittest.main()
