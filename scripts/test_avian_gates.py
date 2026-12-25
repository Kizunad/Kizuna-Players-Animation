"""飞禽门禁的反例：每种毛病造一段剪辑，对应的门必须拦下；干净的必须放行。"""
from __future__ import annotations

import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import analyze_avian as gates  # noqa: E402
from animation_analysis import SkeletonModel, load_json  # noqa: E402

gates.HZ = 20  # 反例都是匀速的，20 帧每秒足够，省时间
MODEL = SkeletonModel(load_json(gates.ROOT / "models/avian/eagle.bbmodel"))


def failures(bones: dict, entry: dict, loop=False, length: float = 1.0) -> str:
    tracks = {bone: {channel: {f"{t:g}": list(v) for t, v in keys.items()} for channel, keys in channels.items()}
              for bone, channels in bones.items()}
    document = {"animations": {"animation.test.case": {"animation_length": length, "loop": loop, "bones": tracks}}}
    return "\n".join(gates.analyze(MODEL, document, entry))


def slide(axis: int, amount: float) -> dict:
    end = [0.0, 0.0, 0.0]
    end[axis] = amount
    return {"root": {"position": {0: (0, 0, 0), 1: end}}}


class AvianGateTest(unittest.TestCase):
    def test_clean_clip_passes(self):
        nod = {"head": {"rotation": {0: (0, 0, 0), .5: (10, 0, 0), 1: (0, 0, 0)}}}
        self.assertEqual("", failures(nod, {"grounded": True}))

    def test_floating_feet(self):
        self.assertIn("两爪都离地", failures(slide(1, 2), {"grounded": True}))

    def test_feet_below_ground(self):
        self.assertIn("爪穿地", failures(slide(1, -1), {"grounded": True}))

    def test_sliding_feet(self):
        self.assertIn("滑了", failures(slide(2, 3), {"grounded": True}))
        self.assertIn("滑了", failures({}, {"ground_speed_px_s": 5}, loop=True))

    def test_wing_through_ground(self):
        self.assertIn("扎进地里", failures({"l_wing_arm": {"rotation": {0: (0, 0, 0), 1: (0, 0, -75)}}}, {"grounded": True}))

    def test_flight_ignores_ground(self):
        self.assertEqual("", failures(slide(1, -3), {}))
        self.assertEqual("", failures({"root": {"position": {0: (0, 0, 0), .5: (0, 0, 0), 1: (0, 9, 0)}}}, {"grounded_until": .5}))

    def test_backward_knee(self):
        self.assertIn("反折", failures({"l_leg_lower": {"rotation": {0: (0, 0, 0), 1: (30, 0, 0)}}}, {}))

    def test_too_fast(self):
        self.assertIn("转得太快", failures({"head": {"rotation": {0: (0, 0, 0), .05: (0, 120, 0), 1: (0, 120, 0)}}}, {}))

    def test_broken_seam(self):
        self.assertIn("循环接缝", failures(slide(1, 3), {}, loop=True))


if __name__ == "__main__":
    unittest.main()
