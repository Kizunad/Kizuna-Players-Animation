#!/usr/bin/env python3
"""BS3D 快捷栏（Quickbar 附属）七种挂件各自的取用动作：剑匣、弓、弩、工具套、食物囊、医药匣、背枪带。

每段都是自己的关键姿势和路线，不借别的剪辑，也不借守墓人剑鞘的拔剑：
- 剑匣：沉身回肩，过肩握柄，整臂从头顶抡一个大弧劈到身前低位，左掌前推护身；
- 弓：左手过左肩握上弓臂往上一托，低头让出肩来，右手伸到左肩前接过弓，从脸前带开往前一撑；
- 弩：弩重，屈膝往右后探，右手从后腰抄住弩托，从胁下抡到身前，左手托住弩臂一沉；
- 工具套：往右侧屈身，右手到大腿外侧拨开扣带、抽出工具柄，顺势往上一抛接稳；
- 食物囊：左手到左胯掀囊口掏，低头看，捧到腹前递给右手，右手掂一下；
- 医药匣：左上臂往里拧，把匣口转到身前；右肩前送，右手绕过胸前拨开匣盖，捏出药举到眼前看一眼。
- 背枪带：右手反手过右肩握住杆子，挺胸往上一拔、举过头顶；杆子往前放平时左手从下面接住前段，
  两手一前一后压成中平，沉胯站定。

正负号（别再写反）：躯干和头的 x 负数是前俯、低头，正数是后仰、抬头；y 正数往右转，z 正数往右歪；
上臂 x 正数是往前抬，前臂 x 正数是屈肘。和 MotionBricks 那边的约定一样。

骨架、采样、错峰、钉脚用 author_scabbard_pa.py 的工具；手往哪儿去由本文件给像素坐标，臂角反解。
本脚本是 `accessory_draw` 分组的唯一来源。

用法：
    python3 scripts/author_accessory_draw_pa.py            # 生成并写回分组和索引
    python3 scripts/author_accessory_draw_pa.py --list     # 列出各段时长
"""
from __future__ import annotations

import argparse
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
import author_scabbard_pa as kit  # noqa: E402
import animation_analysis as kin  # noqa: E402
import bbmodel_store  # noqa: E402
from author_scabbard_pa import PELVIS_POS, STAND, blend, hand_fist, hand_pinch, pose, wind_up  # noqa: E402

GROUP = "accessory_draw"
ARM_STEPS = 60
# 手离提示角每偏 1° 折合的像素代价：够得着时几乎只看落点，够不着时不把肩肘拧到极限。
HINT_WEIGHT = 0.004
# 掌心在腕下 2 像素（手的旋转中心在腕上，手指从那里往下长）。
PALM = (0.0, -2.0, 0.0)


# 挂件在身上的位置，抄 Quickbar 的清单和直挂规则：（绑的骨，偏移像素，绕 x、y、z 的度数）。挂件跟着骨动，落点要按摆好的身子算。
BINDINGS = {
    "sword_case": ("chest", (0.0, -1.5, 2.5), (0.0, 0.0, 34.0)),
    "bow": ("chest", (0.0, -2.0, 6.0), (14.0, -14.0, -79.0)),
    "crossbow": ("chest", (0.0, -2.0, 6.0), (0.0, 0.0, -10.0)),
    "medicine_case": ("l_upper_arm", (3.1, 1.0, 0.0), (0.0, 0.0, 0.0)),
    "spear_strap": ("chest", (0.0, -1.5, 2.5), (0.0, 0.0, 20.0)),
}


def on_accessory(body: dict, name: str, local: tuple) -> tuple:
    """身子摆成 body 时，挂件 name 模型里 local 那一点（像素）落在哪儿。"""
    model = kit.legs().model
    bone, offset, rotation = BINDINGS[name]
    chain = ("root", "pelvis", "waist", "chest") + ((bone,) if bone != "chest" else ())
    out = kin.Transform()
    for joint in chain:
        shift = body.get(PELVIS_POS, (0.0, 0.0, 0.0)) if joint == "pelvis" else (0.0, 0.0, 0.0)
        out = kin.transform_about(out, model.origins[joint], shift, body.get(joint, (0.0, 0.0, 0.0)))
    x, y, z = kin.mat_point(kin.rotation_matrix(rotation), local)
    pivot = model.origins[bone]
    return tuple(float(v) for v in out.point((pivot[0] + offset[0] + x, pivot[1] + offset[1] + y,
                                              pivot[2] + offset[2] + z)))


def carried(body: dict, bone: str, point: tuple) -> tuple:
    """站直时在 point（模型像素）的那一点，跟着 bone 动到身子摆成 body 时落在哪儿。绑在腿上的先把两脚钉回站姿再算。"""
    legs = kit.legs()
    posed = dict(body)
    if "thigh" in bone:
        side = bone[0]
        posed = legs.plant(posed, side, legs.ankle(STAND, side), legs.foot_matrix(STAND, side))
    out = kin.Transform()
    for joint in ("root", "pelvis", *(() if bone == "pelvis" else (bone,))):
        shift = body.get(PELVIS_POS, (0.0, 0.0, 0.0)) if joint == "pelvis" else (0.0, 0.0, 0.0)
        out = kin.transform_about(out, legs.model.origins[joint], shift, posed.get(joint, (0.0, 0.0, 0.0)))
    return tuple(float(v) for v in out.point(point))


def arm(body: dict, side: str, target: tuple, hint: tuple, wrist: tuple = (0.0, 0.0, 0.0),
        slack: float = 1.5) -> dict:
    """躯干姿势 body 下让 side 手的掌心到 target（模型像素，+x 人物左、-z 身前），返回带上这条手臂的整套姿势。
    hint 是（上臂 x、y、z，前臂 x）的起点，也决定肘往哪边拐；slack 是掌心允许差多少像素（指尖比掌心多伸出 1 像素）。"""
    model = kit.legs().model
    chain = ("root", "pelvis", "waist", "chest")
    upper, fore, hand = f"{side}_upper_arm", f"{side}_forearm", f"{side}_hand"

    def palm(v: np.ndarray) -> np.ndarray:
        out = kin.Transform()
        angles = {**body, upper: tuple(v[:3]), fore: (v[3], 0.0, 0.0), hand: wrist}
        for bone in chain + (upper, fore, hand):
            offset = body.get(PELVIS_POS, (0.0, 0.0, 0.0)) if bone == "pelvis" else (0.0, 0.0, 0.0)
            out = kin.transform_about(out, model.origins[bone], offset, angles.get(bone, (0.0, 0.0, 0.0)))
        origin = model.origins[hand]
        return np.array(out.point(tuple(origin[i] + PALM[i] for i in range(3))))

    start = np.array(hint, dtype=float)
    value = start.copy()
    goal = np.array(target, dtype=float)
    for _ in range(ARM_STEPS):
        here = palm(value)
        residual = np.concatenate([here - goal, HINT_WEIGHT * (value - start)])
        columns = [np.concatenate([(palm(value + 0.1 * np.eye(4)[k]) - here) / 0.1, HINT_WEIGHT * np.eye(4)[k]])
                   for k in range(4)]
        jacobian = np.array(columns).T
        step = np.linalg.solve(jacobian.T @ jacobian + 1e-4 * np.eye(4), -jacobian.T @ residual)
        value = value + np.clip(step, -12.0, 12.0)
        value[3] = min(140.0, max(0.0, value[3]))
    miss = float(np.linalg.norm(palm(value) - goal))
    if miss > slack:
        raise SystemExit(f"{side} 手够不到 {target}，差 {miss:.1f} 像素：{np.round(value, 1)}")
    return {**body, upper: tuple(float(v) for v in value[:3]), fore: (float(value[3]), 0.0, 0.0), hand: wrist}


def clip(keys: list, length: float):
    return kit.planted(kit.soft_fingers(kit.staggered(keys, length, loop=False), length), kit.legs())


# ---- 剑匣（1.25 s，0.64 出匣）。剑柄在右肩后上方约 (-6, 27, 3.5)。
def sword_case():
    body = pose(**{PELVIS_POS: (0.8, -1.3, 0.7)}, pelvis=(0.0, 4.0, 0.0), waist=(3.0, 7.0, 0.0),
                chest=(5.0, 10.0, 0.0), head=(-8.0, -16.0, 0.0))
    reach = arm(arm(body, "r", on_accessory(body, "sword_case", (-0.8, 10.0, 0.0)), (95, 5, 10, 126), (-8.0, 0.0, 0.0)),
                "l", (3.0, 19.0, -9.0), (60, 10, -10, 30), (-30.0, 0.0, 0.0))
    reach.update({**hand_fist("r")})
    rise = blend(STAND, reach, 0.6)
    body = pose(**{PELVIS_POS: (0.2, -0.4, -0.2)}, pelvis=(0.0, 0.0, 0.0), waist=(-2.0, 0.0, 0.0),
                chest=(2.0, -2.0, 0.0), head=(4.0, 0.0, 0.0))
    over = arm(arm(body, "r", (-6.5, 29.3, -3.4), (140, 5, 5, 40), (-6.0, 0.0, 0.0)),
               "l", (4.0, 17.0, -7.0), (40, 10, -10, 50), (-20.0, 0.0, 0.0))
    over.update(hand_fist("r"))
    body = pose(**{PELVIS_POS: (-0.9, -1.3, 0.2)}, pelvis=(0.0, -5.0, 0.0), waist=(-4.0, -7.0, 0.0),
                chest=(-6.0, -12.0, 0.0), head=(4.0, 14.0, 0.0))
    chop = arm(arm(body, "r", (-3.4, 16.0, -8.0), (55, -10, 5, 20), (-12.0, 0.0, 0.0)),
               "l", (7.6, 14.2, 1.0), (-8, 0, -14, 24))
    chop.update(hand_fist("r"))
    ready = pose(**{PELVIS_POS: (-0.2, -0.3, 0.0)}, r_upper_arm=(20.0, 0.0, -4.0), r_forearm=(12.0, 0.0, 0.0),
                 **hand_fist("r"))
    return clip([(0.0, STAND), (0.10, wind_up(reach)), (0.36, rise), (0.52, reach), (0.715, over), (1.025, chop),
                 (1.25, ready)], 1.25)


# ---- 弓（1.35 s，0.68 右手接过弓）。上弓臂从左肩后露出；左手扶着它直到右手接住，弓才离开背。
def bow():
    limb = (-4.6, 6.2, -2.4)  # 掌心在弓臂前面一点，手指往后勾住
    body = pose(**{PELVIS_POS: (-0.9, -0.7, 0.4)}, pelvis=(0.0, -2.0, 0.0), waist=(2.0, -4.0, 0.0),
                chest=(4.0, -6.0, 0.0), head=(-8.0, 14.0, 0.0), r_upper_arm=(-10.0, 0.0, 6.0), r_forearm=(24.0, 0.0, 0.0))
    grab = arm(body, "l", on_accessory(body, "bow", limb), (120, 0, 0, 110), (-8.0, 0.0, 0.0))
    grab.update(hand_fist("l"))
    # 左手托着弓臂不放，缩颈歪头让开左肩，右手横过胸前到左肩前面来接。
    body = pose(**{PELVIS_POS: (-0.4, -1.3, 0.2)}, pelvis=(0.0, -4.0, 0.0), waist=(-5.0, -7.0, 0.0),
                chest=(-8.0, -10.0, 0.0), head=(-12.0, 20.0, -9.0))
    take = arm(arm(body, "l", on_accessory(body, "bow", limb), (120, -25, -10, 110), (-6.0, 0.0, 0.0)),
               "r", (0.6, 20.5, -7.4), (70, -35, 10, 40))
    take.update({**hand_fist("l"), **hand_fist("r")})
    sweep = pose(**{PELVIS_POS: (0.4, -0.7, 0.0)}, pelvis=(0.0, 2.0, 0.0), waist=(-2.0, 3.0, 0.0),
                 chest=(-3.0, 4.0, 0.0), head=(-8.0, -4.0, 0.0), r_upper_arm=(84.0, -14.0, 4.0),
                 r_forearm=(34.0, 0.0, 0.0), r_hand=(-16.0, 0.0, 0.0), l_upper_arm=(84.0, 2.0, -6.0), l_forearm=(78.0, 0.0, 0.0),
                 **hand_fist("r"), **hand_fist("l", 0.5))
    push = pose(**{PELVIS_POS: (-0.6, -0.5, -0.4)}, waist=(0.0, -5.0, 0.0), chest=(2.0, -9.0, 0.0),
                head=(2.0, 10.0, 0.0), r_upper_arm=(74.0, 2.0, 2.0), r_forearm=(6.0, 0.0, 0.0),
                l_upper_arm=(16.0, 0.0, -6.0), l_forearm=(46.0, 0.0, 0.0), **hand_fist("r"), **hand_fist("l", 0.4))
    ready = pose(**{PELVIS_POS: (-0.1, -0.2, 0.0)}, r_upper_arm=(12.0, 0.0, -3.0), r_forearm=(10.0, 0.0, 0.0),
                 **hand_fist("r"))
    gather = {**wind_up(grab, ("waist", "chest", "r_upper_arm")), "l_upper_arm": (-9.0, 0.0, 0.0)}
    return clip([(0.0, STAND), (0.08, gather), (0.50, grab), (0.70, take), (0.94, sweep), (1.14, push),
                 (1.35, ready)], 1.35)


# ---- 弩（1.3 s，0.56 抄住弩托）。弩头朝左肩、弩托在右后腰。
def crossbow():
    body = pose(**{PELVIS_POS: (-1.4, -1.5, 1.4)}, pelvis=(0.0, 10.0, 0.0), waist=(-5.0, 10.0, 0.0),
                chest=(-7.0, 14.0, 0.0), head=(-8.0, 12.0, 0.0))
    scoop = arm(arm(body, "r", on_accessory(body, "crossbow", (-4.9, -4.9, -1.0)), (-40, -10, 4, 40), (10.0, 0.0, 0.0)),
                "l", (5.0, 17.0, -8.0), (45, 5, -5, 40))
    scoop.update(hand_fist("r"))
    heave = {**scoop, PELVIS_POS: (-0.9, -1.0, 0.8)}
    body = pose(**{PELVIS_POS: (0.2, -0.6, 0.0)}, pelvis=(0.0, 2.0, 0.0), waist=(0.0, 2.0, 0.0),
                chest=(3.0, 4.0, 0.0), head=(-4.0, 4.0, 0.0))
    swing = arm(arm(body, "r", (-10.0, 16.5, -2.0), (10, 10, -22, 50)), "l", (3.0, 17.5, -8.5), (48, 10, -8, 42))
    swing.update({**hand_fist("r"), **hand_fist("l", 0.2)})
    body = pose(**{PELVIS_POS: (0.6, -1.25, 0.9)}, pelvis=(0.0, -6.0, 0.0), waist=(-6.0, -6.0, 0.0),
                chest=(-8.0, -9.0, 0.0), head=(-8.0, 10.0, 0.0))
    catch = arm(arm(body, "r", (-4.5, 14.0, -7.0), (20, -8, 4, 62)), "l", (5.0, 16.2, -5.4), (50, 30, -10, 35))
    catch.update({**hand_fist("r"), **hand_fist("l", 0.8)})
    ready = pose(**{PELVIS_POS: (0.0, -0.3, 0.0)}, r_upper_arm=(18.0, 0.0, -3.0), r_forearm=(34.0, 0.0, 0.0),
                 **hand_fist("r"))
    return clip([(0.0, STAND), (0.12, wind_up(scoop)), (0.42, scoop), (0.56, heave), (0.80, swing), (1.02, catch),
                 (1.3, ready)], 1.3)


# ---- 工具套（0.95 s，0.46 抽出）。套在右大腿外侧，柄头约 (-7, 11, -0.5)。
def tool_roll():
    body = pose(**{PELVIS_POS: (1.0, -1.2, 0.8)}, pelvis=(0.0, 0.0, 4.0), waist=(-6.0, 5.0, 6.0),
                chest=(-7.0, 6.0, 8.0), head=(-16.0, 18.0, 4.0))
    flick = arm(arm(body, "r", (-7.2, 12.2, -2.4), (0, 0, -6, 14), (14.0, 0.0, 0.0)),
                "l", (8.5, 14.0, 1.0), (-6, 0, 14, 14))
    flick.update(hand_pinch("r"))
    grip = arm(flick, "r", (-6.2, 12.6, 0.2), (-10, 0, -6, 20), (4.0, 0.0, 0.0))
    grip.update(hand_fist("r"))
    body = pose(**{PELVIS_POS: (-0.5, -0.1, -0.2)}, waist=(2.0, -5.0, -2.0), chest=(4.0, -8.0, -3.0),
                head=(2.0, -2.0, 0.0))
    toss = arm(arm(body, "r", (-8.0, 22.0, -8.0), (60, 5, -8, 75), (-18.0, 0.0, 0.0)),
               "l", (8.0, 13.5, -1.0), (4, 0, 8, 16))
    toss.update(hand_fist("r", 0.8))
    ready = pose(**{PELVIS_POS: (-0.1, -0.4, 0.0)}, r_upper_arm=(16.0, 0.0, -4.0), r_forearm=(22.0, 0.0, 0.0),
                 **hand_fist("r"))
    return clip([(0.0, STAND), (0.10, wind_up(flick)), (0.30, flick), (0.44, grip), (0.68, toss), (0.95, ready)], 0.95)


# ---- 食物囊（1.0 s，0.64 递到右手）。囊在左胯外侧，囊口约 (6.5, 12, -1)。
def food_pouch():
    body = pose(**{PELVIS_POS: (0.9, -0.8, 0.2)}, pelvis=(0.0, -3.0, -2.0), waist=(-7.0, -5.0, -3.0),
                chest=(-7.0, -8.0, -4.0), head=(-24.0, -22.0, 0.0))
    dip = arm(arm(body, "l", (8.0, 13.2, -2.2), (4, 0, 6, 30), (10.0, 0.0, 0.0)),
              "r", (-4.1, 14.9, -5.3), (17, -8, 5, 50))
    dip.update(hand_pinch("l"))
    rummage = arm(dip, "l", (7.8, 13.0, -0.2), (-6, 0, 6, 30), (24.0, 0.0, 0.0))
    rummage.update(hand_fist("l", 0.8))
    body = pose(**{PELVIS_POS: (0.0, -0.4, -0.1)}, waist=(-4.0, 2.0, 0.0), chest=(-7.0, 3.0, 0.0), head=(-26.0, 0.0, 0.0))
    give = arm(arm(body, "l", (1.8, 15.6, -6.6), (28, 35, -12, 62)), "r", (-1.9, 15.2, -6.4), (24, -30, 10, 60))
    give.update({**hand_fist("l", 0.5), **hand_fist("r", 0.7)})
    body = pose(**{PELVIS_POS: (-0.4, -0.2, 0.0)}, waist=(0.0, -2.0, 0.0), chest=(0.0, -4.0, 0.0), head=(-12.0, 8.0, 0.0))
    weigh = arm(arm(body, "r", (-5.5, 18.5, -7.5), (32, 0, 0, 78)), "l", (6.5, 13.0, -2.5), (8, 0, 4, 20))
    weigh.update(hand_fist("r"))
    ready = pose(**{PELVIS_POS: (0.0, -0.1, 0.0)}, r_upper_arm=(14.0, 0.0, -2.0), r_forearm=(26.0, 0.0, 0.0),
                 **hand_fist("r", 0.8))
    return clip([(0.0, STAND), (0.08, wind_up(dip, ("waist", "chest", "l_upper_arm", "r_forearm"))), (0.30, dip), (0.44, rummage),
                 (0.64, give), (0.82, weigh), (1.0, ready)], 1.0)


# ---- 医药匣（1.1 s，0.60 捏出药）。匣在左上臂外侧：左上臂往里拧，匣口转到身前，两边肩头再往前送一点，
# 右手才从胸前绕得过去；这几个角度是以「指尖碰到匣口、手臂不穿胸和头」为条件反解的。
def medicine_case():
    offer = pose(**{PELVIS_POS: (0.6, -0.5, 0.0), "l_upper_arm@pos": (-0.1, -0.2, -1.4)}, pelvis=(0.0, -6.0, 0.0),
                 waist=(-2.0, -7.0, 0.0), chest=(-3.0, -13.0, 0.0), head=(-16.0, -20.0, 0.0),
                 l_upper_arm=(-7.0, 48.0, 16.0), l_forearm=(62.0, 0.0, 0.0), **hand_fist("l", 0.5))
    approach = {**offer, "r_upper_arm": (46.0, -38.0, -8.0), "r_forearm": (62.0, 0.0, 0.0),
                "r_upper_arm@pos": (1.0, 0.1, -1.6)}
    unlatch = {**offer, "r_upper_arm": (78.0, -72.0, -18.0), "r_forearm": (60.0, 0.0, 0.0),
               "r_hand": (6.0, 0.0, 0.0), "r_upper_arm@pos": (2.1, 0.3, -2.5), **hand_pinch("r")}
    pick = {**offer, "r_upper_arm": (80.0, -76.0, -24.0), "r_forearm": (54.0, 0.0, 0.0),
            "r_hand": (-8.0, 0.0, 0.0), "r_upper_arm@pos": (2.1, 0.5, -2.5), **hand_pinch("r")}
    body = pose(**{PELVIS_POS: (-0.5, -0.2, 0.2)}, pelvis=(0.0, 3.0, 0.0), waist=(1.0, 4.0, 0.0),
                chest=(3.0, 6.0, 0.0), head=(4.0, 6.0, -4.0))
    look = arm(arm(body, "r", (-4.5, 21.5, -7.2), (66, -6, 4, 66), (12.0, 0.0, 0.0)),
               "l", (6.5, 14.5, -3.5), (10, 0, 2, 34))
    look.update(hand_pinch("r"))
    ready = pose(**{PELVIS_POS: (0.0, -0.1, 0.0)}, r_upper_arm=(18.0, 0.0, -2.0), r_forearm=(40.0, 0.0, 0.0),
                 **hand_pinch("r"))
    return clip([(0.0, STAND), (0.08, wind_up(approach, ("waist", "chest", "l_upper_arm", "r_upper_arm"))), (0.22, blend(STAND, approach, 0.6)),
                 (0.42, unlatch), (0.60, pick), (0.84, look), (1.1, ready)], 1.1)


# ---- 背枪带（1.65 s，0.82 拔离皮环）。杆子在弓外面一层，从右肩后上方斜到左小腿；握在上皮环上面一点。
# 和剑匣不同：剑匣是过肩抽、整臂抡劈；这里是右臂先往前上举、再反手到右肩后握杆，挺胸往上直拔、举过头顶，
# 杆子越过右肩往前放平，左手从下面接住前段，两手一前一后压成中平，沉胯站定。头往左偏让开右手。
def spear_strap():
    grip = (0.0, 9.0, 4.8)  # 模型里上皮环上面一点的杆子
    body = pose(**{PELVIS_POS: (-0.2, -0.3, 0.1)}, pelvis=(0.0, -2.0, 0.0), waist=(2.0, -2.0, 1.0),
                chest=(3.0, -3.0, 2.0), head=(4.0, -8.0, 0.0))
    raise_ = arm(arm(body, "r", (-6.0, 24.0, -9.0), (90, 0, 10, 30), (-5.0, 0.0, 0.0)),
                 "l", (4.5, 15.0, -5.0), (25, 0, -8, 35), (-10.0, 0.0, 0.0))
    body = pose(**{PELVIS_POS: (-0.4, -0.6, 0.3)}, pelvis=(0.0, -3.0, 0.0), waist=(4.0, -4.0, 2.0),
                chest=(6.0, -6.0, 4.0), head=(0.0, -28.0, -14.0))
    reach = arm(arm(body, "r", a_point(body, grip), (170, 0, 20, 90), (-10.0, 0.0, 0.0)),
                "l", (5.0, 15.3, -5.7), (30, 0, -8, 40), (-10.0, 0.0, 0.0))
    reach.update(hand_fist("r"))
    # 前举到反手握杆之间，上臂往外撇开，前臂从头的右外侧绕过去，不擦着脑袋。
    swing = blend(raise_, reach, 0.5)
    ux, uy, uz = swing["r_upper_arm"]
    swing["r_upper_arm"] = (ux, uy, uz + 30.0)
    body = pose(**{PELVIS_POS: (-0.2, -0.2, 0.1)}, pelvis=(0.0, 0.0, 0.0), waist=(5.0, 2.0, 0.0),
                chest=(8.0, 3.0, 0.0), head=(2.0, -12.0, -12.0))
    pull = arm(arm(body, "r", (-7.0, 30.5, 1.0), (165, 0, 15, 25), (-4.0, 0.0, 0.0)),
               "l", (4.0, 18.0, -8.0), (55, 5, -12, 45), (-15.0, 0.0, 0.0))
    pull.update(hand_fist("r"))
    body = pose(**{PELVIS_POS: (0.1, -0.2, -0.2)}, pelvis=(0.0, 3.0, 0.0), waist=(0.0, 3.0, 0.0),
                chest=(0.0, 4.0, 0.0), head=(6.0, -8.0, 0.0))
    over = arm(arm(body, "r", (-5.5, 29.0, -4.0), (110, -5, 10, 40), (-8.0, 0.0, 0.0)),
               "l", (3.0, 21.0, -8.5), (75, 0, -10, 40), (-5.0, 0.0, 0.0))
    over.update(hand_fist("r"))
    body = pose(**{PELVIS_POS: (0.3, -0.8, -0.3)}, pelvis=(0.0, 5.0, 0.0), waist=(-3.0, 5.0, 0.0),
                chest=(-5.0, 6.0, 0.0), head=(4.0, -10.0, 0.0))
    lay = arm(arm(body, "r", (-5.5, 26.5, -6.5), (80, -10, 10, 40), (-15.0, 0.0, 0.0)),
              "l", (2.5, 19.0, -9.5), (75, -5, -8, 15), (10.0, 0.0, 0.0))
    lay.update({**hand_fist("r"), **hand_fist("l")})
    body = pose(**{PELVIS_POS: (0.4, -1.2, -0.2)}, pelvis=(0.0, 7.0, 0.0), waist=(-3.0, 5.0, 0.0),
                chest=(-4.0, 5.0, 0.0), head=(2.0, -12.0, 0.0))
    guard = arm(arm(body, "r", (-6.0, 18.0, -5.0), (20, 0, 10, 60), (20.0, 0.0, 0.0)),
                "l", (2.0, 17.0, -9.5), (70, -10, -6, 20), (5.0, 0.0, 0.0))
    guard.update({**hand_fist("r"), **hand_fist("l")})
    return clip([(0.0, STAND), (0.28, raise_), (0.47, swing), (0.64, reach),
                 (0.82, pull), (1.00, over), (1.15, lay), (1.46, guard), (1.65, blend(guard, STAND, 0.15))], 1.65)


def a_point(body: dict, local: tuple) -> tuple:
    return on_accessory(body, "spear_strap", local)


# ---- 同侧垂着斜挎包时，工具套挪到右大腿正面、食物囊挪到左前腰（BS3D 清单的 beside_sling）。路线另做，不是老动作挪落点。
# 站直时的位置照 handoff 的 V012-ACCESSORY-SLING-DRAW-CLIPS.md：柄顶约 (-1.4, 14.5, -4)，囊口约 (1.3, 13.6, -3.9)。
# 工具套（腿前，0.95 s，0.46 抽出）：往前送胯、低头看腿，左手按住套口左边，右手从挎包前面绕到腿前握柄，贴着肚子往上直抽，
# 抽到胸前手腕一翻、工具头朝前，落到身前。
def limb(side: str, upper: tuple, fore: float, wrist: tuple = (0.0, 0.0, 0.0)) -> dict:
    return {f"{side}_upper_arm": upper, f"{side}_forearm": (fore, 0.0, 0.0), f"{side}_hand": wrist}


# 这两段的臂角以「掌心到位、前臂和手不进腰胸」为条件反解，所以直接写角度；落点用 carried 核对。
def tool_roll_beside():
    over = pose(**{PELVIS_POS: (0.5, -0.5, -0.6)}, pelvis=(3.0, 2.0, 0.0), waist=(-4.0, 1.0, 0.0),
                chest=(-8.0, 1.0, 0.0), head=(-24.0, 2.0, 0.0), **limb("r", (56.9, -21.2, -24.5), 8.6),
                **limb("l", (56.5, 40.6, 29.8), 8.2, (1.3, 0.5, -20.3)), **hand_pinch("r"), **hand_fist("l", 0.15))
    grip = pose(**{PELVIS_POS: (0.6, -0.6, -0.6)}, pelvis=(3.0, 3.0, 0.0), waist=(-5.0, 1.0, 0.0),
                chest=(-10.0, 2.0, 0.0), head=(-28.0, 0.0, 0.0),
                **limb("r", (65.3, -45.0, -64.0), 44.2, (6.2, -2.3, 20.9)),
                **limb("l", (53.8, 38.1, 28.7), 13.0, (1.3, 0.5, -23.8)), **hand_fist("r"), **hand_fist("l", 0.3))
    pull = pose(**{PELVIS_POS: (0.1, -0.3, -0.2)}, pelvis=(1.0, 1.0, 0.0), waist=(0.0, -2.0, 0.0),
                chest=(-1.0, -3.0, 0.0), head=(-14.0, 3.0, 0.0), **limb("r", (55.1, -15.0, -48.8), 59.5),
                **limb("l", (42.6, 32.9, 20.1), 10.6, (0.0, 0.0, -5.3)), **hand_fist("r"), **hand_fist("l", 0.2))
    ready = pose(**{PELVIS_POS: (-0.1, -0.4, 0.0)}, r_upper_arm=(16.0, 0.0, -4.0), r_forearm=(22.0, 0.0, 0.0),
                 **hand_fist("r"))
    return clip([(0.0, STAND), (0.08, wind_up(over)), (0.28, over), (0.45, grip), (0.69, pull), (0.95, ready)], 0.95)


# 食物囊（左前腰，1.0 s，0.56 掏出）：左手扶住囊口，右手从带子前面横过肚子伸进去，上身左转、低头往里看；
# 掏出来先提到下巴前闻一下，再落到身前。
def food_pouch_beside():
    left = limb("l", (65.3, 35.1, 26.9), 3.8, (0.4, 0.1, -15.9))
    lift = pose(**{PELVIS_POS: (-0.4, -0.8, 0.4)}, pelvis=(0.0, -3.0, 0.0), waist=(-2.0, -7.0, 2.0),
                chest=(-8.0, -10.0, 3.0), head=(-18.0, 4.0, 0.0), **limb("r", (52.0, -28.0, -42.0), 42.0),
                **limb("l", (54.7, 33.2, 20.9), 4.7, (0.0, 0.0, -15.2)), **hand_fist("l", 0.4), **hand_pinch("r"))
    dig = pose(**{PELVIS_POS: (-0.5, -1.0, 0.6)}, pelvis=(0.0, -4.0, 0.0), waist=(-3.0, -9.0, 3.0),
               chest=(-13.0, -14.0, 4.0), head=(-24.0, 6.0, 0.0),
               **limb("r", (68.4, -41.2, -25.2), 2.0, (-2.1, 0.5, 12.5)), **left, **hand_fist("l", 0.5), **hand_pinch("r"))
    scoop = {**dig, "head": (-27.0, 9.0, 3.0), **limb("r", (56.8, -46.5, -59.6), 45.4, (3.3, 0.0, 3.4)), **hand_fist("r", 0.8)}
    sniff = pose(**{PELVIS_POS: (0.1, -0.2, 0.1)}, waist=(0.0, -2.0, 0.0), chest=(1.0, -4.0, 0.0), head=(-10.0, 2.0, 0.0),
                 **limb("r", (59.1, -13.9, -53.0), 62.0, (-8.0, 0.0, 0.0)), **limb("l", (23.2, 4.1, 1.1), 3.7),
                 **hand_fist("r", 0.8), **hand_fist("l", 0.2))
    ready = pose(**{PELVIS_POS: (0.0, -0.1, 0.0)}, r_upper_arm=(14.0, 0.0, -2.0), r_forearm=(26.0, 0.0, 0.0),
                 **hand_fist("r", 0.8))
    return clip([(0.0, STAND), (0.08, wind_up(lift, ("waist", "chest", "r_upper_arm"))), (0.25, lift), (0.41, dig),
                 (0.54, scoop), (0.78, sniff), (1.0, ready)], 1.0)


# 时长（秒）、循环、轨迹、到手时刻（equip）、优先段的手臂链。
CLIPS = {
    "draw_sword_case": (1.25, sword_case, "0.58", (0.74, 1.04, kit.ARM_CHAIN_R)),
    "draw_bow": (1.35, bow, "0.70", (0.70, 0.96, kit.ARM_CHAIN_R)),
    "draw_crossbow": (1.3, crossbow, "0.56", (0.56, 0.88, kit.ARM_CHAIN_R)),
    "draw_tool_roll": (0.95, tool_roll, "0.46", (0.50, 0.66, kit.ARM_CHAIN_R)),
    "draw_food_pouch": (1.0, food_pouch, "0.64", (0.32, 0.64, kit.ARM_CHAIN_L)),
    "draw_tool_roll_beside": (0.95, tool_roll_beside, "0.46", (0.48, 0.70, kit.ARM_CHAIN_R)),
    "draw_food_pouch_beside": (1.0, food_pouch_beside, "0.56", (0.26, 0.50, kit.ARM_CHAIN_R)),
    "draw_medicine_case": (1.1, medicine_case, "0.60", (0.60, 0.84, kit.ARM_CHAIN_R)),
    "draw_spear_strap": (1.65, spear_strap, "0.82", (1.14, 1.65, kit.ARM_CHAIN_R)),
}


def index_entries() -> list[dict]:
    """站着做全身生效，走动中只取上身（同剑鞘那几段）；`hand: main`，左撇子整段镜像。"""
    return [{"id": name, "file": f"animations/{name}.animation.json", "mask": "full", "upper_while_moving": True,
             "priority": 18, "blend_in": 0.06, "blend_out": 0.15, "hand": "main", "fpv": False,
             "phases": [{"id": "draw", "start": start, "end": end, "chain": chain}]}
            for name, (_, _, _, (start, end, chain)) in CLIPS.items()]


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--directory", type=Path, default=bbmodel_store.CLASSIC)
    parser.add_argument("--list", action="store_true")
    args = parser.parse_args()
    if args.list:
        for name, (length, _, equip, _) in CLIPS.items():
            print(f"{name:24s} {length:5.2f} s  equip {equip}")
        return 0
    kit.MARKERS.update({name: {equip: ["equip"]} for name, (_, _, equip, _) in CLIPS.items()})
    document = bbmodel_store.load_model(args.directory)
    uuids = kit.bone_uuids(document["outliner"])
    built = [kit.animation(name, length, "once", build(), uuids) for name, (length, build, _, _) in CLIPS.items()]
    document["animations"] = [item for item in document["animations"]
                              if bbmodel_store.group_of(item["name"]) != GROUP] + built
    kit.index_entries = index_entries
    kit.write_index()
    for path in bbmodel_store.save_model(args.directory, document):
        print(f"写入 {path}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
