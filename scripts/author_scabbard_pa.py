#!/usr/bin/env python3
"""剑冢守墓人的剑鞘与磨石（Story、Human 附属）的动作：系鞘、解鞘、过肩拔剑，磨剑、磨石打滑。
剑鞘斜背（用户 12-08 改）：右肩到左腰，剑柄在右肩后上方。

每段都是自己的关键姿势，不借别的剪辑（系鞘和解鞘不是一段倒放：系鞘先把鞘甩上肩、再在胸前扣搭扣勒紧、
最后过肩拍一下剑柄；解鞘先解搭扣一扯，再过肩握鞘口、把鞘从背后绕到身前托着看）。骨架、采样、错峰、钉脚这些工具照 author_restraint_pa.py；
关键姿势是本文件的数据。按 30 Hz 采样成线性关键帧写进 `scabbard` 分组，再由导出器生成打包 JSON。
只有玩家骨架版：这几段只给玩家用。

用法：
    python3 scripts/author_scabbard_pa.py            # 生成并写回 scabbard 分组
    python3 scripts/author_scabbard_pa.py --list     # 列出各段时长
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

NAMESPACE = uuid.UUID("5d0c8f6e-2b7a-4c1e-8a3f-6e9b1d2c4a70")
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
        # 膝从全直起步时 min(0, …) 截断让小腿那一列雅可比为零、永远弯不下去：先给一点屈，解算自己会回到该在的角度。
        params[2] = min(params[2], -1.0)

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
# 右臂 y 负（前臂屈时）往身体中线摆、z 正往中线收（实测，见下面系鞘段前的说明；左臂取反号）。胯位移为像素。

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


FINGER_WINDOW = 0.12
FINGER_TAPS = 9


def soft_fingers(track: Callable[[float], Pose], length: float) -> Callable[[float], Pose]:
    """手指、拇指单独做一次滑动平均：手指骨短、错峰晚，直接跟着关键姿势走角加加速度会超门禁。
    窗口在两头收到 0，首末帧仍是站姿。"""
    def at(t: float) -> Pose:
        out = track(t)
        half = min(FINGER_WINDOW, t, length - t)
        if half <= 0:
            return out
        samples = [track(t - half + 2 * half * i / (FINGER_TAPS - 1)) for i in range(FINGER_TAPS)]
        for bone in out:
            if "_fingers" in bone or "_thumb" in bone:
                out[bone] = tuple(sum(sample.get(bone, (0.0, 0.0, 0.0))[k] for sample in samples) / FINGER_TAPS
                                  for k in range(3))
        return out
    return at


# ---- 共用的站姿：零姿势（各段首末帧都是它，接回 Human 的待机）。----
STAND = pose()


def hand_fist(side: str, curl: float = 1.0) -> Pose:
    """握拳：手指卷起（右手 z 正、左手 z 负）。curl 0..1。"""
    sign = 1.0 if side == "r" else -1.0
    return {f"{side}_thumb": (6.0, 0.0, sign * 30.0 * curl), f"{side}_fingers_a": (0.0, 0.0, sign * 56.0 * curl),
            f"{side}_fingers_b": (0.0, 0.0, sign * 62.0 * curl)}


def hand_pinch(side: str) -> Pose:
    """捏住绳头：拇指压过来、两节手指半卷。"""
    sign = 1.0 if side == "r" else -1.0
    return {f"{side}_thumb": (14.0, 0.0, sign * 46.0), f"{side}_fingers_a": (0.0, 0.0, sign * 40.0),
            f"{side}_fingers_b": (0.0, 0.0, sign * 58.0)}


def wind_up(target: Pose, bones: tuple[str, ...] = ("waist", "chest", "r_upper_arm")) -> Pose:
    """起动前往反方向先回一点（门禁的蓄力：主动作峰值前相对首帧反向至少 3°）：取第一个目标姿势里这几根骨
    转得最多的那个轴，往反向回 max(4°, 15%)。"""
    out: Pose = {}
    for bone in bones:
        value = target.get(bone, (0.0, 0.0, 0.0))
        axis = max(range(3), key=lambda i: abs(value[i]))
        if abs(value[axis]) < 2.0:
            continue
        back = [0.0, 0.0, 0.0]
        back[axis] = -math.copysign(max(4.0, 0.15 * abs(value[axis])), value[axis])
        out[bone] = tuple(back)
    # 手指在回势这一下先卷一半，后面不至于在 0.16 s 里一口气攥满。
    for bone, value in target.items():
        if "_fingers" in bone or "_thumb" in bone:
            out[bone] = tuple(v * 0.5 for v in value)
    return out


# 斜背（用户 12-08 改）：剑鞘挂 chest 骨，右肩→左腰，绑定旋转 z 34°。按清单 binding 算出的模型像素位置：
# 剑柄缠绳约 (-5.9, 27.2, 3.5)、鞘口约 (-4.5, 25.2, 3.5)，鞘尖约 (4.2, 12.3, 3.5)（+x 人的左手边，-z 朝前，+z 背后）。
# 手位由正向运动学反解（与门禁同一套运动学）：右上臂 x 正是往前抬，前臂 x 正是屈肘；胸 y 正是右肩往后拧。
# 过肩够剑柄：上臂前抬约 90°、肘折约 130°，手从肩后上方落到剑柄上。

# ---- 系鞘（2.9 s）：低头，两手把剑鞘横托在胸前；右手提鞘口往右肩后上甩、左手把鞘尖往左腰后送，
# 背带落到右肩；右手回胸前左侧扣搭扣、往右下勒两下，最后过肩拍一下剑柄。----
def don() -> Callable[[float], Pose]:
    look = pose(**{PELVIS_POS: (0.0, -0.32, 0.2)}, head=(22.0, 0.0, 0.0), chest=(8.0, 0.0, 0.0), waist=(3.0, 0.0, 0.0))
    hold = {**pose(**{PELVIS_POS: (0.0, -0.48, 0.3)}, head=(20.0, 0.0, 0.0), chest=(8.0, 0.0, 0.0), waist=(3.0, 0.0, 0.0),
                   r_upper_arm=(-4.0, -14.5, 7.0), r_forearm=(72.6, 0.0, 0.0), r_hand=(0.0, -6.0, 0.0),
                   l_upper_arm=(-4.0, 14.5, -7.0), l_forearm=(72.6, 0.0, 0.0), l_hand=(0.0, 6.0, 0.0)),
            **hand_fist("r", 0.8), **hand_fist("l", 0.8)}
    # 甩上肩：胸往右后拧（右肩让开），右臂过肩，左手到左腰后托鞘尖；头往左让开右手、低头看左腰。
    swing = {**pose(**{PELVIS_POS: (1.2, -0.24, 0.4)}, head=(4.0, -8.0, 0.0), chest=(-4.0, 12.0, 0.0), waist=(-2.0, 6.0, 0.0),
                    pelvis=(0.0, 4.0, -3.0),
                    r_upper_arm=(90.8, 11.5, 0.2), r_forearm=(128.0, 0.0, 0.0), r_hand=(-10.0, 0.0, 0.0),
                    l_upper_arm=(-30.0, 0.0, 12.0), l_forearm=(8.0, 0.0, 0.0), l_hand=(0.0, 0.0, -6.0)),
             **hand_fist("r"), **hand_fist("l", 0.7)}
    raise_ = blend(hold, swing, 0.5)
    # 松手：右手先往右外让到头侧 (-9.5, 26, 0.5)，离开后脑。
    settle = {**blend(swing, pose(), 0.15), "r_upper_arm": (34.1, 52.6, -10.1), "r_forearm": (114.5, 0.0, 0.0)}
    # 手从肩后绕回胸前时先到右前方 (-8.5, 22, -6.5)，不从脸前擦过。
    come_round = {**pose(**{PELVIS_POS: (0.4, -0.32, 0.0)}, head=(10.0, 4.0, 0.0), chest=(2.0, 2.0, 0.0), waist=(1.0, 1.0, 0.0),
                         r_upper_arm=(20.6, 15.7, -10.0), r_forearm=(84.9, 0.0, 0.0), r_hand=(0.0, -10.0, 0.0),
                         l_upper_arm=(-20.0, 0.0, 8.0), l_forearm=(30.0, 0.0, 0.0)),
                  **hand_pinch("r"), **hand_fist("l", 0.7)}
    # 扣搭扣：右手到胸前左侧 (1.5, 19, -3.6)，左手按住左腰的背带下端，低头看。
    buckle = {**pose(**{PELVIS_POS: (-0.4, -0.48, 0.2)}, head=(24.0, -8.0, 0.0), chest=(6.0, -6.0, 0.0), waist=(2.0, -2.0, 0.0),
                     r_upper_arm=(35.0, -54.4, -37.7), r_forearm=(91.9, 0.0, 0.0), r_hand=(0.0, -10.0, 0.0),
                     l_upper_arm=(-41.1, -5.0, -5.4), l_forearm=(87.7, 0.0, 0.0), l_hand=(0.0, 6.0, 0.0)),
              **hand_pinch("r"), **hand_fist("l", 0.7)}
    # 勒紧：右手往右下拽到 (-2, 15, -4.8)。
    cinch = {**pose(**{PELVIS_POS: (-1.2, -0.64, 0.3)}, head=(16.0, -2.0, 0.0), chest=(8.0, -2.0, 0.0), waist=(4.0, 0.0, 0.0),
                    pelvis=(0.0, -3.0, 3.0),
                    r_upper_arm=(25.0, -44.9, -29.3), r_forearm=(47.2, 0.0, 0.0), r_hand=(0.0, -6.0, 0.0),
                    l_upper_arm=(-41.1, -5.0, -5.4), l_forearm=(87.7, 0.0, 0.0), l_hand=(0.0, 6.0, 0.0)),
             **hand_fist("r"), **hand_fist("l", 0.7)}
    cinch_soft = blend(buckle, cinch, 0.55)
    # 过肩拍剑柄 (-6.4, 28.4, 2.4)：抬头，左手放下。
    pat = {**pose(**{PELVIS_POS: (0.8, -0.12, 0.2)}, pelvis=(0.0, 3.0, -2.0), head=(-6.0, 14.0, 0.0), chest=(-4.0, 10.0, 0.0), waist=(-2.0, 4.0, 0.0),
                  r_upper_arm=(109.7, 9.9, 10.3), r_forearm=(108.9, 0.0, 0.0), r_hand=(-16.0, 0.0, 0.0),
                  l_upper_arm=(-4.0, 0.0, 0.0), l_forearm=(10.0, 0.0, 0.0))}
    # 拍完收手：手先往前上方带开，再落回体侧。
    pat_away = pose(**{PELVIS_POS: (0.3, -0.16, 0.0)}, head=(0.0, 6.0, 0.0), chest=(-1.0, 4.0, 0.0), waist=(0.0, 2.0, 0.0),
                    r_upper_arm=(52.0, 4.0, 4.0), r_forearm=(48.0, 0.0, 0.0), r_hand=(-6.0, 0.0, 0.0))
    keys = [(0.0, STAND), (0.12, wind_up(hold)), (0.34, look), (0.52, hold), (0.78, raise_), (1.02, swing),
            (1.18, settle), (1.34, come_round), (1.60, buckle), (1.76, cinch), (1.88, cinch_soft),
            (2.00, cinch), (2.34, pat), (2.44, pat), (2.64, pat_away), (2.90, STAND)]
    return planted(soft_fingers(staggered(keys, 2.9, loop=False), 2.9), legs())


# ---- 解鞘（2.0 s）：右手到胸前左侧解搭扣、往右外一扯；右手过肩握住鞘口、左手到左腰后托鞘尖，
# 两手把剑鞘从背后绕到身前横托着，低头看一眼，放下。----
def doff() -> Callable[[float], Pose]:
    glance = pose(head=(20.0, -6.0, 0.0), chest=(6.0, -4.0, 0.0))
    find = {**pose(**{PELVIS_POS: (-0.3, -0.36, 0.2)}, head=(22.0, -8.0, 0.0), chest=(6.0, -6.0, 0.0), waist=(2.0, -2.0, 0.0),
                   r_upper_arm=(35.0, -54.4, -37.7), r_forearm=(91.9, 0.0, 0.0), r_hand=(0.0, -10.0, 0.0)),
            **hand_pinch("r")}
    # 一扯：右手甩到右前外 (-8.5, 16, -5)，胸往右拧。
    yank = {**pose(**{PELVIS_POS: (-1.3, -0.52, 0.3)}, head=(10.0, 8.0, 0.0), chest=(4.0, 10.0, 0.0), waist=(2.0, 6.0, 0.0),
                   pelvis=(0.0, 3.0, 3.0),
                   r_upper_arm=(24.9, 1.3, -5.5), r_forearm=(28.5, 0.0, 0.0), r_hand=(0.0, 0.0, -10.0)),
            **hand_fist("r")}
    # 握鞘：右手过肩握鞘口，左手到左腰后托鞘尖。
    grip = {**pose(**{PELVIS_POS: (1.0, -0.24, 0.4)}, head=(-4.0, 16.0, 0.0), chest=(-4.0, 12.0, 0.0), waist=(-2.0, 6.0, 0.0),
                   pelvis=(0.0, 4.0, -3.0),
                   r_upper_arm=(90.8, 11.5, 0.2), r_forearm=(126.0, 0.0, 0.0), r_hand=(-10.0, 0.0, 0.0),
                   l_upper_arm=(-30.0, 0.0, 12.0), l_forearm=(8.0, 0.0, 0.0), l_hand=(0.0, 0.0, -6.0)),
            **hand_fist("r"), **hand_fist("l", 0.7)}
    # 绕到身前：右手 (-3, 20, -7)、左手 (4, 15, -6)，低头看。
    lift = {**pose(**{PELVIS_POS: (0.0, -0.72, 0.5)}, head=(20.0, 0.0, 0.0), chest=(6.0, 0.0, 0.0),
                   r_upper_arm=(4.3, -20.3, 9.0), r_forearm=(84.9, 0.0, 0.0), r_hand=(0.0, -8.0, 0.0),
                   l_upper_arm=(6.6, 7.2, -9.8), l_forearm=(40.1, 0.0, 0.0), l_hand=(0.0, 8.0, 0.0)),
            **hand_fist("r"), **hand_fist("l")}
    # 回势：腰、胸、右臂往找搭扣的反向先回一点，肘、腕也先往反向松一下（门禁蓄力要求每根都有）。
    prep = add(wind_up(find), pose(waist=(0.0, 4.0, 0.0), r_forearm=(-5.0, 0.0, 0.0), r_hand=(0.0, 5.0, 0.0)))
    keys = [(0.0, STAND), (0.10, prep), (0.24, glance), (0.52, find), (0.78, yank), (1.10, grip),
            (1.44, lift), (1.60, lift), (2.00, STAND)]
    return planted(soft_fingers(staggered(keys, 2.0, loop=False), 2.0), legs())


# ---- 拔剑（1.0 s，20 tick）：右手过肩握剑柄、左手到左腰后把鞘尖往下压；右臂顺鞘往右上方抽、再往前翻，
# 剑出鞘落到持剑位。----
def draw() -> Callable[[float], Pose]:
    reach = {**pose(**{PELVIS_POS: (1.0, -0.28, 0.5)}, head=(-4.0, 14.0, 0.0), chest=(-6.0, 12.0, 0.0), waist=(-2.0, 6.0, 0.0),
                    pelvis=(0.0, 4.0, -3.0),
                    r_upper_arm=(92.2, 8.8, 12.2), r_forearm=(128.0, 0.0, 0.0), r_hand=(-10.0, 0.0, 0.0),
                    l_upper_arm=(-30.0, 0.0, 12.0), l_forearm=(8.0, 0.0, 0.0), l_hand=(0.0, 0.0, -6.0)),
             **hand_fist("r"), **hand_fist("l", 0.6)}
    # 抽出：右手到右前上方 (-7, 29, -6)，胸回拧；左手把鞘尖往后下压 (4.8, 12.3, 4.4)。
    pull = {**pose(**{PELVIS_POS: (-1.0, -0.56, -0.4)}, head=(-2.0, -4.0, 0.0), chest=(4.0, -8.0, 0.0), waist=(2.0, -4.0, 0.0),
                   pelvis=(0.0, -2.0, 3.0),
                   r_upper_arm=(64.4, 45.6, -41.4), r_forearm=(74.0, 0.0, 0.0), r_hand=(-10.0, 0.0, 0.0),
                   l_upper_arm=(-24.0, 0.0, 14.0), l_forearm=(6.0, 0.0, 0.0), l_hand=(0.0, 0.0, -4.0)),
            **hand_fist("r"), **hand_fist("l", 0.6)}
    # 持剑位：上臂前抬约 20°（原版持物），前臂微屈。
    ready = pose(**{PELVIS_POS: (-0.2, -0.28, 0.0)}, r_upper_arm=(20.0, 0.0, -4.0), r_forearm=(12.0, 0.0, 0.0), **hand_fist("r"))
    # 起手先把肘抬起来（前臂还没全折），手再从肩后落到剑柄上，前臂角速度不超门禁。
    lift_elbow = blend(STAND, reach, 0.6)
    keys = [(0.0, STAND), (0.10, wind_up(reach)), (0.34, lift_elbow), (0.50, reach), (0.70, pull), (0.84, blend(pull, ready, 0.6)),
            (1.00, ready)]
    return planted(soft_fingers(staggered(keys, 1.0, loop=False), 1.0), legs())


# ---- 磨剑（2.4 s，四下）：右手横握剑在胸前、剑身往左平伸，左手捏磨石从剑根推到剑尖、抬起收回再推。----
def grind_hold() -> Pose:
    # 半蹲：胯往下沉、往后坐，上身前倾压在剑上。
    return pose(head=(18.0, 6.0, 0.0), chest=(10.0, 2.0, 0.0), waist=(10.0, 0.0, 0.0),
                pelvis=(6.0, 3.0, 0.0),
                r_upper_arm=(36.0, -30.0, -8.0), r_forearm=(58.0, 0.0, 0.0), r_hand=(0.0, -60.0, 10.0),
                **hand_fist("r"))


STROKE = 0.6
SQUAT_DROP = -2.6
SQUAT_BACK = 2.4


def squat(down: tuple[float, float], up: tuple[float, float], drop: float = SQUAT_DROP,
          back: float = SQUAT_BACK) -> Callable[[float], Pose]:
    """半蹲层：胯在 down 段里慢慢沉下去、往后坐，在 up 段里起来。两脚钉着，膝由钉脚解算弯下去；
    沉得太快膝的角速度会过门禁，所以单独成层、比手上的动作慢。"""
    def at(t: float) -> Pose:
        if t <= down[0] or t >= up[1]:
            w = 0.0
        elif t < down[1]:
            w = ease((t - down[0]) / (down[1] - down[0]))
        elif t > up[0]:
            w = 1.0 - ease((t - up[0]) / (up[1] - up[0]))
        else:
            w = 1.0
        return {PELVIS_POS: (0.0, drop * w, back * w)}
    return at
STROKES = 4


def grind() -> Callable[[float], Pose]:
    hold = grind_hold()
    # 左手在剑根（离身近、偏右）→ 推到剑尖（往左外、往前）。磨石平压，手腕不翻。
    root = pose(l_upper_arm=(34.0, 26.0, 4.0), l_forearm=(64.0, 0.0, 0.0), l_hand=(0.0, -10.0, 0.0),
                **hand_pinch("l"))
    tip = pose(l_upper_arm=(44.0, -4.0, -18.0), l_forearm=(38.0, 0.0, 0.0), l_hand=(0.0, -16.0, 6.0),
               chest=(0.0, -4.0, 0.0), pelvis=(0.0, -2.0, 2.0), **{PELVIS_POS: (0.6, -0.3, -0.2)}, **hand_pinch("l"))
    lifted = add(root, pose(l_upper_arm=(8.0, 0.0, 4.0), l_hand=(-10.0, 0.0, 0.0)))
    keys = [(0.0, STAND), (0.08, wind_up(hold)), (0.24, add(hold, root))]  # 下蹲跟着起手一起走
    t = 0.24
    stroke = (2.4 - 0.24 - 0.30) / STROKES
    for index in range(STROKES):
        # 推 0.6 份、提回 0.4 份；第三下推得重（胸跟着往前压）。
        press = add(hold, tip) if index != 2 else add(add(hold, tip), pose(chest=(4.0, 0.0, 0.0), r_forearm=(-4.0, 0.0, 0.0)))
        keys.append((t + stroke * 0.6, press))
        keys.append((t + stroke * 0.85, add(hold, lifted)))
        keys.append((t + stroke, add(hold, root)))
        t += stroke
    keys.append((2.4, STAND))
    return planted(soft_fingers(layered(staggered(keys, 2.4, loop=False), breathing(1.2, 0.8, 2.4),
                                        squat((0.0, 0.80), (1.86, 2.4))), 2.4), legs())


# ---- 打滑（1.2 s）：起势同磨剑，推到一半磨石从刃口滑出去，左手往外下方一冲、整个人往后一缩，甩甩左手，收势。----
def slip() -> Callable[[float], Pose]:
    hold = grind_hold()
    root = pose(l_upper_arm=(40.0, 26.0, 4.0), l_forearm=(64.0, 0.0, 0.0), l_hand=(0.0, -10.0, 0.0),
                **hand_pinch("l"))
    mid = pose(l_upper_arm=(40.0, 10.0, -6.0), l_forearm=(52.0, 0.0, 0.0), l_hand=(0.0, -12.0, 2.0), **hand_pinch("l"))
    root = add(root, pose(pelvis=(3.0, 3.0, 0.0)))  # 与磨剑同一半蹲
    # 滑出：左手往左下方冲出去，手指张开；右手一抖往上；胸往后仰、头一缩。
    skid = pose(**{PELVIS_POS: (0.8, 0.0, 1.0)}, head=(-6.0, 10.0, 0.0), chest=(-6.0, -6.0, 0.0), waist=(-2.0, 0.0, 0.0),
                pelvis=(-4.0, -3.0, 3.0),
                r_upper_arm=(42.0, -24.0, -4.0), r_forearm=(70.0, 0.0, 0.0), r_hand=(-12.0, -60.0, 10.0),
                l_upper_arm=(34.0, -10.0, -42.0), l_forearm=(18.0, 0.0, 0.0), l_hand=(18.0, -10.0, 20.0),
                l_thumb=(6.0, 0.0, -14.0), l_fingers_a=(0.0, 0.0, -16.0), l_fingers_b=(0.0, 0.0, -20.0),
                **hand_fist("r"))
    shake_a = add(skid, pose(l_forearm=(16.0, 0.0, 0.0), l_hand=(-14.0, 0.0, 0.0), head=(18.0, 0.0, 0.0),
                             chest=(6.0, 0.0, 0.0)))
    shake_b = add(skid, pose(l_forearm=(8.0, 0.0, 0.0), l_hand=(10.0, 0.0, 0.0), head=(18.0, 0.0, 0.0),
                             chest=(6.0, 0.0, 0.0)))
    settle = add(blend(skid, STAND, 0.45), pose(l_upper_arm=(0.0, 0.0, 10.0), head=(4.0, 0.0, 0.0)))
    # 胯在收势前就挪回两脚中间，最后 0.16 s 里只剩手臂回位。
    settle[PELVIS_POS] = (0.1, 0.0, 0.1)
    # 右前臂、手腕在回势这一下就先屈一部分：起手慢些，最快的一下留给打滑后的收回。
    early = add(wind_up(hold), pose(r_forearm=(22.0, 0.0, 0.0), r_hand=(0.0, -22.0, 4.0)))
    keys = [(0.0, STAND), (0.08, early), (0.30, add(hold, root)), (0.40, add(hold, mid)), (0.56, skid),
            (0.70, shake_a), (0.80, shake_b), (0.90, shake_a), (1.04, settle), (1.2, STAND)]
    return planted(soft_fingers(layered(staggered(keys, 1.2, loop=False),
                                        squat((0.0, 0.50), (0.56, 1.2), drop=-1.2, back=0.6)), 1.2), legs())


CLIPS: dict[str, tuple[float, str, Callable[[float], Pose]]] = {
    name: (length, loop, track) for name, (length, loop, track) in {
        "grave_scabbard_don": (2.9, "once", don()),
        "grave_scabbard_doff": (2.0, "once", doff()),
        "grave_scabbard_draw": (1.0, "once", draw()),
        "whetstone_grind": (2.4, "once", grind()),
        "whetstone_slip": (1.2, "once", slip()),
    }.items()
}
# 时间线事件（只能用 AnimationClip.EVENTS 里已有的名字）：系鞘勒紧 grab、拍剑柄挂好 equip；解鞘扯开结 release；
# 拔剑出鞘 equip；磨剑每一下推到剑尖 rub；打滑那一下磨石脱手 release。
MARKERS = {
    "grave_scabbard_don": {"1.76": ["grab"], "2.34": ["equip"]},
    "grave_scabbard_doff": {"0.78": ["release"]},
    "grave_scabbard_draw": {"0.70": ["equip"]},
    "whetstone_slip": {"0.56": ["release"]},
}
MARKERS["whetstone_grind"] = {f"{0.24 + (2.4 - 0.54) / STROKES * (i + 0.6):.2f}": ["rub"] for i in range(STROKES)}


INDEX = Path("src/main/resources/assets/kizuna_players_animation/player_anim_index.json")
ARM_CHAIN_R = ["chest", "r_upper_arm", "r_forearm", "r_hand"]
ARM_CHAIN_L = ["chest", "l_upper_arm", "l_forearm", "l_hand"]


def index_entries() -> list[dict]:
    """系鞘、解鞘、拔剑、磨剑、打滑都是玩家的使用动作：`hand: main`，左撇子整段镜像（鞘随之从左肩斜到右腰）。
    站着做时全身生效（系鞘、拔剑挪重心，磨剑半蹲）；走动中也能做：`mask: full` 加 `upper_while_moving`，
    移动底层上只取上身、腿听底层（orch 12-10 要求补腿后由 `upper` 改来）。"""
    entries = [
        {"id": "grave_scabbard_don", "mask": "full", "upper_while_moving": True, "priority": 14, "blend_in": 0.12, "blend_out": 0.2,
         "hand": "main", "fpv": False,
         "phases": [{"id": "cinch", "start": 1.60, "end": 2.00, "chain": ARM_CHAIN_R}]},
        {"id": "grave_scabbard_doff", "mask": "full", "upper_while_moving": True, "priority": 14, "blend_in": 0.12, "blend_out": 0.2,
         "hand": "main", "fpv": False,
         "phases": [{"id": "untie", "start": 0.52, "end": 0.78, "chain": ARM_CHAIN_R},
                    {"id": "lift", "start": 1.10, "end": 1.44, "chain": ARM_CHAIN_L}]},
        {"id": "grave_scabbard_draw", "mask": "full", "upper_while_moving": True, "priority": 18, "blend_in": 0.06, "blend_out": 0.15,
         "hand": "main", "fpv": False,
         "phases": [{"id": "unsheathe", "start": 0.50, "end": 0.70, "chain": ARM_CHAIN_R}]},
        {"id": "whetstone_grind", "mask": "full", "upper_while_moving": True, "priority": 14, "blend_in": 0.12, "blend_out": 0.2,
         "hand": "main", "fpv": False},
        {"id": "whetstone_slip", "mask": "full", "upper_while_moving": True, "priority": 16, "blend_in": 0.08, "blend_out": 0.2,
         "hand": "main", "fpv": False,
         "phases": [{"id": "slip", "start": 0.40, "end": 0.66, "chain": ARM_CHAIN_L}]},
    ]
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
    args = parser.parse_args()
    if args.list:
        for name, (length, loop, _) in CLIPS.items():
            print(f"{name:32s} {length:5.2f} s  {loop}  {MARKERS.get(name, {})}")
        return 0
    document = bbmodel_store.load_model(args.directory)
    uuids = bone_uuids(document["outliner"])
    built = [animation(name, length, loop, track, uuids) for name, (length, loop, track) in CLIPS.items()]
    # 本脚本是 scabbard 分组的唯一来源：整组按 CLIPS 重建。
    kept = [item for item in document["animations"] if bbmodel_store.group_of(item["name"]) != "scabbard"]
    document["animations"] = kept + built
    write_index()
    for path in bbmodel_store.save_model(args.directory, document):
        print(f"写入 {path}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
