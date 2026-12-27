"""四足剪辑门禁（索引里 rig 为 quadruped 或 beast 的条目）。

人形门禁 analyze_animation.py 按人体量：两脚支撑、肘膝腕颈腰胸。四足另立一套档案，读本仓 models/quadruped/<名>.bbmodel
（由 scripts/geo_to_bbmodel.py 从生物附属的几何转来），每段剪辑查：

- 关节角度：每根骨局部转角不超过上限；前腿膝向后折、后腿跗向前折，反折超过 10° 即拦；球节（蹄）屈向后，
  负重时往前背屈容到 35°。
- 有蹄骨的（马科：<侧>_<腿>_hoof 骨上有方块）腿是四节：上段、下段、管骨（foot）、蹄。蹄骨着地，弯折方向按马的关节另列
  （HOOFED_BEND_DIRECTION）；没有蹄骨或蹄骨是空骨的照旧用 foot 着地。
- 着地：蹄底不穿地；着地的蹄不滑；蹄子不许悬在地面上方一点点停着（飘蹄）；四蹄全离地只许在索引声明的 airborne_windows 里。
- 平衡：重心（各方块按体积）落在着地蹄底面围成的凸包里（留 BALANCE_MARGIN_PX）；腾空窗口里不查；索引声明的
  unbalanced_windows（立起、扑落这类靠冲量的瞬间，至多两段、每段 ≤ 0.3 s）里不查。
- 走跑循环：索引写 ground_speed_px_s（剪辑原速对应的前进速度），着地的蹄就按「地面以这个速度往后走」量滑步；
  重心改成落在一整圈里着过地的蹄底围成的面里（行进中的平衡靠下一步接住，不是每帧静止站稳）。
- 倒地：索引写 fall_window（[开始失去支撑, 躺稳]，至多 0.8 s，只给停在末帧的剪辑）。窗口里不查蹄子支撑和重心；躺稳以后改查
  整个身子：胸或胯贴着地，重心落在所有贴地方块围成的面里。这种条目全程查每一块方块都不穿地，不只查蹄子。
- 躺着：索引写 lying_window（[0, 结束]，从头躺起；循环剪辑要写满整段，停在末帧的不收）。窗口里不查蹄子，按「躺稳以后」查：
  方块不穿地、胸或胯贴地、重心在贴地面里（unbalanced_windows 照样豁免，翻身用）；出了窗口照常查蹄子和重心。给卧着喘、从地上爬起来这类用。
- 起势和跟随、峰值先后、多轴、曲线不许按比例复制、角速度和角加加速度、循环接缝：同人形门禁（后几项直接调用人形门禁的实现）。
- 穿模：不是父子的两根骨，方块两两求定向盒相交深度，减去静止姿态本来就有的重叠后，超过容差即拦（同父的兄弟骨放宽到
  JOINT_OVERLAP_PX）。父子骨在关节处弯折必然互压，腿顶插在所挂躯干块里（肩窝、髋窝），这两种不算。

用法：python3 scripts/analyze_quadruped.py --model models/quadruped/ravager.bbmodel <动画 ID ...>
没有 ID 时查索引里全部四足条目（Gradle 的 checkQuadrupedGates 就这么跑）。
"""
from __future__ import annotations

import argparse
import json
import math
import sys
from pathlib import Path
from typing import Any

from animation_analysis import AnimationSampler, SkeletonModel, Transform, load_json, sample_times
from analyze_animation import (EFFECTIVE_ROTATION_DEG, MIN_PREPARATION_FOLLOW_RATIO, MULTI_AXIS_ROTATION_DEG,
                               MIN_MULTI_AXIS_BONES, _cube_obb, _directional_peak, _motion_series,
                               anti_forgery_correlation_gates, bone_local_values, cycle_gates, effective_bones,
                               vec_range, velocity_gates)

HZ = 60
# 走兽骨架（beast）是骨更多的四足，同一套门禁。
RIGS = ("quadruped", "beast")
# 各骨局部转角上限（度，任一轴绝对值）。劫掠兽原版吼叫张嘴到 90°。
ANGLE_LIMITS = {
    "root": 360.0, "hips": 35.0, "chest": 40.0, "neck": 50.0, "head": 60.0, "jaw": 90.0,
    "ear": 70.0, "tail_a": 70.0, "tail_b": 70.0,
    "fore_upper": 75.0, "hind_upper": 75.0, "fore_lower": 110.0, "hind_lower": 110.0,
    "fore_foot": 80.0, "hind_foot": 80.0,
    # 马科多出来的骨：颈上半节、蹄（球节）、尾梢。腕、飞节收腿时折得比趾行兽的踝大，见 HOOFED_ANGLE_LIMITS。
    "neck_b": 40.0, "fore_hoof": 80.0, "hind_hoof": 80.0, "tail_c": 70.0,
}
HOOFED_ANGLE_LIMITS = {"fore_foot": 110.0, "hind_foot": 100.0}
# 关节本来的弯折方向：-1 = 下段向后（+Z，头朝 -Z）折，+1 = 向前折。键是关节下面那一段的骨。
BEND_DIRECTION = {"fore_lower": -1, "hind_lower": +1, "fore_foot": -1, "hind_foot": -1}
# 四节腿的弯折方向：肘 +1、腕 -1；膝 -1、飞节 +1；球节都是 -1。
HOOFED_BEND_DIRECTION = {"fore_lower": +1, "fore_foot": -1, "fore_hoof": -1,
                         "hind_lower": -1, "hind_foot": +1, "hind_hoof": -1}
# 四节腿里腕和飞节同膝一样不许反折；球节负重背屈，奔跑时比慢步大。
HOOFED_REVERSE_BEND_DEG = {"lower": 10.0, "foot": 10.0, "hoof": 45.0}
# 反折上限：膝、跗不许反折（10° 是关节松动的余量）；球节着地负重时本来就往前背屈，容到 35°。
REVERSE_BEND_DEG = {"lower": 10.0, "foot": 35.0}
# 犬科、猫科靠趾掌着地，腕、踝在支撑末尾本来就背屈到五十来度；索引写 paws: true 的条目用这个上限，蹄子照旧。
PAW_REVERSE_BEND_DEG = 52.0
GROUND_TOLERANCE_PX = 0.25
MAX_PENETRATION_PX = 0.5
MAX_HOOF_SLIP_PX = 0.75
HOVER_BAND_PX = 1.5
HOVER_SPEED_PX_S = 6.0
HOVER_FRAMES = 6
BALANCE_MARGIN_PX = 0.5
# 失衡窗口（索引 unbalanced_windows）：立起、扑落这类靠冲量过渡的瞬间，重心可以暂时不在支撑面里；每段至多两段、每段不超过 0.3 s。
MAX_UNBALANCED_WINDOWS = 2
MAX_UNBALANCED_WINDOW_S = 0.3
MAX_FALL_WINDOW_S = 0.8
LYING_CONTACT_PX = 0.5
JOINT_OVERLAP_PX = 1.0
OVERLAP_PX = 0.5
# 鬃和额发是垂在皮上的毛片，颈一弯就会往肩、颊上压一点，容差放宽到这么多。
HAIR = ("mane_a", "mane_b", "forelock")
HAIR_OVERLAP_PX = 1.5
CHAIN = ("hips", "chest", "neck", "head", "jaw")
MAJOR = ("hips", "chest", "neck", "head", "jaw",
         *[f"{side}_{leg}_{segment}" for side in "lr" for leg in ("fore", "hind")
           for segment in ("upper", "lower", "foot")])
MIN_ACTIVE_LEGS = 2

Vec = tuple[float, float, float]


def _family(bone: str) -> str:
    if bone.endswith("_ear"):
        return "ear"
    return bone[2:] if bone[:2] in ("l_", "r_") else bone


def _windows(raw: Any) -> list[tuple[float, float]]:
    return [(float(start), float(end)) for start, end in (raw or [])]


def _inside(windows: list[tuple[float, float]], time: float) -> bool:
    return any(start - 1e-9 <= time <= end + 1e-9 for start, end in windows)


def ground_bone(boxes: dict[str, Any], leg: str) -> str:
    """这条腿着地的骨：蹄骨上有方块就是蹄，否则是 foot（空的蹄骨只是大骨表补位）。"""
    return f"{leg}_hoof" if f"{leg}_hoof" in boxes else f"{leg}_foot"


class Body:
    """一帧的世界姿态：各方块的定向盒和各骨枢轴。"""

    def __init__(self, sampler: AnimationSampler, time: float):
        model = sampler.model
        self.world, _ = sampler.forward_kinematics(time)
        self.boxes: dict[str, list[tuple[Vec, tuple[Vec, Vec, Vec], Vec]]] = {}
        for element in model.elements:
            bone = model.element_bones.get(element["uuid"])
            if bone is not None:
                self.boxes.setdefault(bone, []).append(_cube_obb(self.world[bone], element))
        self.pivots = {bone: self.world[bone].point(model.origins[bone]) for bone in model.bones}

    @staticmethod
    def corners(box) -> list[Vec]:
        center, axes, half = box
        return [tuple(center[i] + sx * half[0] * axes[0][i] + sy * half[1] * axes[1][i] + sz * half[2] * axes[2][i]
                      for i in range(3)) for sx in (-1, 1) for sy in (-1, 1) for sz in (-1, 1)]

    def sole(self, bone: str) -> Vec:
        """蹄底面中心：方块中心沿自身 -Y 退半个高度（蹄子倾斜时也落在底面上，不随着地的棱跳）。"""
        center, axes, half = self.boxes[bone][-1]
        return tuple(center[i] - half[1] * axes[1][i] for i in range(3))

    def hoof(self, bone: str) -> tuple[float, list[Vec]]:
        """蹄底最低点高度和底面四角（离最低点 0.5 px 以内的角）。"""
        points = [corner for box in self.boxes.get(bone, []) for corner in self.corners(box)]
        low = min(point[1] for point in points)
        return low, [point for point in points if point[1] <= low + 0.5]

    def center_of_mass(self) -> Vec:
        total, weighted = 0.0, [0.0, 0.0, 0.0]
        for boxes in self.boxes.values():
            for center, _, half in boxes:
                volume = 8 * half[0] * half[1] * half[2]
                total += volume
                for i in range(3):
                    weighted[i] += volume * center[i]
        return tuple(value / total for value in weighted)


def _hull(points: list[tuple[float, float]]) -> list[tuple[float, float]]:
    points = sorted(set(points))
    if len(points) <= 2:
        return points
    def cross(o, a, b):
        return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0])
    lower, upper = [], []
    for point in points:
        while len(lower) >= 2 and cross(lower[-2], lower[-1], point) <= 0:
            lower.pop()
        lower.append(point)
    for point in reversed(points):
        while len(upper) >= 2 and cross(upper[-2], upper[-1], point) <= 0:
            upper.pop()
        upper.append(point)
    return lower[:-1] + upper[:-1]


def _outside_distance(hull: list[tuple[float, float]], point: tuple[float, float]) -> float:
    """点在凸包外的距离；在里面为 0。"""
    if not hull:
        return math.inf
    def segment_distance(a, b):
        dx, dy = b[0] - a[0], b[1] - a[1]
        length = dx * dx + dy * dy
        t = 0.0 if length == 0 else max(0.0, min(1.0, ((point[0] - a[0]) * dx + (point[1] - a[1]) * dy) / length))
        return math.hypot(point[0] - a[0] - t * dx, point[1] - a[1] - t * dy)
    if len(hull) < 3:
        return min(segment_distance(hull[0], hull[-1]), segment_distance(hull[-1], hull[0]))
    inside = all((b[0] - a[0]) * (point[1] - a[1]) - (b[1] - a[1]) * (point[0] - a[0]) >= 0
                 for a, b in zip(hull, hull[1:] + hull[:1]))
    if inside:
        return 0.0
    return min(segment_distance(a, b) for a, b in zip(hull, hull[1:] + hull[:1]))


def _bend(body: Body, upper: str, middle: str, lower_end: Vec) -> float:
    """middle 关节的弯折角（度），正值 = 下段向前（-Z）折。在上段的侧向轴上量。"""
    a = tuple(body.pivots[middle][i] - body.pivots[upper][i] for i in range(3))
    b = tuple(lower_end[i] - body.pivots[middle][i] for i in range(3))
    side = body.world[upper].matrix
    axis = (side[0], side[3], side[6])
    cross = (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])
    sine = sum(cross[i] * axis[i] for i in range(3))
    cosine = sum(a[i] * b[i] for i in range(3))
    # 上段的侧向轴取自骨的世界矩阵第一列；实测（反例测试 test_knee_bends_only_its_own_way）下段向前折时为正。
    return math.degrees(math.atan2(sine, cosine))


def angle_gates(sampler: AnimationSampler, bodies: list[Body], times: list[float], paws: bool = False) -> dict[str, Any]:
    failures, measured, bends = [], {}, {}
    for bone in sampler.model.bones:
        limit = ANGLE_LIMITS.get(_family(bone))
        if bone.endswith("_foot") and ground_bone(bodies[0].boxes, bone[:-5]) != bone:
            limit = HOOFED_ANGLE_LIMITS.get(_family(bone), limit)
        if limit is None:
            continue
        value = max(max(abs(v) for v in frame) for frame in bone_local_values(sampler, bone, "rotation", times))
        measured[bone] = value
        if value > limit + 0.001:
            failures.append(f"{bone} {value:.1f}° > {limit:.1f}°")
    for side in "lr":
        for leg in ("fore", "hind"):
            upper, lower, foot, hoof = (f"{side}_{leg}_{segment}" for segment in ("upper", "lower", "foot", "hoof"))
            hoofed = ground_bone(bodies[0].boxes, f"{side}_{leg}") == hoof
            direction = HOOFED_BEND_DIRECTION if hoofed else BEND_DIRECTION
            limits = HOOFED_REVERSE_BEND_DEG if hoofed else REVERSE_BEND_DEG
            worst = {lower: 0.0, foot: 0.0, **({hoof: 0.0} if hoofed else {})}
            for body in bodies:
                joints = [(lower, upper, body.pivots[foot])]
                joints += [(foot, lower, body.pivots[hoof]), (hoof, foot, body.sole(hoof))] if hoofed else [
                    (foot, lower, body.sole(foot))]
                for joint, above, end in joints:
                    reverse = -direction[_family(joint)] * _bend(body, above, joint, end)
                    worst[joint] = max(worst[joint], reverse)
            for joint, value in worst.items():
                bends[joint] = value
                limit = limits[joint.rsplit("_", 1)[1]]
                if paws and joint == foot and not hoofed:
                    limit = PAW_REVERSE_BEND_DEG
                if value > limit:
                    failures.append(f"{joint} 反折 {value:.1f}° > {limit:.1f}°")
    return {"pass": not failures, "applicable": True, "reason": "关节转角上限；膝、跗、球节只许往本来的方向折",
            "max_abs_deg": measured, "max_reverse_bend_deg": bends, "failures": failures}


def ground_and_balance_gates(sampler: AnimationSampler, bodies: list[Body], times: list[float],
                             airborne: list[tuple[float, float]],
                             unbalanced: list[tuple[float, float]] = (), ground_speed: float = 0.0) -> dict[str, Any]:
    hooves = [bone for bone in sampler.model.bones if bone.endswith(("_foot", "_hoof")) and bone in bodies[0].boxes
              and ground_bone(bodies[0].boxes, bone[:-5]) == bone]
    failures = []
    penetration = 0.0
    slip = {bone: 0.0 for bone in hooves}
    anchors: dict[str, tuple[float, float] | None] = {bone: None for bone in hooves}
    hover_run = {bone: 0 for bone in hooves}
    hovering: dict[str, float] = {}
    worst_balance = (0.0, None)
    unsupported = []
    previous_low: dict[str, float] = {}
    stride_hull = None
    if ground_speed:
        stride_hull = _hull([(p[0], p[2]) for body in bodies for bone in hooves
                             for low, points in [body.hoof(bone)] if low <= GROUND_TOLERANCE_PX for p in points])
    for index, (time, body) in enumerate(zip(times, bodies)):
        contacts = []
        for bone in hooves:
            low, points = body.hoof(bone)
            penetration = max(penetration, -low)
            # 头朝 -Z 走，地面往 +Z 退：换到地面上看，着地的蹄应当一动不动。
            center = (sum(p[0] for p in points) / len(points),
                      sum(p[2] for p in points) / len(points) - ground_speed * time)
            if low <= GROUND_TOLERANCE_PX:
                contacts.append((bone, points))
                if anchors[bone] is None:
                    anchors[bone] = center
                slip[bone] = max(slip[bone], math.hypot(center[0] - anchors[bone][0], center[1] - anchors[bone][1]))
                hover_run[bone] = 0
            else:
                anchors[bone] = None
                speed = abs(low - previous_low.get(bone, low)) * HZ
                if low <= HOVER_BAND_PX and speed < HOVER_SPEED_PX_S:
                    hover_run[bone] += 1
                    if hover_run[bone] >= HOVER_FRAMES:
                        hovering[bone] = max(hovering.get(bone, 0.0), low)
                else:
                    hover_run[bone] = 0
            previous_low[bone] = low
        if _inside(airborne, time):
            continue
        if not contacts:
            unsupported.append(round(time, 4))
            continue
        if _inside(list(unbalanced), time):
            continue
        hull = stride_hull or _hull([(p[0], p[2]) for _, points in contacts for p in points])
        mass = body.center_of_mass()
        distance = _outside_distance(hull, (mass[0], mass[2]))
        if distance > worst_balance[0]:
            worst_balance = (distance, round(time, 4))
    if penetration > MAX_PENETRATION_PX:
        failures.append(f"蹄底穿地 {penetration:.2f} px > {MAX_PENETRATION_PX} px")
    for bone, value in slip.items():
        if value > MAX_HOOF_SLIP_PX:
            failures.append(f"{bone} 着地滑 {value:.2f} px > {MAX_HOOF_SLIP_PX} px")
    for bone, value in hovering.items():
        failures.append(f"{bone} 飘蹄：离地 {value:.2f} px 停了 {HOVER_FRAMES} 帧以上")
    if unsupported:
        failures.append(f"四蹄全离地但不在 airborne_windows 里：{unsupported[0]}s 起 {len(unsupported)} 帧")
    if worst_balance[0] > BALANCE_MARGIN_PX:
        failures.append(f"重心出支撑面 {worst_balance[0]:.2f} px（{worst_balance[1]}s）> {BALANCE_MARGIN_PX} px")
    return {"pass": not failures, "applicable": True,
            "reason": "蹄不穿地、不滑、不飘；全离地只在腾空窗口；重心在着地蹄围成的支撑面里",
            "max_penetration_px": penetration, "max_slip_px": slip, "hovering_px": hovering,
            "unsupported_frames": len(unsupported), "max_balance_outside_px": worst_balance[0],
            "max_balance_at_s": worst_balance[1], "airborne_windows_s": airborne,
            "unbalanced_windows_s": list(unbalanced), "failures": failures}


def _fall(sampler: AnimationSampler, entry: dict[str, Any]) -> tuple[float, float] | None:
    if "fall_window" not in entry:
        return None
    start, end = map(float, entry["fall_window"])
    if not sampler.hold or not 0 <= start < end < sampler.duration or end - start > MAX_FALL_WINDOW_S + 1e-9:
        raise SystemExit(f"fall_window 只给停在末帧的倒地剪辑，时长在 (0, {MAX_FALL_WINDOW_S}] s 内、躺稳后还要留几帧："
                         f"{entry.get('id')}")
    return start, end


def _lying(sampler: AnimationSampler, entry: dict[str, Any]) -> tuple[float, float] | None:
    if "lying_window" not in entry:
        return None
    start, end = map(float, entry["lying_window"])
    if "fall_window" in entry or sampler.hold or start != 0 or not 0 < end <= sampler.duration + 1e-9 \
            or sampler.loop and end < sampler.duration - 1e-9:
        raise SystemExit(f"lying_window 从 0 起、不和 fall_window 同写、不给停在末帧的剪辑；循环剪辑写满整段：{entry.get('id')}")
    return start, end


def lying_gates(bodies: list[Body], times: list[float], fall: tuple[float, float] | None,
                lying: tuple[float, float] | None = None,
                unbalanced: list[tuple[float, float]] = ()) -> dict[str, Any]:
    """倒地、躺着的剪辑：全程没有方块穿地；躺稳以后（或躺着的那段）躯干贴地，重心在贴地面里。"""
    if fall is None and lying is None:
        return {"pass": True, "applicable": False, "reason": "只查写了 fall_window 或 lying_window 的剪辑"}
    failures, deepest, worst, floating = [], (0.0, None, None), 0.0, []
    for time, body in zip(times, bodies):
        lows = {bone: min(p[1] for box in boxes for p in body.corners(box)) for bone, boxes in body.boxes.items()}
        bone = min(lows, key=lows.get)
        if -lows[bone] > deepest[0]:
            deepest = (-lows[bone], bone, round(time, 4))
        if time < fall[1] - 1e-9 if fall else time > lying[1] + 1e-9:
            continue
        if min(lows["chest"], lows["hips"]) > LYING_CONTACT_PX:
            floating.append(round(time, 4))
        hull = _hull([(p[0], p[2]) for boxes in body.boxes.values() for box in boxes for p in body.corners(box)
                      if p[1] <= LYING_CONTACT_PX])
        if lying and _inside(list(unbalanced), time):  # 借头颈的劲翻身，那一下重心翻过棱去
            continue
        mass = body.center_of_mass()
        worst = max(worst, _outside_distance(hull, (mass[0], mass[2])))
    if deepest[0] > MAX_PENETRATION_PX:
        failures.append(f"{deepest[1]} 穿地 {deepest[0]:.2f} px（{deepest[2]}s）> {MAX_PENETRATION_PX} px")
    if floating:
        failures.append(f"躺下以后胸、胯都没贴地：{floating[0]}s 起 {len(floating)} 帧")
    if worst > BALANCE_MARGIN_PX:
        failures.append(f"躺下以后重心出贴地面 {worst:.2f} px > {BALANCE_MARGIN_PX} px")
    return {"pass": not failures, "applicable": True, "reason": "倒地：方块不穿地，躺稳后躯干贴地、重心在贴地面里",
            "max_penetration_px": deepest[0], "max_balance_outside_px": worst, "failures": failures}


def preparation_follow_gates(sampler: AnimationSampler, times: list[float]) -> dict[str, Any]:
    """躯干到头的链：峰值前反向蓄力、峰值后同向跟随、最后回落（受击、保持、循环的豁免同人形门禁）。"""
    if sampler.loop:
        return {"pass": True, "applicable": False, "reason": "循环动作由接缝门禁覆盖"}
    hit = sampler.animation.get("reaction") == "hit"
    checks, active = {}, []
    for bone in CHAIN:
        if bone not in sampler.model.bones:
            continue
        selected = _motion_series(sampler, bone, times)
        if selected is None or max(selected[0]) - min(selected[0]) < EFFECTIVE_ROTATION_DEG:
            continue
        series = selected[0]
        active.append(bone)
        peak, _, direction = _directional_peak(series, times)
        start, at_peak = series[0], series[peak]
        opposite = max((-direction * (v - start) for v in series[:peak]), default=0.0)
        follow = max((direction * (v - at_peak) for v in series[peak:]), default=0.0)
        tolerance = max(3.0, (max(series) - min(series)) * 0.25)
        if sampler.hold:
            tail = series[-max(3, math.ceil(len(series) * 0.10)):]
            ok = max(abs(v - series[-1]) for v in tail) <= tolerance
        else:
            recovered = min(min(abs(v), abs(v - start)) for v in series[peak:]) <= tolerance
            ok = (opposite >= EFFECTIVE_ROTATION_DEG or hit) and follow >= EFFECTIVE_ROTATION_DEG and recovered
        checks[bone] = {"peak_time_s": times[peak], "opposite_deg": opposite, "follow_deg": follow, "pass": ok}
    passed = sum(check["pass"] for check in checks.values())
    return {"pass": bool(active) and passed / len(active) >= MIN_PREPARATION_FOLLOW_RATIO, "applicable": True,
            "reason": "胯→胸→颈→头→下颌：反向蓄力、同向跟随、回落", "active_chain": active, "checks": checks}


def peak_order_gates(sampler: AnimationSampler, times: list[float]) -> dict[str, Any]:
    """链上各骨的速度峰值不能全挤在同一帧（整块一起转就是假动作）。"""
    if sampler.loop:
        return {"pass": True, "applicable": False, "reason": "循环动作由接缝门禁覆盖"}
    peaks = {}
    for bone in CHAIN:
        selected = _motion_series(sampler, bone, times) if bone in sampler.model.bones else None
        if selected is not None:
            peaks[bone] = times[_directional_peak(selected[0], times)[0]]
    distinct = len({round(value * HZ) for value in peaks.values()})
    return {"pass": distinct >= min(2, len(peaks)), "applicable": True,
            "reason": "躯干到头的峰值错开", "peak_times_s": peaks, "distinct": distinct}


def multi_axis_and_participation(sampler: AnimationSampler, times: list[float], active: set[str]) -> dict[str, Any]:
    if sampler.loop:
        return {"pass": True, "applicable": False, "reason": "循环步态不要求多轴"}
    multi = {}
    for bone in MAJOR:
        if bone in active:
            ranges = vec_range(bone_local_values(sampler, bone, "rotation", times))
            axes = ["xyz"[i] for i, value in enumerate(ranges) if value >= MULTI_AXIS_ROTATION_DEG]
            if len(axes) >= 2:
                multi[bone] = axes
    legs = {bone[:6] for bone in active if bone[2:6] in ("fore", "hind")}
    torso = any(bone in active for bone in ("hips", "chest", "root"))
    head = any(bone in active for bone in ("neck", "head"))
    failures = []
    if len(multi) < MIN_MULTI_AXIS_BONES:
        failures.append(f"两轴以上有效运动的主要骨只有 {len(multi)} 根 < {MIN_MULTI_AXIS_BONES}")
    if not torso or not head or len(legs) < MIN_ACTIVE_LEGS:
        failures.append(f"全身参与不足：躯干 {torso}、颈头 {head}、动的腿 {len(legs)} 条 < {MIN_ACTIVE_LEGS}")
    return {"pass": not failures, "applicable": True, "reason": "全身动作：躯干、颈头、至少两条腿都动，且三根以上主要骨多轴",
            "multi_axis_bones": multi, "active_legs": sorted(legs), "failures": failures}


def _socket(a: str, b: str, hoofed: bool = False) -> bool:
    """腿的各段和它挂的躯干块（前腿挂胸、后腿挂胯）：腿顶本来就插在躯干里，是肩窝、髋窝，不算穿模。

    马科的桶身由 chest、hips 两块骨接成，上臂、肘、大腿、膝都裹在同一张皮里贴着桶身前后滑，所以上段和下段对两块躯干骨都算窝里；
    腕、飞节以下（foot、hoof）露在外面，碰到另一块躯干照拦。"""
    if hoofed:
        for limb, trunk in ((a, b), (b, a)):
            if trunk in ("chest", "hips") and limb.endswith(("_upper", "_lower")):
                return True
    for limb, girdle in (("_fore_", "chest"), ("_hind_", "hips")):
        if (limb in a and b == girdle) or (limb in b and a == girdle):
            return True
    return False


def _deeper(first, second, floor: float) -> float:
    """两块方块的相交深度，和 max(floor, _obb_overlap(first, second)) 相同（只差浮点末位），只是提前收手：
    任何一根轴上的间隙已经不小于 -floor，最后的深度就不会超过 floor，剩下的轴不用算。"""
    (ax, ay, az), axes_a, half_a = first
    (bx, by, bz), axes_b, half_b = second
    dx, dy, dz = bx - ax, by - ay, bz - az
    (a0, a1, a2), (b0, b1, b2) = axes_a, axes_b
    ha0, ha1, ha2 = half_a
    hb0, hb1, hb2 = half_b
    maximum = -math.inf
    for index in range(15):
        if index < 6:
            x, y, z = axes_a[index] if index < 3 else axes_b[index - 3]
        else:
            (px, py, pz), (qx, qy, qz) = axes_a[(index - 6) // 3], axes_b[(index - 6) % 3]
            x, y, z = py * qz - pz * qy, pz * qx - px * qz, px * qy - py * qx
        length = math.sqrt(x * x + y * y + z * z)
        if length < 1e-9:
            continue
        x, y, z = x / length, y / length, z / length
        gap = (abs(dx * x + dy * y + dz * z)
               - (ha0 * abs(x * a0[0] + y * a0[1] + z * a0[2]) + ha1 * abs(x * a1[0] + y * a1[1] + z * a1[2])
                  + ha2 * abs(x * a2[0] + y * a2[1] + z * a2[2]))
               - (hb0 * abs(x * b0[0] + y * b0[1] + z * b0[2]) + hb1 * abs(x * b1[0] + y * b1[1] + z * b1[2])
                  + hb2 * abs(x * b2[0] + y * b2[1] + z * b2[2])))
        if gap >= -floor:
            return floor
        if gap > maximum:
            maximum = gap
    return -maximum if math.isfinite(maximum) else floor


def _depth(first: list, second: list) -> float:
    """两组方块最深的相交；外接球不相碰的对必然不相交，跳过。"""
    deepest = 0.0
    for a in first:
        reach = math.hypot(*a[2])
        for b in second:
            if math.dist(a[0], b[0]) < reach + math.hypot(*b[2]):
                deepest = _deeper(a, b, deepest)
    return deepest


def clipping_gates(sampler: AnimationSampler, bodies: list[Body], times: list[float], rest: Body) -> dict[str, Any]:
    model = sampler.model
    bones = [bone for bone in model.bones if bone in rest.boxes]
    hoofed = any(ground_bone(rest.boxes, f"{side}_{leg}").endswith("_hoof") for side in "lr" for leg in ("fore", "hind"))

    def related(a: str, b: str) -> bool:
        # 马科：颌挂在头上、颈上半节是头的父骨：收颌时颌角贴进喉下，和兄弟骨同一容差。
        return model.parent.get(a) == model.parent.get(b) or hoofed and {a, b} == {"neck_b", "jaw"}
    def holder(bone: str) -> str | None:
        # 大骨表补位的空骨（没分节的颈、没有的蹄）不算一节：越过它们找真正相接的那块。
        bone = model.parent.get(bone)
        while bone is not None and bone not in rest.boxes:
            bone = model.parent.get(bone)
        return bone
    baseline = {}
    for i, a in enumerate(bones):
        for b in bones[i + 1:]:
            # 父子骨的方块在关节处弯折必然互压（8 px 宽的腿弯 40° 角上压进 2.6 px），那是关节折痕，不是穿模；只查非父子的对。
            if holder(a) == b or holder(b) == a or _socket(a, b, hoofed):
                continue
            baseline[(a, b)] = _depth(rest.boxes[a], rest.boxes[b])
    worst: dict[tuple[str, str], tuple[float, float]] = {}
    for time, body in zip(times, bodies):
        for (a, b), base in baseline.items():
            depth = _depth(body.boxes[a], body.boxes[b]) - base
            tolerance = (HAIR_OVERLAP_PX if a in HAIR or b in HAIR else JOINT_OVERLAP_PX if related(a, b) else OVERLAP_PX)
            if depth > tolerance and depth > worst.get((a, b), (0.0, 0.0))[0]:
                worst[(a, b)] = (depth, time)
    failures = [f"{a}×{b} 穿 {depth:.2f} px（{time:.3f}s）" for (a, b), (depth, time) in
                sorted(worst.items(), key=lambda item: -item[1][0])]
    return {"pass": not failures, "applicable": True, "reason": "不同骨的方块相交深度扣掉静止姿态的固定重叠后不超容差",
            "failures": failures[:12], "pairs": len(failures)}


def _unbalanced(entry: dict[str, Any]) -> list[tuple[float, float]]:
    windows = _windows(entry.get("unbalanced_windows"))
    if len(windows) > MAX_UNBALANCED_WINDOWS or any(
            not 0 <= start < end or end - start > MAX_UNBALANCED_WINDOW_S + 1e-9 for start, end in windows):
        raise SystemExit(f"unbalanced_windows 至多 {MAX_UNBALANCED_WINDOWS} 段、每段 (0, {MAX_UNBALANCED_WINDOW_S}] s："
                         f"{entry.get('id')}")
    return windows


MAX_BURST_WINDOW_S = 0.08


def _ground_speed(sampler: AnimationSampler, entry: dict[str, Any]) -> float:
    speed = float(entry.get("ground_speed_px_s", 0))
    if speed < 0 or (speed and not sampler.loop):
        raise SystemExit("ground_speed_px_s 只给走跑循环用，且不能是负数")
    return speed


def _check_bursts(entry: dict[str, Any]) -> None:
    """爆发窗口（蹬地起跳那一下）和人形同一口径：至多一段、不超过 0.08 s。"""
    if "burst_windows" not in entry:
        return
    windows = entry["burst_windows"]
    if not isinstance(windows, list) or len(windows) != 1 or len(windows[0]) != 2:
        raise SystemExit(f"burst_windows 必须是只含一段的 [[开始, 结束]]：{entry.get('id')}")
    start, end = map(float, windows[0])
    if not 0 <= start < end or end - start > MAX_BURST_WINDOW_S + 1e-9:
        raise SystemExit(f"burst_windows 时长必须在 (0, {MAX_BURST_WINDOW_S}] s 内：{entry.get('id')}")


def report(sampler: AnimationSampler, entry: dict[str, Any]) -> dict[str, Any]:
    times = sample_times(sampler, HZ)
    bodies = [Body(sampler, time) for time in times]
    rest = Body(AnimationSampler(sampler.model, {"animations": {"rest": {"animation_length": 0, "bones": {}}}},
                                 "rest"), 0.0)
    active, _ = effective_bones(sampler, times)
    impact = _windows(entry.get("impact_window") and (
        entry["impact_window"] if isinstance(entry["impact_window"][0], list) else [entry["impact_window"]]))
    fall, lying = _fall(sampler, entry), _lying(sampler, entry)
    # 倒地开始以后、躺着的时候蹄子不承重，那段交给 lying_gates。
    standing = [i for i, time in enumerate(times) if (fall is None or time < fall[0]) and (lying is None or time > lying[1])]
    gates = {
        "joint_angles": angle_gates(sampler, bodies, times, entry.get("paws") is True),
        "ground_and_balance": ground_and_balance_gates(sampler, [bodies[i] for i in standing],
                                                       [times[i] for i in standing], _windows(entry.get("airborne_windows")),
                                                       _unbalanced(entry), _ground_speed(sampler, entry)) if standing else {
            "pass": True, "applicable": False, "reason": "整段躺着，蹄子不承重"},
        "lying": lying_gates(bodies, times, fall, lying, _unbalanced(entry)),
        "preparation_follow_through": preparation_follow_gates(sampler, times),
        "peak_order": peak_order_gates(sampler, times),
        "full_body": multi_axis_and_participation(sampler, times, active),
        "anti_forgery_correlation": anti_forgery_correlation_gates(sampler, times, active),
        "speed_and_twitch": velocity_gates(sampler, times, impact or None),
        "cycle_seam": cycle_gates(sampler),
        "clipping": clipping_gates(sampler, bodies, times, rest),
    }
    return {"animation": sampler.key.rsplit(".", 1)[-1], "pass": all(g["pass"] for g in gates.values()),
            "active_bones": sorted(active), **gates}


def analyze(model: SkeletonModel, document: dict[str, Any], animation_id: str, entry: dict[str, Any]) -> dict[str, Any]:
    _check_bursts(entry)
    for animation in document.get("animations", {}).values():
        for field in ("burst_windows", "reaction", "phases"):
            if field in entry:
                animation[field] = entry[field]
    key = next(name for name in document["animations"] if name.rsplit(".", 1)[-1] == animation_id)
    return report(AnimationSampler(model, document, key), entry)


def rigs_for(entry: dict[str, Any], shared: dict[str, list[str]]) -> list[str]:
    """一段剪辑要在哪几副骨架上过门禁：自己的，加上 shared_rigs.json 里登记的、放同一套剪辑的同种变体。"""
    own = entry.get("rig_model", "ravager")
    return [own, *shared.get(own, [])]


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("animation", nargs="*", help="动画 ID；不给就查索引里全部四足条目")
    parser.add_argument("--model", type=Path, help="不给就按条目的 rig_model 找 models/quadruped/<名>.bbmodel，缺省 ravager")
    parser.add_argument("--json-dir", type=Path,
                        default=Path("src/main/resources/assets/kizuna_players_animation/animations"))
    parser.add_argument("--index", type=Path,
                        default=Path("src/main/resources/assets/kizuna_players_animation/player_anim_index.json"))
    parser.add_argument("--json", action="store_true")
    args = parser.parse_args()
    entries = {raw["id"]: raw for raw in load_json(args.index).get("animations", [])}
    ids = args.animation or [key for key, raw in entries.items() if raw.get("rig") in RIGS]
    shared = load_json(Path("models/quadruped/shared_rigs.json"))  # 骨架 → 放它的剪辑的别的骨架
    models: dict[Path, SkeletonModel] = {}
    reports = []
    for animation_id in ids:
        entry = entries.get(animation_id, {})
        if entry.get("rig") not in RIGS:
            raise SystemExit(f"{animation_id} 不是四足的索引条目")
        paths = [args.model] if args.model else [Path("models/quadruped") / f"{name}.bbmodel" for name in rigs_for(entry, shared)]
        for path in paths:
            if path not in models:
                models[path] = SkeletonModel(load_json(path))
            item = analyze(models[path], load_json(args.json_dir / f"{animation_id}.animation.json"), animation_id, dict(entry))
            if path is not paths[0]:
                item["animation"] += f"（{path.stem}）"
            reports.append(item)
    if args.json:
        print(json.dumps(reports, ensure_ascii=False, indent=2, default=str))
    else:
        if not reports:
            print("索引里还没有四足剪辑")
        for item in reports:
            parts = " ".join(f"{name}={'PASS' if gate['pass'] else 'FAIL'}" for name, gate in item.items()
                             if isinstance(gate, dict))
            print(f"{item['animation']}: {parts} overall={'PASS' if item['pass'] else 'FAIL'}")
            for gate in item.values():
                if isinstance(gate, dict):
                    for failure in gate.get("failures", []):
                        print(f"  - {failure}")
    failed = [item["animation"] for item in reports if not item["pass"]]
    if failed:
        print(f"四足门禁失败: {', '.join(failed)}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
