#!/usr/bin/env python3
"""囚禁附属（Kizuna-Meridian-Restraint）的动作：被铐住的站姿、挣手铐、挣脚铐、戴脚铐挪步、被拴着拽链子，和玩家上铐。

每段都是自己的关键姿势，不借别的剪辑。关键姿势是数据（本文件的 POSES），段落是「在什么时刻到哪个姿势」加上
呼吸、晃动这类叠加层；按 30 Hz 采样成线性关键帧写进 `restraint` 分组，再由导出器生成打包 JSON。
村民骨架版（`_robed`）只在手离身体的距离上不同：袍子比躯干厚，手往前多放一点，别的轨道一样。

用法：
    python3 scripts/author_restraint_pa.py            # 生成并写回 restraint 分组
    python3 scripts/author_restraint_pa.py --list     # 列出各段时长
"""
from __future__ import annotations

import argparse
import json
import math
import sys
import uuid
from pathlib import Path
from typing import Callable

sys.path.insert(0, str(Path(__file__).resolve().parent))
import bbmodel_store  # noqa: E402

NAMESPACE = uuid.UUID("0f6f0b52-6a7e-4d0b-9a55-3c1f2b7d9e41")
PREFIX = bbmodel_store.PREFIX
SAMPLE_RATE = 30.0
BONES = ("pelvis", "waist", "chest", "head",
         "r_upper_arm", "r_forearm", "r_hand", "r_thumb", "r_fingers_a", "r_fingers_b",
         "l_upper_arm", "l_forearm", "l_hand", "l_thumb", "l_fingers_a", "l_fingers_b",
         "r_thigh", "r_shin", "r_foot", "r_toe", "l_thigh", "l_shin", "l_foot", "l_toe")
Vec = tuple[float, float, float]
Pose = dict[str, Vec]
# 位移只写在 pelvis 上，键名带 @pos 区分。
PELVIS_POS = "pelvis@pos"


def pose(**bones: Vec) -> Pose:
    return dict(bones)


def blend(a: Pose, b: Pose, weight: float) -> Pose:
    keys = set(a) | set(b)
    out: Pose = {}
    for key in keys:
        va = a.get(key, (0.0, 0.0, 0.0))
        vb = b.get(key, (0.0, 0.0, 0.0))
        out[key] = tuple(va[i] + (vb[i] - va[i]) * weight for i in range(3))
    return out


def add(a: Pose, b: Pose) -> Pose:
    out = dict(a)
    for key, value in b.items():
        base = out.get(key, (0.0, 0.0, 0.0))
        out[key] = tuple(base[i] + value[i] for i in range(3))
    return out


def scale(a: Pose, factor: float) -> Pose:
    return {key: tuple(v * factor for v in value) for key, value in a.items()}


def ease(x: float) -> float:
    """两头速度为零的缓动（五次 smootherstep），段与段接起来角加速度也连续。"""
    x = min(1.0, max(0.0, x))
    return x * x * x * (x * (x * 6 - 15) + 10)


Key = tuple[float, Pose]


def keyed(keys: list[Key]) -> Callable[[float], Pose]:
    """按时刻给的关键姿势，相邻两个之间缓动过去；首键之前取首键，末键之后保持。"""
    def at(t: float) -> Pose:
        if t <= keys[0][0]:
            return keys[0][1]
        for (t0, p0), (t1, p1) in zip(keys, keys[1:]):
            if t <= t1:
                return blend(p0, p1, ease((t - t0) / (t1 - t0)))
        return keys[-1][1]
    return at


def stable_uuid(value: str) -> str:
    return str(uuid.uuid5(NAMESPACE, value))


def number(value: float) -> str:
    text = f"{value:.4f}".rstrip("0").rstrip(".")
    if text in ("-0", ""):
        return "0"
    return text


def animation(animation_id: str, length: float, loop: str, track: Callable[[float], Pose],
              uuids: dict[str, str]) -> dict:
    # 按 30 Hz 采样整段；首末两帧取在 0 和 length 上。循环段的末帧由曲线保证等于首帧。
    count = max(2, round(length * SAMPLE_RATE) + 1)
    times = [length * index / (count - 1) for index in range(count)]
    samples = [track(t) for t in times]
    animators = {}
    for bone in BONES:
        keyframes = []
        for channel, key in (("rotation", bone), ("position", f"{bone}@pos")):
            if not any(key in sample for sample in samples):
                continue
            for t, sample in zip(times, samples):
                value = sample.get(key, (0.0, 0.0, 0.0))
                keyframes.append({
                    "channel": channel,
                    "uuid": stable_uuid(f"{animation_id}/{bone}/{channel}/{t:.6f}"),
                    "time": round(t, 6),
                    "color": -1,
                    "interpolation": "linear",
                    "data_points": [{"x": number(value[0]), "y": number(value[1]), "z": number(value[2])}],
                })
        if keyframes:
            animators[uuids[bone]] = {"name": bone, "type": "bone", "keyframes": keyframes}
    return {
        "uuid": stable_uuid(animation_id),
        "name": PREFIX + animation_id,
        "loop": loop,
        "override": False,
        "length": length,
        "snapping": 60,
        "markers": MARKERS.get(animation_id, {}),
        "animators": animators,
    }


def bone_uuids(outliner: list) -> dict[str, str]:
    found: dict[str, str] = {}

    def visit(nodes: list) -> None:
        for node in nodes:
            if isinstance(node, dict):
                found[node["name"]] = node["uuid"]
                visit(node.get("children", []))
    visit(outliner)
    return found


# ---------------------------------------------------------------------------------------------
# 支撑脚钉地：胯动了腿要跟着解，脚踝留在起始位置、脚掌保持起始朝向。用本仓门禁同一套正向运动学。
import animation_analysis as kin  # noqa: E402

LEG_CHAIN = ("thigh", "shin", "foot")
IK_ITERATIONS = 40
IK_STEP_DEG = 0.05


class Legs:
    def __init__(self, model: "kin.SkeletonModel"):
        self.model = model

    def _world(self, p: Pose, side: str) -> dict[str, "kin.Transform"]:
        # 只算根到这条腿：root → pelvis → thigh → shin → foot。
        o = self.model.origins
        root = kin.transform_about(kin.Transform(), o["root"], (0.0, 0.0, 0.0), (0.0, 0.0, 0.0))
        pelvis = kin.transform_about(root, o["pelvis"], p.get(PELVIS_POS, (0.0, 0.0, 0.0)),
                                     p.get("pelvis", (0.0, 0.0, 0.0)))
        world = {"pelvis": pelvis}
        parent = pelvis
        for part in LEG_CHAIN:
            bone = f"{side}_{part}"
            parent = kin.transform_about(parent, o[bone], (0.0, 0.0, 0.0), p.get(bone, (0.0, 0.0, 0.0)))
            world[bone] = parent
        return world

    def ankle(self, p: Pose, side: str) -> Vec:
        return self._world(p, side)[f"{side}_foot"].point(self.model.origins[f"{side}_foot"])

    def foot_matrix(self, p: Pose, side: str) -> tuple:
        return self._world(p, side)[f"{side}_foot"].matrix

    def plant(self, p: Pose, side: str, ankle: Vec, foot: tuple) -> Pose:
        """解大腿 x、z 和小腿 x，让踝落回 ankle；再按 foot（世界朝向）反求脚的局部旋转。"""
        out = dict(p)
        thigh, shin = f"{side}_thigh", f"{side}_shin"
        params = [out.get(thigh, (0.0, 0.0, 0.0))[0], out.get(thigh, (0.0, 0.0, 0.0))[2],
                  out.get(shin, (0.0, 0.0, 0.0))[0]]

        def apply(values: list[float]) -> Pose:
            q = dict(out)
            ty = out.get(thigh, (0.0, 0.0, 0.0))[1]
            q[thigh] = (values[0], ty, values[1])
            sy, sz = out.get(shin, (0.0, 0.0, 0.0))[1:]
            q[shin] = (min(0.0, values[2]), sy, sz)
            return q

        for _ in range(IK_ITERATIONS):
            current = self.ankle(apply(params), side)
            error = [ankle[i] - current[i] for i in range(3)]
            if max(abs(e) for e in error) < 1e-4:
                break
            jac = []
            for k in range(3):
                bumped = list(params)
                bumped[k] += IK_STEP_DEG
                moved = self.ankle(apply(bumped), side)
                jac.append([(moved[i] - current[i]) / IK_STEP_DEG for i in range(3)])
            # 3×3 线性方程 J·d = error，J 的列是三个参数各自的踝位移。阻尼最小二乘，近奇异时不乱跳。
            import numpy as np
            j = np.array(jac).T
            damping = 1e-4
            delta = np.linalg.solve(j.T @ j + damping * np.eye(3), j.T @ np.array(error))
            params = [params[i] + float(delta[i]) for i in range(3)]
        out = apply(params)
        # 脚：世界朝向 = 小腿世界朝向 × 脚局部旋转 → 局部 = 小腿⁻¹ × 目标（旋转矩阵的逆是转置）。
        shin_matrix = self._world(out, side)[shin].matrix
        local = matmul(transpose(shin_matrix), foot)
        out[f"{side}_foot"] = euler_zyx(local)
        return out


def transpose(m: tuple) -> tuple:
    return (m[0], m[3], m[6], m[1], m[4], m[7], m[2], m[5], m[8])


def matmul(a: tuple, b: tuple) -> tuple:
    return tuple(sum(a[r * 3 + k] * b[k * 3 + c] for k in range(3)) for r in range(3) for c in range(3))


def euler_zyx(m: tuple) -> Vec:
    # rotation_matrix 是 Rz·Ry·Rx；反解回度数。
    y = math.asin(max(-1.0, min(1.0, -m[6])))
    x = math.atan2(m[7], m[8])
    z = math.atan2(m[3], m[0])
    return (math.degrees(x), math.degrees(y), math.degrees(z))


def planted(track: Callable[[float], Pose], legs: Legs,
            lift: Callable[[float], dict[str, Vec]] | None = None) -> Callable[[float], Pose]:
    """两脚按 t=0 的位置钉住。lift 给某时刻每只脚踝相对起始位置的位移（像素）：蹬、抬脚也走同一套解算，
    脚往哪去由这里说了算，落回来时正好回到原位、不滑。"""
    ref = track(0.0)
    targets = {side: (legs.ankle(ref, side), legs.foot_matrix(ref, side)) for side in ("r", "l")}

    def at(t: float) -> Pose:
        p = track(t)
        offsets = lift(t) if lift else {}
        for side in ("r", "l"):
            ankle, foot = targets[side]
            dx, dy, dz = offsets.get(side, (0.0, 0.0, 0.0))
            solved = legs.plant(p, side, (ankle[0] + dx, ankle[1] + dy, ankle[2] + dz), foot)
            for part in LEG_CHAIN:
                p[f"{side}_{part}"] = solved[f"{side}_{part}"]
        return p
    return at


_LEGS: Legs | None = None


def legs() -> Legs:
    global _LEGS
    if _LEGS is None:
        _LEGS = Legs(kin.SkeletonModel(bbmodel_store.load_model(bbmodel_store.CLASSIC)))
    return _LEGS


# ---------------------------------------------------------------------------------------------
# 关键姿势。度，Blockbench 约定：上臂、大腿 x 正为向前抬；前臂 x 正为屈肘；小腿 x 负为屈膝；
# 右臂 y 负、z 负为往身体中线收（左臂取反号）。胯位移为像素。

# 传力链错峰（秒）：躯干先动，肩、肘、腕依次晚一点，60 Hz 下至少差一帧。头跟着胸稍晚。
ROLE_DELAY = {
    "pelvis": -0.030, "waist": -0.020, "chest": -0.010, "head": 0.025,
    "upper_arm": 0.000, "forearm": 0.035, "hand": 0.070, "thumb": 0.090, "fingers": 0.100,
    "thigh": -0.015, "shin": 0.000, "foot": 0.020, "toe": 0.030,
}


STAGGER_FADE = 0.2


def role(bone: str) -> str:
    name = bone.split("@")[0]
    for key in ROLE_DELAY:
        if name.endswith(key) or name == key:
            return key
    return "pelvis"


def staggered(keys: list[Key], length: float, loop: bool) -> Callable[[float], Pose]:
    """每根骨按自己的错峰晚一点走同一串关键姿势。循环段按周期取模；一次性段首末帧钉回首末关键姿势。"""
    base = keyed(keys)

    def at(t: float) -> Pose:
        out: Pose = {}
        for bone in set().union(*(set(k[1]) for k in keys)):
            if loop:
                shifted = (t - ROLE_DELAY[role(bone)]) % length
            else:
                # 一次性段：错峰在头尾 0.2 s 内淡掉，首末帧正好是首末关键姿势。
                envelope = min(1.0, t / STAGGER_FADE, (length - t) / STAGGER_FADE)
                shifted = min(length, max(0.0, t - ROLE_DELAY[role(bone)] * envelope))
            out[bone] = base(shifted).get(bone, (0.0, 0.0, 0.0))
        return out
    return at


def layered(main: Callable[[float], Pose], *layers: Callable[[float], Pose]) -> Callable[[float], Pose]:
    def at(t: float) -> Pose:
        out = main(t)
        for layer in layers:
            out = add(out, layer(t))
        return out
    return at


def breathing(period: float, depth: float, length: float) -> Callable[[float], Pose]:
    """呼吸：胸后仰、肩随胸起伏。周期整除段长，循环接缝处连续。"""
    def at(t: float) -> Pose:
        phase = math.sin(2 * math.pi * t / period)
        return pose(chest=(-depth * phase, 0.0, 0.0), waist=(-0.4 * depth * phase, 0.0, 0.0),
                    r_upper_arm=(0.5 * depth * phase, 0.0, 0.0), l_upper_arm=(0.5 * depth * phase, 0.0, 0.0))
    return at


def sway(period: float, side_px: float) -> Callable[[float], Pose]:
    """重心在两脚之间慢慢游移（胯左右平移，腰胸反向一点），周期整除段长。"""
    def at(t: float) -> Pose:
        phase = math.sin(2 * math.pi * t / period)
        return {PELVIS_POS: (side_px * phase, 0.0, 0.0), "waist": (0.0, 0.0, -1.2 * phase),
                "chest": (0.0, 0.0, 0.8 * phase)}
    return at


def mirror(p: Pose) -> Pose:
    """左右交换：骨名对调，y、z 反号（和运行时的左撇子镜像同一约定）。"""
    out: Pose = {}
    for key, (x, y, z) in p.items():
        name = key
        if key.startswith("r_"):
            name = "l_" + key[2:]
        elif key.startswith("l_"):
            name = "r_" + key[2:]
        if key == PELVIS_POS:
            out[name] = (-x, y, z)
        else:
            out[name] = (x, -y, -z)
    return out


# ---- 被铐着的手：两腕并在腰带前，前臂成 V，手指半握。村民骨架版手往前多放 1.5°～2°。----
def bound_hands(robed: bool) -> Pose:
    forward = 22.0 if robed else 15.0
    # 肘稍往外张，前臂从体侧斜着收进来，不贴着腰（细臂、袍子都更靠里）。
    flare = 12.0 if robed else 8.0
    return pose(
        waist=(2.0, 0.0, 0.0), chest=(4.0, 0.0, 0.0), head=(9.0, 0.0, 0.0),
        r_upper_arm=(forward, -42.0, -flare), r_forearm=(44.0, 0.0, 0.0), r_hand=(0.0, -12.0, -6.0),
        l_upper_arm=(forward + 1.0, 41.0, flare), l_forearm=(42.0, 0.0, 0.0), l_hand=(0.0, 14.0, 6.0),
        r_thumb=(6.0, 0.0, 18.0), r_fingers_a=(0.0, 0.0, 38.0), r_fingers_b=(0.0, 0.0, 46.0),
        l_thumb=(6.0, 0.0, -16.0), l_fingers_a=(0.0, 0.0, -34.0), l_fingers_b=(0.0, 0.0, -44.0),
    )


def hands_bound_loop(robed: bool) -> Callable[[float], Pose]:
    # 8 s 循环：低头看一眼铐（1.2–2.6），两腕试着往外一绷、再一绷（3.0–4.0），抬头左右张望（4.6–6.8），回到基准。
    b = bound_hands(robed)
    look_down = add(b, pose(head=(14.0, -4.0, 3.0), chest=(3.0, 0.0, 0.0)))
    tug_out = add(b, pose(r_upper_arm=(2.0, 7.0, -3.0), l_upper_arm=(2.0, -6.0, 3.0), r_forearm=(6.0, 0.0, 0.0),
                          l_forearm=(5.0, 0.0, 0.0), r_hand=(0.0, -6.0, 0.0), l_hand=(0.0, 8.0, 0.0),
                          r_fingers_a=(0.0, 0.0, 20.0), l_fingers_a=(0.0, 0.0, -22.0),
                          r_fingers_b=(0.0, 0.0, 22.0), l_fingers_b=(0.0, 0.0, -24.0), chest=(2.0, 0.0, 0.0),
                          head=(4.0, 0.0, 0.0)))
    tug_soft = blend(b, tug_out, 0.6)
    look_left = add(b, pose(head=(-6.0, 28.0, 2.0), chest=(0.0, 5.0, 0.0), waist=(0.0, 1.5, 0.0), pelvis=(-2.0, 1.0, 1.5)))
    look_right = add(b, pose(head=(-4.0, -22.0, -2.0), chest=(0.0, -4.0, 0.0), waist=(0.0, -1.5, 0.0),
                               pelvis=(-1.5, -1.0, -1.5)))
    keys = [(0.0, b), (1.2, b), (1.7, look_down), (2.6, look_down), (3.0, b), (3.25, tug_out), (3.45, b),
            (3.7, tug_soft), (4.0, b), (4.6, b), (5.1, look_left), (5.7, look_left), (6.2, look_right),
            (6.8, look_right), (7.4, b), (8.0, b)]
    length = 8.0
    return planted(layered(staggered(keys, length, loop=True), breathing(4.0, 1.2, length)), legs())


def struggle_hands(robed: bool) -> Callable[[float], Pose]:
    # 1.5 s 一次：0.00–0.25 缩肩含胸、两腕往里收（蓄力）；0.25–0.50 向右上猛拧，前臂往胸口抬、两腕往外绷，头后仰；
    # 0.50–0.70 泄劲下沉；0.70–1.00 反向往左下拽，含胸弓背；1.00–1.50 喘一口气回到被铐的站姿（头跟着晃一下）。
    b = bound_hands(robed)
    gather = add(b, pose(chest=(6.0, 0.0, 0.0), waist=(3.0, 0.0, 0.0), head=(6.0, 0.0, 0.0), pelvis=(2.0, 1.5, 0.0),
                         r_upper_arm=(4.0, -2.0, 2.0), l_upper_arm=(4.0, 2.0, -2.0),
                         r_forearm=(-6.0, 0.0, 0.0), l_forearm=(-6.0, 0.0, 0.0)))
    wrench_up = add(b, pose(pelvis=(-3.0, -6.0, 0.0), waist=(-2.0, -8.0, 0.0), chest=(-6.0, -14.0, 2.0), head=(-14.0, 10.0, 0.0),
                            r_upper_arm=(18.0, 12.0, -10.0), l_upper_arm=(22.0, -8.0, 8.0),
                            r_forearm=(38.0, 0.0, 0.0), l_forearm=(30.0, 0.0, 0.0),
                            r_hand=(0.0, -10.0, -12.0), l_hand=(0.0, 18.0, 10.0),
                            r_fingers_a=(0.0, 0.0, 30.0), r_fingers_b=(0.0, 0.0, 30.0),
                            l_fingers_a=(0.0, 0.0, -30.0), l_fingers_b=(0.0, 0.0, -30.0)))
    sag = add(b, pose(chest=(5.0, -4.0, 0.0), head=(10.0, 4.0, 0.0), r_forearm=(4.0, 0.0, 0.0)))
    yank_down = add(b, pose(pelvis=(4.0, 3.0, 0.0), waist=(5.0, 5.0, -2.0), chest=(12.0, 12.0, -3.0), head=(16.0, -8.0, 0.0),
                            r_upper_arm=(6.0, 9.0, -6.0), l_upper_arm=(2.0, -10.0, 9.0),
                            r_forearm=(-14.0, 0.0, 0.0), l_forearm=(-10.0, 0.0, 0.0),
                            r_hand=(0.0, -8.0, 14.0), l_hand=(0.0, 6.0, -10.0),
                            r_fingers_a=(0.0, 0.0, 28.0), r_fingers_b=(0.0, 0.0, 28.0),
                            l_fingers_a=(0.0, 0.0, -32.0), l_fingers_b=(0.0, 0.0, -32.0)))
    pant = add(b, pose(chest=(-3.0, 0.0, 0.0), head=(-4.0, -5.0, 0.0)))
    keys = [(0.0, b), (0.25, gather), (0.50, wrench_up), (0.70, sag), (1.00, yank_down), (1.25, pant), (1.50, b)]
    return planted(staggered(keys, 1.5, loop=False), legs())


# ---- 被拴着：两手攥着腰前的锁链，隔一阵往后一拽、回头看拴点。手不论铐没铐都并在一起攥链。----
def grip_chain(robed: bool) -> Pose:
    forward = 26.0 if robed else 19.0
    flare = 12.0 if robed else 8.0
    return pose(
        waist=(1.0, 0.0, 0.0), chest=(2.0, 0.0, 0.0), head=(4.0, 0.0, 0.0),
        r_upper_arm=(forward, -34.0, -flare), r_forearm=(58.0, 0.0, 0.0), r_hand=(0.0, -20.0, -10.0),
        l_upper_arm=(forward + 4.0, 38.0, flare + 1.0), l_forearm=(54.0, 0.0, 0.0), l_hand=(0.0, 16.0, 12.0),
        r_thumb=(4.0, 0.0, 30.0), r_fingers_a=(0.0, 0.0, 70.0), r_fingers_b=(0.0, 0.0, 78.0),
        l_thumb=(4.0, 0.0, -28.0), l_fingers_a=(0.0, 0.0, -68.0), l_fingers_b=(0.0, 0.0, -76.0),
    )


def tethered_loop(robed: bool) -> Callable[[float], Pose]:
    # 10 s 循环：2.0–2.9 往后一拽（身子后坐、两手往胸前收、头低下去使劲），松回；4.0–5.4 回头看拴点；
    # 6.8–7.4 再小拽一下；8.2–9.2 往另一边张望；回到基准。
    g = grip_chain(robed)
    haul = add(g, pose(pelvis=(-4.0, 2.0, 0.0), waist=(-4.0, 3.0, 0.0), chest=(-8.0, 4.0, 0.0), head=(10.0, 0.0, 0.0),
                       r_upper_arm=(-14.0, 4.0, 0.0), l_upper_arm=(-12.0, -6.0, 0.0),
                       r_forearm=(22.0, 0.0, 0.0), l_forearm=(24.0, 0.0, 0.0),
                       r_hand=(8.0, 0.0, 0.0), l_hand=(10.0, 0.0, 0.0)))
    tug = blend(g, haul, 0.45)
    look_back = add(g, pose(head=(-4.0, 58.0, 0.0), chest=(0.0, 12.0, 0.0), waist=(0.0, 4.0, 0.0), pelvis=(-2.0, 2.0, 0.0),
                            l_upper_arm=(0.0, 4.0, 0.0), r_upper_arm=(0.0, 4.0, 0.0)))
    look_away = add(g, pose(head=(-8.0, -26.0, 3.0), chest=(0.0, -6.0, 0.0)))
    keys = [(0.0, g), (2.0, g), (2.45, haul), (2.9, g), (4.0, g), (4.5, look_back), (5.0, look_back), (5.4, g),
            (6.8, g), (7.05, tug), (7.4, g), (8.2, look_away), (9.2, look_away), (9.7, g), (10.0, g)]
    length = 10.0
    return planted(layered(staggered(keys, length, loop=True), breathing(5.0, 1.0, length), sway(10.0, 0.25)), legs())


# ---- 戴着脚铐挣（手是空的）：弯腰伸手去扯脚踝的链，再左右各蹬一下想把两脚撑开，跺脚，直起身。----
STAND = pose()
# 蹬脚时重心横移、胯下沉、胯侧倾和蹬脚抬起的高度（像素、度）。在门禁上扫参定下：横移小于 2 px 时村民骨架
# 重心出支撑脚，胯沉 1 px 以上支撑腿小腿后角穿地。
KICK_SHIFT_PX = 2.0
KICK_DROP_PX = 0.6
KICK_ROLL_DEG = 8
RISE_DROP_PX = 0.5
KICK_LIFT_PX = 1.4


def struggle_legs(robed: bool) -> Callable[[float], Pose]:
    # 村民骨架版袍子垂到膝下：伸手扯链时两手离腿再远一点，弯腰更深一点才够得着袍摆下的脚踝。
    reach_out = 6.0 if robed else 0.0
    bend = 2.0 if robed else 0.0
    # 弯得深、手伸得远，胯就多往后坐一点，重心留在两脚之间。
    hip_back = 1.0 if robed else 0.6
    # 蹲下弯腰，两手垂到小腿前去够脚踝的链。
    crouch = pose(**{PELVIS_POS: (0.0, -2.0, hip_back)}, pelvis=(14.0, 0.0, 0.0), waist=(18.0, 0.0, 0.0),
                  chest=(22.0 + bend, 0.0, 0.0), head=(-18.0, 0.0, 0.0),
                  r_thigh=(34.0, 0.0, 2.0), r_shin=(-46.0, 0.0, 0.0), r_foot=(12.0, 0.0, -2.0),
                  l_thigh=(30.0, 0.0, -2.0), l_shin=(-42.0, 0.0, 0.0), l_foot=(12.0, 0.0, 2.0),
                  # 上身前屈约 55°，上臂往后摆回 40° 左右才是朝下垂向小腿。
                  r_upper_arm=(-36.0 + reach_out, -6.0, -4.0), r_forearm=(14.0, 0.0, 0.0),
                  l_upper_arm=(-40.0 + reach_out, 8.0, 4.0), l_forearm=(18.0, 0.0, 0.0),
                  r_fingers_a=(0.0, 0.0, 50.0), r_fingers_b=(0.0, 0.0, 60.0),
                  l_fingers_a=(0.0, 0.0, -50.0), l_fingers_b=(0.0, 0.0, -58.0))
    # 攥住链往上一提：上身抬一点，肘屈起来，链拽不动。
    pull = add(crouch, pose(waist=(-6.0, 0.0, 0.0), chest=(-8.0, 0.0, 0.0), pelvis=(-3.0, 0.0, 0.0),
                            r_upper_arm=(-10.0, 0.0, -6.0), l_upper_arm=(-8.0, 0.0, 6.0),
                            r_forearm=(46.0, 0.0, 0.0), l_forearm=(42.0, 0.0, 0.0), head=(-8.0, 0.0, 0.0)))
    rise = pose(**{PELVIS_POS: (0.0, -RISE_DROP_PX, 0.0)}, waist=(3.0, 0.0, 0.0), chest=(2.0, 0.0, 0.0),
                r_thigh=(10.0, 0.0, 0.0), r_shin=(-14.0, 0.0, 0.0), l_thigh=(10.0, 0.0, 0.0), l_shin=(-14.0, 0.0, 0.0),
                r_upper_arm=(10.0, 0.0, -14.0), l_upper_arm=(8.0, 0.0, 16.0), r_forearm=(20.0, 0.0, 0.0),
                l_forearm=(22.0, 0.0, 0.0))
    # 右腿往外撑：重心移到左腿，右大腿外展、膝微屈；两臂张开保持平衡，身子往左歪。
    kick_r = pose(**{PELVIS_POS: (KICK_SHIFT_PX, -KICK_DROP_PX, 0.0)}, pelvis=(0.0, 0.0, -KICK_ROLL_DEG),
                  waist=(0.0, 0.0, 0.7 * KICK_ROLL_DEG),
                  chest=(-2.0, -6.0, 6.0), head=(6.0, 0.0, -4.0),
                  r_thigh=(14.0, 0.0, -22.0), r_shin=(-20.0, 0.0, 0.0), r_foot=(-6.0, 0.0, 14.0),
                  l_thigh=(6.0, 0.0, 6.0), l_shin=(-12.0, 0.0, 0.0), l_foot=(4.0, 0.0, -2.0),
                  r_upper_arm=(14.0, 0.0, -38.0), l_upper_arm=(6.0, 0.0, 30.0),
                  r_forearm=(26.0, 0.0, 0.0), l_forearm=(18.0, 0.0, 0.0))
    kick_l = mirror(add(kick_r, pose(r_thigh=(0.0, 0.0, 4.0), l_upper_arm=(0.0, 0.0, -6.0))))
    stamp = pose(**{PELVIS_POS: (0.0, -0.6, 0.0)}, waist=(4.0, 0.0, 0.0), chest=(5.0, 2.0, 0.0), head=(8.0, 0.0, 0.0),
                 r_thigh=(12.0, 0.0, 0.0), r_shin=(-16.0, 0.0, 0.0), l_thigh=(10.0, 0.0, 0.0),
                 l_shin=(-14.0, 0.0, 0.0), r_upper_arm=(6.0, 0.0, -10.0), l_upper_arm=(4.0, 0.0, 9.0),
                 r_forearm=(14.0, 0.0, 0.0), l_forearm=(12.0, 0.0, 0.0))
    # 重心先压到支撑腿上、等蹬出去的脚落回来才回中；另一边同样。
    keys = [(0.0, STAND), (0.30, crouch), (0.55, pull), (0.75, crouch), (0.95, rise), (1.20, kick_r),
            (1.34, kick_r), (1.50, rise), (1.72, kick_l), (1.86, kick_l), (2.02, stamp), (2.30, STAND)]

    def lifted(t: float) -> dict[str, Vec]:
        # 重心先移到支撑腿上，然后右脚 1.08–1.44 往外上方蹬出去、被链子拽回；左脚 1.60–1.98 同样。踝往外 2.2 px、抬 1.3 px，
        # 蹬出去 0.18 s、拽回来慢一点（0.18–0.20 s），落回起始位置。
        def kick(start: float, peak: float, end: float, outward: float) -> Vec:
            if t <= start or t >= end:
                return (0.0, 0.0, 0.0)
            amount = ease((t - start) / (peak - start)) if t < peak else ease((end - t) / (end - peak))
            return (outward * amount, KICK_LIFT_PX * amount, 0.0)
        return {"r": kick(1.08, 1.26, 1.44, -2.2), "l": kick(1.60, 1.78, 1.98, 2.2)}
    return planted(staggered(keys, 2.3, loop=False), legs(), lifted)


# ---- 玩家上铐：从架势上前半步俯身，两手往前下方一递，右手把铐一合（1.10 s 起 grab），收回架势。----
STANCE = pose(**{PELVIS_POS: (0.08, -1.64, 0.49)}, pelvis=(-6.48, 11.69, -0.12), waist=(-3.11, 4.0, 0.0),
              chest=(-2.87, 3.78, 0.0), head=(3.6, -17.66, 0.36),
              r_upper_arm=(60.23, -33.46, 14.55), r_forearm=(50.22, 0.0, 0.0), r_hand=(2.52, 8.0, 12.02),
              l_upper_arm=(56.24, -19.89, 19.57), l_forearm=(68.83, 0.0, 0.0), l_hand=(7.5, -36.9, -16.0),
              r_thumb=(10.0, 0.0, 47.15), r_fingers_a=(0.0, 0.0, 76.44), r_fingers_b=(0.0, 0.0, 82.76),
              l_thumb=(8.0, 0.0, -45.57), l_fingers_a=(0.0, 0.0, -75.17), l_fingers_b=(0.0, 0.0, -81.65),
              r_thigh=(23.57, 0.0, -2.42), r_shin=(-71.41, 0.0, 0.0), r_foot=(19.91, 0.0, -4.72),
              l_thigh=(47.12, -10.0, 1.79), l_shin=(-55.5, 0.0, 0.0), l_foot=(14.44, 0.0, -2.85),
              r_toe=(9.32, 0.0, 0.0), l_toe=(1.45, 0.0, 0.0))


def apply_cuffs() -> Callable[[float], Pose]:
    # 0.00–0.20 两手松开拳、往胸前收（预备）；0.20–0.55 胯前移、俯身，两手向前下方递出，左手先到（托住对方手腕），
    # 0.55–0.75 右手跟上一合（0.70 `grab`），两手往里一挤；0.75–1.20 直起、两手收回架势。
    ready = add(STANCE, pose(r_upper_arm=(-12.0, 10.0, -6.0), l_upper_arm=(-10.0, 8.0, -6.0),
                             r_forearm=(18.0, 0.0, 0.0), l_forearm=(4.0, 0.0, 0.0),
                             r_fingers_a=(0.0, 0.0, -50.0), r_fingers_b=(0.0, 0.0, -54.0),
                             l_fingers_a=(0.0, 0.0, 48.0), l_fingers_b=(0.0, 0.0, 52.0),
                             pelvis=(-3.0, 2.0, 0.0), waist=(-4.0, 0.0, 0.0), chest=(-6.0, 0.0, 0.0),
                             head=(-4.0, 0.0, 0.0)))
    reach = add(STANCE, pose(**{PELVIS_POS: (0.0, -0.8, -1.4)}, pelvis=(10.0, -6.0, 0.0), waist=(10.0, -2.0, 0.0),
                             chest=(16.0, -3.0, 0.0), head=(6.0, 12.0, 0.0),
                             # 对方的手腕在腰前：两臂往前下方递，上臂比架势低 25° 左右。
                             r_upper_arm=(-24.0, 18.0, -12.0), l_upper_arm=(-16.0, 14.0, -18.0),
                             r_forearm=(-30.0, 0.0, 0.0), l_forearm=(-48.0, 0.0, 0.0),
                             r_hand=(-6.0, -8.0, -10.0), l_hand=(-4.0, 30.0, 12.0),
                             r_fingers_a=(0.0, 0.0, -56.0), r_fingers_b=(0.0, 0.0, -60.0),
                             l_fingers_a=(0.0, 0.0, 40.0), l_fingers_b=(0.0, 0.0, 44.0),
                             r_thigh=(8.0, 0.0, 0.0), r_shin=(-6.0, 0.0, 0.0), l_thigh=(4.0, 0.0, 0.0)))
    snap = add(reach, pose(r_forearm=(-8.0, 0.0, 0.0), r_hand=(6.0, -4.0, 10.0),
                           l_hand=(0.0, -6.0, 0.0), r_fingers_a=(0.0, 0.0, 30.0), r_fingers_b=(0.0, 0.0, 34.0),
                           chest=(2.0, 0.0, 0.0), head=(4.0, 0.0, 0.0)))
    settle = blend(snap, STANCE, 0.55)
    keys = [(0.0, STANCE), (0.20, ready), (0.55, reach), (0.72, snap), (0.82, snap), (1.05, settle), (1.30, STANCE)]
    return planted(staggered(keys, 1.3, loop=False), legs())


CLIPS: dict[str, tuple[float, str, Callable[[float], Pose]]] = {}
for _suffix, _robed in (("", False), ("_robed", True)):
    CLIPS["restraint_hands_bound" + _suffix] = (8.0, "loop", hands_bound_loop(_robed))
    CLIPS["restraint_struggle_hands" + _suffix] = (1.5, "once", struggle_hands(_robed))
    CLIPS["restraint_tethered" + _suffix] = (10.0, "loop", tethered_loop(_robed))
CLIPS["restraint_struggle_legs"] = (2.3, "once", struggle_legs(False))
CLIPS["restraint_struggle_legs_robed"] = (2.3, "once", struggle_legs(True))
CLIPS["restraint_apply_cuffs"] = (1.3, "once", apply_cuffs())
# 时间线事件（客户端通知）：上铐的右手一合；挣脚铐时蹬出去的脚落回原位。
MARKERS = {"restraint_apply_cuffs": {"0.72": ["grab"]}}
for _suffix in ("", "_robed"):
    MARKERS["restraint_struggle_legs" + _suffix] = {"1.44": ["step_r"], "1.98": ["step_l"]}


INDEX = Path("src/main/resources/assets/kizuna_players_animation/player_anim_index.json")
ARM_CHAIN_R = ["chest", "r_upper_arm", "r_forearm", "r_hand"]
ARM_CHAIN_L = ["chest", "l_upper_arm", "l_forearm", "l_hand"]


def index_entries() -> list[dict]:
    """各段的索引条目。被铐、被拴是生物身上的状态动作，`hand: none` 不镜像；上铐是玩家的使用动作，左撇子整段镜像。"""
    entries = []
    for suffix in ("", "_robed"):
        entries.append({"id": "restraint_hands_bound" + suffix, "mask": "upper", "priority": 8,
                        "blend_in": 0.3, "blend_out": 0.2, "hand": "none", "fpv": False})
        entries.append({"id": "restraint_struggle_hands" + suffix, "mask": "upper", "priority": 12,
                        "blend_in": 0.1, "blend_out": 0.2, "hand": "none", "fpv": False,
                        "phases": [{"id": "wrench", "start": 0.25, "end": 0.55, "chain": ARM_CHAIN_L},
                                   {"id": "yank", "start": 0.70, "end": 1.05, "chain": ARM_CHAIN_R}]})
        entries.append({"id": "restraint_tethered" + suffix, "mask": "upper", "priority": 9,
                        "blend_in": 0.3, "blend_out": 0.2, "hand": "none", "fpv": False})
        entries.append({"id": "restraint_struggle_legs" + suffix, "mask": "full", "priority": 12,
                        "blend_in": 0.1, "blend_out": 0.2, "hand": "none", "fpv": False,
                        "phases": [{"id": "kick_r", "start": 1.00, "end": 1.26,
                                    "chain": ["pelvis", "r_thigh", "r_shin", "r_foot"]},
                                   {"id": "kick_l", "start": 1.52, "end": 1.78,
                                    "chain": ["pelvis", "l_thigh", "l_shin", "l_foot"]}]})
    entries.append({"id": "restraint_apply_cuffs", "mask": "full", "priority": 20, "blend_in": 0.08,
                    "blend_out": 0.2, "hand": "main", "fpv": False,
                    "phases": [{"id": "reach", "start": 0.20, "end": 0.55, "chain": ARM_CHAIN_R}]})
    for entry in entries:
        entry["file"] = f"animations/{entry['id']}.animation.json"
    return entries


def write_index() -> None:
    # 同 id 的替换，没有的追加到末尾；字段顺序照别的条目（id、file 在前）。
    document = json.loads(INDEX.read_text(encoding="utf-8"))
    animations = document["animations"]
    positions = {entry["id"]: index for index, entry in enumerate(animations)}
    for entry in index_entries():
        ordered = {"id": entry["id"], "file": entry["file"]}
        ordered.update({key: value for key, value in entry.items() if key not in ordered})
        if entry["id"] in positions:
            animations[positions[entry["id"]]] = ordered
        else:
            animations.append(ordered)
    INDEX.write_text(json.dumps(document, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--directory", type=Path, default=bbmodel_store.CLASSIC)
    parser.add_argument("--list", action="store_true")
    parser.add_argument("--only", action="append")
    args = parser.parse_args()
    if args.list:
        for name, (length, loop, _) in CLIPS.items():
            print(f"{name:32s} {length:5.2f} s  {loop}")
        return 0
    document = bbmodel_store.load_model(args.directory)
    uuids = bone_uuids(document["outliner"])
    built = []
    for name, (length, loop, track) in CLIPS.items():
        if args.only and name not in args.only:
            continue
        built.append(animation(name, length, loop, track, uuids))
    # 本脚本是 restraint 分组的唯一来源：整组按 CLIPS 重建，删掉的段不会留在文件里。
    kept = [item for item in document["animations"] if bbmodel_store.group_of(item["name"]) != "restraint"]
    if args.only:
        rebuilt = {item["name"] for item in built}
        kept = [item for item in document["animations"] if item["name"] not in rebuilt]
    document["animations"] = kept + built
    write_index()
    for path in bbmodel_store.save_model(args.directory, document):
        print(f"写入 {path}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
