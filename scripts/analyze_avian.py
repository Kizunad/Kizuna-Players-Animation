#!/usr/bin/env python3
"""飞禽剪辑（索引 rig=avian）的门禁。骨架在 models/avian/<rig_model>.bbmodel。

- 踩地：索引写 grounded（全程）、grounded_until、grounded_from（到这一刻、从这一刻起）或 ground_speed_px_s（走路循环，地面匀速往后）。
  踩地的时段里至少一只爪着地，爪不穿地，着地的爪不滑，别的方块也不许扎进地里。没写的是飞行，不查地面。
- 关节：跗跖只往前折；每根骨的角速度有上限。
- 循环：首尾位置和速度接得上。一次性动作写 mark 的，时刻在剪辑里。
不带参数查索引里全部飞禽条目；给动画 ID 就只查那几段。
"""
from __future__ import annotations

import json
import math
import sys
from pathlib import Path
from typing import Any

sys.path.insert(0, str(Path(__file__).resolve().parent))

from analyze_animation import _cube_obb, cycle_gates  # noqa: E402
from animation_analysis import AnimationSampler, SkeletonModel, load_json, sample_times  # noqa: E402

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "src/main/resources/assets/kizuna_players_animation"
HZ = 60
FEET = ("l_leg_foot", "r_leg_foot")
CONTACT_PX = 0.15
MAX_FOOT_PENETRATION_PX = 0.15
MAX_BODY_PENETRATION_PX = 0.9
MAX_SLIP_PX = 0.5
MAX_SPEED_DEG_S = 1600.0
KNEE_SLACK_DEG = 1.0


def grounded_span(entry: dict[str, Any], duration: float) -> tuple[float, float] | None:
    if entry.get("grounded") or "ground_speed_px_s" in entry:
        return 0.0, duration
    if "grounded_until" in entry:
        return 0.0, float(entry["grounded_until"])
    if "grounded_from" in entry:
        return float(entry["grounded_from"]), duration
    return None


def corners(world, model: SkeletonModel) -> dict[str, list]:
    out: dict[str, list] = {}
    for element in model.elements:
        bone = model.element_bones.get(element["uuid"])
        if bone is None:
            continue
        center, axes, half = _cube_obb(world[bone], element)
        out.setdefault(bone, []).extend(
            tuple(center[i] + sum(s * half[k] * axes[k][i] for k, s in enumerate(signs)) for i in range(3))
            for signs in ((a, b, c) for a in (-1, 1) for b in (-1, 1) for c in (-1, 1)))
    return out


def ground_gates(sampler: AnimationSampler, frames: list, entry: dict[str, Any]) -> list[str]:
    span = grounded_span(entry, sampler.duration)
    if span is None:
        return []
    model, speed, failures = sampler.model, float(entry.get("ground_speed_px_s", 0)), []
    anchor: dict[str, tuple[float, float, float]] = {}
    foot, body, slip, floating = (0.0, ""), (0.0, ""), (0.0, ""), []
    for time, world in frames:
        if not span[0] - 1e-6 <= time <= span[1] + 1e-6:
            continue
        low = {bone: min(p[1] for p in points) for bone, points in corners(world, model).items()}
        touching = [bone for bone in FEET if low[bone] <= CONTACT_PX]
        if not touching:
            floating.append(time)
        for bone, height in low.items():
            if bone in FEET:
                foot = min(foot, (height, f"{bone}@{time:.2f}"))
            else:
                body = min(body, (height, f"{bone}@{time:.2f}"))
        for bone in FEET:
            if bone not in touching:
                anchor.pop(bone, None)
                continue
            x, _, z = world[bone].point(model.origins[bone])
            z -= speed * time
            start = anchor.setdefault(bone, (x, z, time))
            slip = max(slip, (math.hypot(x - start[0], z - start[1]), f"{bone}@{time:.2f}"))
    if floating:
        failures.append(f"踩地时段里两爪都离地 {len(floating)} 帧，头一帧 {floating[0]:.2f}s")
    if foot[0] < -MAX_FOOT_PENETRATION_PX:
        failures.append(f"爪穿地 {-foot[0]:.2f} px（{foot[1]}）")
    if body[0] < -MAX_BODY_PENETRATION_PX:
        failures.append(f"身子扎进地里 {-body[0]:.2f} px（{body[1]}）")
    if slip[0] > MAX_SLIP_PX:
        failures.append(f"着地的爪滑了 {slip[0]:.2f} px（{slip[1]}）")
    return failures


def joint_gates(sampler: AnimationSampler, frames: list) -> list[str]:
    failures, model = [], sampler.model
    fastest, knee = (0.0, ""), (0.0, "")
    previous = None
    for time, world in frames:
        relative = {}
        for bone in model.bones:
            parent, matrix = model.parent.get(bone), world[bone].matrix
            base = world[parent].matrix if parent in world else (1, 0, 0, 0, 1, 0, 0, 0, 1)
            relative[bone] = [[sum(base[3 * k + i] * matrix[3 * k + j] for k in range(3)) for j in range(3)] for i in range(3)]
        for side in "lr":
            m = relative[f"{side}_leg_lower"]
            bend = math.degrees(math.atan2(m[2][1], m[1][1]))
            knee = min(knee, (bend, f"{side}_leg_lower@{time:.2f}"))
        if previous is not None and time > previous[0]:
            for bone, m in relative.items():
                old = previous[1][bone]
                trace = sum(m[i][j] * old[i][j] for i in range(3) for j in range(3))
                angle = math.degrees(math.acos(max(-1.0, min(1.0, (trace - 1) / 2))))
                fastest = max(fastest, (angle / (time - previous[0]), f"{bone}@{time:.2f}"))
        previous = (time, relative)
    if fastest[0] > MAX_SPEED_DEG_S:
        failures.append(f"转得太快 {fastest[0]:.0f}°/s（{fastest[1]}）")
    if knee[0] < -KNEE_SLACK_DEG:
        failures.append(f"跗跖反折 {-knee[0]:.1f}°（{knee[1]}）")
    return failures


def analyze(model: SkeletonModel, document: dict[str, Any], entry: dict[str, Any]) -> list[str]:
    sampler = AnimationSampler(model, document, next(iter(document["animations"])))
    frames = [(time, sampler.forward_kinematics(time, wrap=False)[0]) for time in sample_times(sampler, HZ)]
    failures = ground_gates(sampler, frames, entry) + joint_gates(sampler, frames)
    seam = cycle_gates(sampler)
    if not seam["pass"]:
        failures.append(f"循环接缝：位置差 {seam['max_position_gap_px']:.2f} px，速度差 {seam['max_position_speed_gap_px_s']:.0f} px/s")
    return failures


def main() -> int:
    entries = {e["id"]: e for e in load_json(ASSETS / "player_anim_index.json")["animations"] if e.get("rig") == "avian"}
    failed = 0
    models: dict[str, SkeletonModel] = {}
    for animation in sys.argv[1:] or entries:
        entry = entries[animation]
        name = entry["rig_model"]
        if name not in models:
            models[name] = SkeletonModel(load_json(ROOT / f"models/avian/{name}.bbmodel"))
        failures = analyze(models[name], load_json(ASSETS / entry["file"]), entry)
        failed += bool(failures)
        print(f"{animation}: {'过' if not failures else '没过'}" + "".join(f"\n  - {f}" for f in failures))
    print(f"飞禽剪辑 {len(sys.argv[1:] or entries)} 段，没过 {failed} 段")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
