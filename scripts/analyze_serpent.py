#!/usr/bin/env python3
"""蛇剪辑（索引 rig=serpent）的门禁。骨架在 models/serpent/<rig_model>.bbmodel。

- 地面：索引写 grounded 或 ground_speed_px_s 的，方块不许扎进地里，后半截（s08 往后）至少一半的节贴着地。
- 游走（ground_speed_px_s）：每一节只许顺着自己的方向滑，横着扫的速度有上限。
- 关节：相邻两节的折角、每根骨的角速度有上限。
- 循环：首尾位置和速度接得上。
不带参数查索引里全部蛇条目；给动画 ID 就只查那几段。
"""
from __future__ import annotations

import math
import sys
from pathlib import Path
from typing import Any

sys.path.insert(0, str(Path(__file__).resolve().parent))

from analyze_animation import cycle_gates  # noqa: E402
from analyze_avian import corners  # noqa: E402
from animation_analysis import AnimationSampler, SkeletonModel, load_json, sample_times  # noqa: E402

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "src/main/resources/assets/kizuna_players_animation"
HZ = 60
SPINE = [f"s{i:02}" for i in range(1, 19)]
MAX_PENETRATION_PX = 0.6
RESTING_PX = 0.6
MIN_RESTING_SHARE = 0.5
MAX_SWEEP_PX_S = 3.0  # 尾尖比弦的中点靠后，正常游走也有两像素多
MAX_BEND_DEG = 85.0
MAX_SPEED_DEG_S = 1600.0


def analyze(model: SkeletonModel, document: dict[str, Any], entry: dict[str, Any]) -> list[str]:
    sampler = AnimationSampler(model, document, next(iter(document["animations"])))
    solid = {model.element_bones.get(e["uuid"]) for e in model.elements}
    spine = [bone for bone in SPINE if bone in solid]
    behind = [bone for bone in spine if bone >= "s08"]
    ground = entry.get("grounded") or "ground_speed_px_s" in entry
    speed = float(entry.get("ground_speed_px_s", 0))
    deepest, lifted, sweep, bend, fastest = (0.0, ""), (1.0, ""), (0.0, ""), (0.0, ""), (0.0, "")
    previous = None
    for time in sample_times(sampler, HZ):
        world, _ = sampler.forward_kinematics(time, wrap=False)
        shape = corners(world, model)
        if ground:
            low = {bone: min(p[1] for p in points) for bone, points in shape.items() if bone != "tongue"}
            bone = min(low, key=low.get)
            deepest = min(deepest, (low[bone], f"{bone}@{time:.2f}"))
            lifted = min(lifted, (sum(low[b] <= RESTING_PX for b in behind) / len(behind), f"@{time:.2f}"))
        axis = {bone: [world[bone].matrix[3 * k + 2] for k in range(3)] for bone in (*spine, "head")}
        for bone in (*spine, "head"):
            parent = model.parent.get(bone)
            while parent in model.parent and parent not in axis:
                parent = model.parent.get(parent)
            if parent in axis:
                cosine = sum(a * b for a, b in zip(axis[bone], axis[parent]))
                bend = max(bend, (math.degrees(math.acos(max(-1.0, min(1.0, cosine)))), f"{bone}@{time:.2f}"))
        # 剪辑原地播，地面往后退；换到地面上看每一节的中点怎么走。
        # 量中点，不量关节：关节在两节之间，走的方向和哪一节都差半个折角。
        middle = {bone: [sum(p[k] for p in shape[bone]) / len(shape[bone]) for k in range(3)] for bone in spine}
        relative = {}
        for bone in (*spine, "head"):
            m, parent = world[bone].matrix, model.parent.get(bone)
            base = world[parent].matrix if parent in world else (1, 0, 0, 0, 1, 0, 0, 0, 1)
            relative[bone] = [sum(base[3 * k + i] * m[3 * k + j] for k in range(3)) for i in range(3) for j in range(3)]
        if previous is not None and time > previous[0]:
            step = time - previous[0]
            for bone in spine:
                a, b = previous[1][bone], middle[bone]
                velocity = ((b[0] - a[0]) / step, (b[2] - a[2]) / step - speed)
                forward = [axis[bone][k] + previous[2][bone][k] for k in range(3)]
                size = math.hypot(forward[0], forward[2])
                if speed and size > 1e-6:
                    aside = abs(velocity[0] * forward[2] - velocity[1] * forward[0]) / size
                    sweep = max(sweep, (aside, f"{bone}@{time:.2f}"))
            for bone in (*spine, "head"):
                old, m = previous[3][bone], relative[bone]
                trace = sum(old[i] * m[i] for i in range(9))
                angle = math.degrees(math.acos(max(-1.0, min(1.0, (trace - 1) / 2))))
                fastest = max(fastest, (angle / step, f"{bone}@{time:.2f}"))
        previous = (time, middle, axis, relative)
    failures = []
    if deepest[0] < -MAX_PENETRATION_PX:
        failures.append(f"扎进地里 {-deepest[0]:.2f} px（{deepest[1]}）")
    if ground and lifted[0] < MIN_RESTING_SHARE:
        failures.append(f"后半截只有 {lifted[0]:.0%} 贴地（{lifted[1]}）")
    if sweep[0] > MAX_SWEEP_PX_S:
        failures.append(f"横着扫 {sweep[0]:.1f} px/s（{sweep[1]}）")
    if bend[0] > MAX_BEND_DEG:
        failures.append(f"相邻两节折了 {bend[0]:.0f}°（{bend[1]}）")
    if fastest[0] > MAX_SPEED_DEG_S:
        failures.append(f"转得太快 {fastest[0]:.0f}°/s（{fastest[1]}）")
    seam = cycle_gates(sampler)
    if not seam["pass"]:
        failures.append(f"循环接缝：位置差 {seam['max_position_gap_px']:.2f} px，速度差 {seam['max_position_speed_gap_px_s']:.0f} px/s")
    return failures


def main() -> int:
    entries = {e["id"]: e for e in load_json(ASSETS / "player_anim_index.json")["animations"] if e.get("rig") == "serpent"}
    failed, models = 0, {}
    for animation in sys.argv[1:] or entries:
        entry = entries[animation]
        name = entry["rig_model"]
        if name not in models:
            models[name] = SkeletonModel(load_json(ROOT / f"models/serpent/{name}.bbmodel"))
        failures = analyze(models[name], load_json(ASSETS / entry["file"]), entry)
        failed += bool(failures)
        print(f"{animation}: {'过' if not failures else '没过'}" + "".join(f"\n  - {f}" for f in failures))
    print(f"蛇剪辑 {len(sys.argv[1:] or entries)} 段，没过 {failed} 段")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
