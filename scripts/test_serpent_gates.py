"""蛇门禁的反例：每种毛病造一段剪辑，对应的门必须拦下；干净的必须放行。"""
from __future__ import annotations

import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import analyze_serpent as gates  # noqa: E402
from animation_analysis import SkeletonModel, load_json  # noqa: E402

gates.HZ = 20  # 反例都是匀速的，20 帧每秒足够，省时间
MODEL = SkeletonModel(load_json(gates.ROOT / "models/serpent/viper.bbmodel"))


def failures(bones: dict, entry: dict, loop=False, length: float = 1.0) -> str:
    tracks = {bone: {channel: {f"{t:g}": list(v) for t, v in keys.items()} for channel, keys in channels.items()}
              for bone, channels in bones.items()}
    document = {"animations": {"animation.test.case": {"animation_length": length, "loop": loop, "bones": tracks}}}
    return "\n".join(gates.analyze(MODEL, document, entry))


def slide(axis: int, amount: float) -> dict:
    end = [0.0, 0.0, 0.0]
    end[axis] = amount
    return {"root": {"position": {0: (0, 0, 0), 1: end}}}


class SerpentGateTest(unittest.TestCase):
    def test_clean_clips_pass(self):
        nod = {"head": {"rotation": {0: (0, 0, 0), .5: (10, 0, 0), 1: (0, 0, 0)}}}
        self.assertEqual("", failures(nod, {"grounded": True}))
        self.assertEqual("", failures({}, {"ground_speed_px_s": 9}, loop=True))

    def test_below_ground(self):
        self.assertIn("扎进地里", failures(slide(1, -2), {"grounded": True}))

    def test_floating_body(self):
        self.assertIn("贴地", failures(slide(1, 2), {"grounded": True}))

    def test_sweeping_sideways(self):
        self.assertIn("横着扫", failures(slide(0, 6), {"ground_speed_px_s": 9}))
        self.assertIn("横着扫", failures({"s08": {"rotation": {0: (0, 0, 0), 1: (0, 60, 0)}}}, {"ground_speed_px_s": 9}))

    def test_folded_spine(self):
        self.assertIn("折了", failures({"s10": {"rotation": {0: (0, 0, 0), 1: (0, 100, 0)}}}, {}))

    def test_too_fast(self):
        self.assertIn("转得太快", failures({"head": {"rotation": {0: (0, 0, 0), .05: (0, 80, 0), 1: (0, 80, 0)}}}, {}) +
                      failures({"head": {"rotation": {0: (0, 0, 0), .05: (0, 84, 0), 1: (0, 84, 0)}}}, {}, length=.9))

    def test_broken_seam(self):
        self.assertIn("循环接缝", failures(slide(1, 3), {}, loop=True))


if __name__ == "__main__":
    unittest.main()
