"""四足剪辑门禁（索引里 rig 为 quadruped 的条目）。

人形门禁 analyze_animation.py 按人体量：两脚支撑、肘膝腕颈腰胸。四足另立一套档案，读本仓 models/quadruped/<名>.bbmodel
（由 scripts/geo_to_bbmodel.py 从生物附属的几何转来），每段剪辑查：

- 关节角度：每根骨局部转角不超过上限；前腿膝向后折、后腿跗向前折，反折超过 10° 即拦；球节（蹄）屈向后，
  负重时往前背屈容到 35°。
- 着地：蹄底不穿地；着地的蹄不滑；蹄子不许悬在地面上方一点点停着（飘蹄）；四蹄全离地只许在索引声明的 airborne_windows 里。
- 平衡：重心（各方块按体积）落在着地蹄底面围成的凸包里（留 BALANCE_MARGIN_PX）；腾空窗口里不查；索引声明的
  unbalanced_windows（立起、扑落这类靠冲量的瞬间，至多两段、每段 ≤ 0.3 s）里不查。
- 起势和跟随、峰值先后、多轴、曲线不许按比例复制、角速度和角加加速度、循环接缝：同人形门禁（后几项直接调用人形门禁的实现）。
- 穿模：不是父子的两根骨，方块两两求定向盒相交深度，减去静止姿态本来就有的重叠后，超过容差即拦（同父的兄弟骨放宽到
  JOINT_OVERLAP_PX）。父子骨在关节处弯折必然互压，腿顶插在所挂躯干块里（肩窝、髋窝），这两种不算。

用法：python3 scripts/analyze_quadruped.py --model models/quadruped/ravager.bbmodel <动画 ID ...>
没有 ID 时查索引里全部 rig=quadruped 的条目（Gradle 的 checkQuadrupedGates 就这么跑）。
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
                               MIN_MULTI_AXIS_BONES, _cube_obb, _directional_peak, _motion_series, _obb_overlap,
                               anti_forgery_correlation_gates, bone_local_values, cycle_gates, effective_bones,
                               vec_range, velocity_gates)

HZ = 60
# 各骨局部转角上限（度，任一轴绝对值）。劫掠兽原版吼叫张嘴到 90°。
ANGLE_LIMITS = {
    "root": 360.0, "hips": 35.0, "chest": 40.0, "neck": 50.0, "head": 60.0, "jaw": 90.0,
    "ear": 70.0, "tail_a": 70.0, "tail_b": 70.0,
    "fore_upper": 75.0, "hind_upper": 75.0, "fore_lower": 110.0, "hind_lower": 110.0,
    "fore_foot": 80.0, "hind_foot": 80.0,
}
# 关节本来的弯折方向：-1 = 下段向后（+Z，头朝 -Z）折，+1 = 向前折。键是关节下面那一段的骨。
BEND_DIRECTION = {"fore_lower": -1, "hind_lower": +1, "fore_foot": -1, "hind_foot": -1}
# 反折上限：膝、跗不许反折（10° 是关节松动的余量）；球节着地负重时本来就往前背屈，容到 35°。
REVERSE_BEND_DEG = {"lower": 10.0, "foot": 35.0}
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
JOINT_OVERLAP_PX = 1.0
OVERLAP_PX = 0.5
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


def angle_gates(sampler: AnimationSampler, bodies: list[Body], times: list[float]) -> dict[str, Any]:
    failures, measured, bends = [], {}, {}
    for bone in sampler.model.bones:
        limit = ANGLE_LIMITS.get(_family(bone))
        if limit is None:
            continue
        value = max(max(abs(v) for v in frame) for frame in bone_local_values(sampler, bone, "rotation", times))
        measured[bone] = value
        if value > limit + 0.001:
            failures.append(f"{bone} {value:.1f}° > {limit:.1f}°")
    for side in "lr":
        for leg in ("fore", "hind"):
            upper, lower, foot = (f"{side}_{leg}_{segment}" for segment in ("upper", "lower", "foot"))
            worst = {lower: 0.0, foot: 0.0}
            for body in bodies:
                for joint, above, end in ((lower, upper, body.pivots[foot]), (foot, lower, body.sole(foot))):
                    reverse = -BEND_DIRECTION[_family(joint)] * _bend(body, above, joint, end)
                    worst[joint] = max(worst[joint], reverse)
            for joint, value in worst.items():
                bends[joint] = value
                limit = REVERSE_BEND_DEG[joint.rsplit("_", 1)[1]]
                if value > limit:
                    failures.append(f"{joint} 反折 {value:.1f}° > {limit:.1f}°")
    return {"pass": not failures, "applicable": True, "reason": "关节转角上限；膝、跗、球节只许往本来的方向折",
            "max_abs_deg": measured, "max_reverse_bend_deg": bends, "failures": failures}


def ground_and_balance_gates(sampler: AnimationSampler, bodies: list[Body], times: list[float],
                             airborne: list[tuple[float, float]],
                             unbalanced: list[tuple[float, float]] = ()) -> dict[str, Any]:
    hooves = [bone for bone in sampler.model.bones if bone.endswith("_foot") and bone in bodies[0].boxes]
    failures = []
    penetration = 0.0
    slip = {bone: 0.0 for bone in hooves}
    anchors: dict[str, tuple[float, float] | None] = {bone: None for bone in hooves}
    hover_run = {bone: 0 for bone in hooves}
    hovering: dict[str, float] = {}
    worst_balance = (0.0, None)
    unsupported = []
    previous_low: dict[str, float] = {}
    for index, (time, body) in enumerate(zip(times, bodies)):
        contacts = []
        for bone in hooves:
            low, points = body.hoof(bone)
            penetration = max(penetration, -low)
            center = (sum(p[0] for p in points) / len(points), sum(p[2] for p in points) / len(points))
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
        hull = _hull([(p[0], p[2]) for _, points in contacts for p in points])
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


def _socket(a: str, b: str) -> bool:
    """腿的各段和它挂的躯干块（前腿挂胸、后腿挂胯）：腿顶本来就插在躯干里，是肩窝、髋窝，不算穿模。"""
    for limb, girdle in (("_fore_", "chest"), ("_hind_", "hips")):
        if (limb in a and b == girdle) or (limb in b and a == girdle):
            return True
    return False


def clipping_gates(sampler: AnimationSampler, bodies: list[Body], times: list[float], rest: Body) -> dict[str, Any]:
    model = sampler.model
    bones = [bone for bone in model.bones if bone in rest.boxes]
    def related(a: str, b: str) -> bool:
        return model.parent.get(a) == model.parent.get(b)
    baseline = {}
    for i, a in enumerate(bones):
        for b in bones[i + 1:]:
            # 父子骨的方块在关节处弯折必然互压（8 px 宽的腿弯 40° 角上压进 2.6 px），那是关节折痕，不是穿模；只查非父子的对。
            if model.parent.get(a) == b or model.parent.get(b) == a or _socket(a, b):
                continue
            baseline[(a, b)] = max(_obb_overlap(x, y) for x in rest.boxes[a] for y in rest.boxes[b])
    worst: dict[tuple[str, str], tuple[float, float]] = {}
    for time, body in zip(times, bodies):
        for (a, b), base in baseline.items():
            depth = max(_obb_overlap(x, y) for x in body.boxes[a] for y in body.boxes[b]) - base
            tolerance = JOINT_OVERLAP_PX if related(a, b) else OVERLAP_PX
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
    gates = {
        "joint_angles": angle_gates(sampler, bodies, times),
        "ground_and_balance": ground_and_balance_gates(sampler, bodies, times, _windows(entry.get("airborne_windows")),
                                                       _unbalanced(entry)),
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


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("animation", nargs="*", help="动画 ID；不给就查索引里全部 rig=quadruped 的条目")
    parser.add_argument("--model", type=Path, default=Path("models/quadruped/ravager.bbmodel"))
    parser.add_argument("--json-dir", type=Path,
                        default=Path("src/main/resources/assets/kizuna_players_animation/animations"))
    parser.add_argument("--index", type=Path,
                        default=Path("src/main/resources/assets/kizuna_players_animation/player_anim_index.json"))
    parser.add_argument("--json", action="store_true")
    args = parser.parse_args()
    entries = {raw["id"]: raw for raw in load_json(args.index).get("animations", [])}
    ids = args.animation or [key for key, raw in entries.items() if raw.get("rig") == "quadruped"]
    model = SkeletonModel(load_json(args.model))
    reports = []
    for animation_id in ids:
        entry = entries.get(animation_id, {})
        if entry.get("rig") != "quadruped":
            raise SystemExit(f"{animation_id} 不是 rig=quadruped 的索引条目")
        reports.append(analyze(model, load_json(args.json_dir / f"{animation_id}.animation.json"), animation_id, entry))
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
