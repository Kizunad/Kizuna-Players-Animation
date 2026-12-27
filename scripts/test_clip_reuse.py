#!/usr/bin/env python3
"""回归：剪辑借用检查必须拦住改名、整体变速、左右镜像、循环错相位、每个关键帧只拧一点点的拷贝，并放行真正不同的动作。"""

from __future__ import annotations

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import check_clip_reuse as reuse

BONES = ("pelvis", "chest", "head", "r_upper_arm", "r_forearm", "l_upper_arm", "l_forearm", "r_thigh", "l_thigh")


def clip(length: float, loop: bool, fn) -> dict:
    """fn(u, bone) -> (x, y, z) 转角；u 是 0–1 的归一化时间。每 1/60 s 一个关键帧，和本仓导出的一样。"""
    frames = max(2, round(length * 60))
    bones = {}
    for bone in BONES:
        keys = [(i / 60, list(fn(i / (frames - 1 if not loop else frames), bone))) for i in range(frames)]
        bones[bone] = {"rotation": keys, "position": [(0.0, [0.0, 0.0, 0.0])]}
    return {"file": "", "length": length, "loop": loop, "bones": bones, "rig": "humanoid"}


def punch(u: float, bone: str) -> tuple[float, float, float]:
    w = math.sin(math.pi * u) ** 2
    table = {"r_upper_arm": (-90 * w, 20 * w, 10), "r_forearm": (-40 * (1 - w), 0, 0), "chest": (6 * w, 14 * w, 0),
             "pelvis": (2 * w, 8 * w, 0), "head": (-4 * w, -6 * w, 0), "l_upper_arm": (20 * w, 0, -10),
             "l_forearm": (-60, 0, 0), "r_thigh": (10 * w, 0, 0), "l_thigh": (-6 * w, 0, 0)}
    return table[bone]


def mirrored(fn):
    def at(u: float, bone: str):
        src = reuse.mirror_name(bone)
        x, y, z = fn(u, src)
        return x, -y, -z
    return at


def kick(u: float, bone: str) -> tuple[float, float, float]:
    w = math.sin(math.pi * u) ** 2
    table = {"r_thigh": (-80 * w, 0, 6 * w), "l_thigh": (8 * w, 0, 0), "pelvis": (-6 * w, -12 * w, 4 * w),
             "chest": (10 * w, 10 * w, 0), "head": (0, 0, 0), "r_upper_arm": (30 * w, 0, -20 * w),
             "l_upper_arm": (-40 * w, 0, -30 * w), "r_forearm": (-30, 0, 0), "l_forearm": (-50 * w, 0, 0)}
    return table[bone]


def sway(u: float, bone: str) -> tuple[float, float, float]:
    a = math.sin(2 * math.pi * u)
    return {"pelvis": (0, 10 * a, 3 * a), "chest": (0, -8 * a, 0)}.get(bone, (5 * a, 0, 0))


POOL = {"species": {"beast": ["tiger", "leopard"], "avian": ["egret", "eagle"]}, "actions": ["walk", "run", "hurt_l", "hurt_r"],
        "rig_actions": {"avian": ["flap", "fall", "air_hurt_l", "air_hurt_r"]}, "breeds": {"tiger": ["white_brow", "cub"]}}


def beast_pool_failures() -> list[str]:
    """兽类日常池：同骨架两种兽的同一个日常动作放行；招式、不同动作、跨骨架、没登记的物种照拦。"""
    rigs = {"tiger": "beast", "leopard": "beast", "egret": "avian", "eagle": "avian", "wolf": "beast"}
    clips = {f"{who}_{act}": {"rig": rig} for who, rig in rigs.items()
             for act in ("walk", "run", "swipe", "hurt_l", "hurt_r", "walk_swipe", "flap", "fall", "call", "air_hurt_l", "air_hurt_r")}
    cases = [(("tiger_walk", "leopard_walk"), True), (("tiger_hurt_l", "leopard_hurt_r"), True),
             (("tiger_hurt_l", "tiger_hurt_r"), True), (("tiger_swipe", "leopard_swipe"), False),
             (("tiger_walk", "leopard_run"), False), (("tiger_walk", "egret_walk"), False),
             (("tiger_walk", "wolf_walk"), False), (("tiger_walk", "leopard_walk_swipe"), False),
             (("egret_flap", "eagle_flap"), True), (("egret_walk", "eagle_walk"), True),
             (("egret_air_hurt_l", "eagle_air_hurt_r"), True), (("egret_air_hurt_l", "eagle_hurt_l"), False),
             (("egret_flap", "eagle_fall"), False), (("egret_call", "eagle_call"), False),
             (("tiger_fall", "leopard_fall"), False)]
    return [f"兽类日常池：{' / '.join(ids)} {'该放没放' if want else '不该放却放了'}" for ids, want in cases
            if reuse.in_beast_pool(list(ids), clips, POOL) != want]


def breed_failures() -> list[str]:
    """同一物种的不同个体：换成物种的名字再比；没登记的、别的骨架上的不换，换了名也只放同一个动作。"""
    cases = [("white_brow_swipe", "beast", "tiger_swipe"), ("cub_hurt_l", "beast", "tiger_hurt_l"), ("tiger_swipe", "beast", "tiger_swipe"),
             ("wolf_swipe", "beast", "wolf_swipe"), ("cub_swipe", "humanoid", "cub_swipe"), ("cubicle_swipe", "beast", "cubicle_swipe")]
    failures = [f"个体换名：{i} 在 {rig} 上该是 {want}" for i, rig, want in cases if reuse.species_name(i, rig, POOL) != want]
    clips = {i: {"rig": "beast"} for i in ("cub_walk", "leopard_walk", "cub_swipe", "leopard_swipe", "cub_run")}
    for ids, want in ((("cub_walk", "leopard_walk"), True), (("cub_swipe", "leopard_swipe"), False), (("cub_run", "leopard_walk"), False)):
        if reuse.in_beast_pool(list(ids), clips, POOL) != want:
            failures.append(f"个体进日常池：{' / '.join(ids)} {'该放没放' if want else '不该放却放了'}")
    return failures


def main() -> int:
    clips = {
        "base": clip(0.7, False, punch),
        "renamed": clip(0.7, False, punch),
        "slower": clip(0.95, False, punch),
        "mirror": clip(0.7, False, mirrored(punch)),
        "nudged": clip(0.7, False, lambda u, b: tuple(v + 1.5 * math.sin(7 * u + len(b)) for v in punch(u, b))),
        "different": clip(0.7, False, kick),
        "loop_a": clip(1.2, True, sway),
        "loop_b": clip(1.2, True, lambda u, b: sway((u + 0.3) % 1.0, b)),
    }
    exact = reuse.exact_fingerprint(clips["base"]) == reuse.exact_fingerprint(clips["renamed"])
    pairs = {frozenset((a, b)): ratio for a, b, d, how, ratio in reuse.near_pairs(clips, 1.5, 0.6)
             if d < 1.5 or ratio < 0.25}
    failures = []
    if not exact:
        failures.append("改名拷贝的精确指纹不同")
    for other in ("slower", "mirror", "nudged"):
        if frozenset(("base", other)) not in pairs:
            failures.append(f"{other} 没被拦")
    if frozenset(("loop_a", "loop_b")) not in pairs:
        failures.append("循环错相位没被拦")
    if frozenset(("base", "different")) in pairs:
        failures.append("不同的动作被误拦")
    failures += beast_pool_failures()
    failures += breed_failures()
    for f in failures:
        print("FAIL", f)
    print("剪辑借用检查回归：" + ("通过" if not failures else f"{len(failures)} 处失败"))
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
