#!/usr/bin/env python3
"""回归：上一轮按同一条曲线缩放的动作设计必须被防伪造门禁拒绝；爆发窗口只放宽窗口内的角速度上限；
相触窗口拒绝分开与穿入；手指覆盖层拒绝张开的手指；索引 item_rotation 转动挂点并进角速度门禁；
坐地「触地即支撑」拒绝沉地和臀滑，日常站姿循环按站立口径查滑脚，村民几何量得出玩家版抱臂穿进袍子。"""

from __future__ import annotations

import json
import math
import re
import sys
from pathlib import Path
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parent))

import bbmodel_store
from animation_analysis import AnimationSampler, SkeletonModel, attach_item_rotation, load_json, sample_times
from analyze_animation import (ground_and_center_gates, hand_contact_gates, planted_foot_slip, report, velocity_gates, weapon_body_gates, weapon_held_window,
                               weapon_of)


def fake_from_spec(path: Path) -> tuple[dict, str]:
    """把旧 attack_main 表的数值投影到单轴同形曲线，作为回归夹具。

    设计稿格式由动作侧维护；当前格式是“骨/通道/关键帧”表，旧格式仍保留
    “部位/时刻”兼容解析。每根骨骼从表中取幅度作为系数，但共享同一条形状，
    正好复现上一轮批量脚本的伪造特征。
    """
    text = path.read_text(encoding="utf-8")
    scales: dict[str, float] = {}
    for line in text.splitlines():
        if not line.startswith("|") or "---" in line:
            continue
        cells = [cell.strip() for cell in line.strip().strip("|").split("|")]
        if len(cells) >= 3 and cells[0] in {"骨", "bone"}:
            continue
        if len(cells) == 3 and cells[1] in {"rotation", "position"}:
            numbers = [float(value.replace("−", "-"))
                       for value in re.findall(r"[-−+]?\d+(?:\.\d+)?", cells[2])]
            if numbers:
                scales[cells[0]] = max(scales.get(cells[0], 0.0), max(abs(value) for value in numbers))
            continue
        # 兼容上一轮“部位”表：把主链/双腿行映射为骨名。
        old_mapping = {
            "头": ["head"], "胸": ["chest"], "腰": ["waist"], "胯": ["pelvis"],
            "主臂-上臂": ["r_upper_arm"], "主臂-前臂": ["r_forearm"], "主臂-手": ["r_hand"],
            "副臂-上臂": ["l_upper_arm"], "副臂-前臂": ["l_forearm"], "副臂-手": ["l_hand"],
            "双腿-大腿": ["r_thigh", "l_thigh"], "双腿-小腿": ["r_shin", "l_shin"],
            "双腿-脚": ["r_foot", "l_foot"],
        }
        if len(cells) > 2 and cells[0] in old_mapping:
            values = [float(value.replace("−", "-"))
                      for value in re.findall(r"[-−+]?\d+(?:\.\d+)?", " ".join(cells[1:]))]
            if values:
                for target in old_mapping[cells[0]]:
                    scales[target] = max(scales.get(target, 0.0), max(abs(value) for value in values))
    # 用表中幅度做不同系数，曲线形状仍完全相同且只有 Y 轴。
    bones: dict[str, dict] = {}
    times = ["0", "0.125", "0.25", "0.375", "0.5"]
    shape = [0.0, 1.0, 2.0, 1.0, 0.0]
    for bone, scale in scales.items():
        if bone in {"root", "r_item", "l_item"}:
            continue
        coefficient = max(3.5, scale)
        bones[bone] = {"rotation": {time: [0.0, coefficient * value, 0.0]
                                     for time, value in zip(times, shape)}}
    if len(bones) < 10:
        raise AssertionError(f"旧设计表解析出的骨骼过少: {len(bones)}")
    key = "animation.kizuna_players_animation.player.attack_main"
    return {"format_version": "1.8.0", "animations": {key: {
        "animation_length": float(times[-1]), "bones": bones,
    }}}, key


def burst_window_passes(model: SkeletonModel, windows: list[list[float]] | None,
                        impact_window: tuple[float, float] | None = None, peak_deg_s: float = 1200.0) -> bool:
    """小腿单轴蹬伸：60 Hz 逐帧角速度 0 → 峰值 → 0（缺省 1,200°/s：超过 720°/s 的严格上限、低于 1,500°/s 的爆发上限）。"""
    shape = [150.0, 500.0, 950.0, 1200.0, 950.0, 500.0, 150.0]
    speeds_deg_s = [0.0] * 7 + [value * peak_deg_s / 1200.0 for value in shape] + [0.0] * 10
    angle = 0.0
    keys = {}
    for index, speed in enumerate(speeds_deg_s):
        angle += speed / 60
        keys[f"{index / 60:.4f}"] = [-angle, 0.0, 0.0]
    key = "animation.kizuna_players_animation.player.dodge_forward"
    animation = {"animation_length": (len(speeds_deg_s) - 1) / 60, "bones": {"r_shin": {"rotation": keys}}}
    if windows is not None:
        animation["burst_windows"] = windows
    sampler = AnimationSampler(model, {"format_version": "1.8.0", "animations": {key: animation}}, key)
    return velocity_gates(sampler, sample_times(sampler), impact_window)["pass"]


def hand_contact_passes(model: SkeletonModel, gap_px: float) -> bool:
    """两臂前平举、平移上臂让两掌心平行相对，间隙为 gap_px（负值为穿入）；整段声明相触窗口。"""
    shift = 4 - gap_px / 2
    bones = {"r_upper_arm": {"rotation": {"0": [-90, 0, 0]}, "position": {"0": [-shift, 0, 0]}},
             "l_upper_arm": {"rotation": {"0": [-90, 0, 0]}, "position": {"0": [shift, 0, 0]}}}
    key = "animation.kizuna_players_animation.player.evoker_wood_thunder"
    animation = {"animation_length": 0.1, "bones": bones, "hand_contact_windows": [[0.0, 0.1]]}
    sampler = AnimationSampler(model, {"format_version": "1.8.0", "animations": {key: animation}}, key)
    return hand_contact_gates(sampler, sample_times(sampler))["pass"]


def finger_overlay_passes(model: SkeletonModel, thumb: list[float], fingers_a: float, fingers_b: float) -> bool:
    """主手手指覆盖层：0.20 s 两帧同值、保持末帧，只含右手三片手指。"""
    pose = {"r_thumb": thumb, "r_fingers_a": [0.0, 0.0, fingers_a], "r_fingers_b": [0.0, 0.0, fingers_b]}
    bones = {bone: {"rotation": {"0.0": value, "0.2": value}} for bone, value in pose.items()}
    key = "animation.kizuna_players_animation.player.evoker_grip"
    animation = {"animation_length": 0.2, "loop": "hold_on_last_frame", "bones": bones}
    return report(AnimationSampler(model, {"format_version": "1.8.0", "animations": {key: animation}}, key))["pass"]


def item_rotation_sampler(model: SkeletonModel, degrees: float, seconds: float) -> AnimationSampler:
    """右前臂不动，索引 item_rotation 在 seconds 内把右手挂点绕 X 转 degrees（smoothstep，峰值角速度 1.5 × 平均）。"""
    key = "animation.kizuna_players_animation.player.herb_knife_cut"
    animation = {"animation_length": 0.4, "bones": {"r_forearm": {"rotation": {"0": [-10, 0, 0], "0.4": [-10, 0, 0]}}}}
    attach_item_rotation(animation, {"hand": "main", "item_rotation": [[0, [0, 0, 0]], [seconds, [degrees, 0, 0]]]})
    return AnimationSampler(model, {"format_version": "1.8.0", "animations": {key: animation}}, key)


def item_offset_sampler(model: SkeletonModel, offset: list[float] | None) -> AnimationSampler:
    """右前臂不动；offset 不为 None 时索引 item_offset 在 0.2 s 内把右手挂点挪到 offset（Blockbench 像素）。"""
    key = "animation.kizuna_players_animation.player.water_bucket_hold"
    animation = {"animation_length": 0.4, "bones": {"r_forearm": {"rotation": {"0": [-10, 0, 0], "0.4": [-10, 0, 0]}}}}
    entry = {"hand": "main"}
    if offset is not None:
        entry["item_offset"] = [[0, [0, 0, 0]], [0.2, offset]]
    attach_item_rotation(animation, entry)
    return AnimationSampler(model, {"format_version": "1.8.0", "animations": {key: animation}}, key)


def shifted_pelvis(document: dict, offset) -> dict:
    """导出文档的副本：胯的位置关键帧逐个加 offset(时刻) → (dx, dy, dz)。"""
    copy = json.loads(json.dumps(document))
    channel = next(iter(copy["animations"].values()))["bones"]["pelvis"]["position"]
    for time, value in channel.items():
        channel[time] = [a + b for a, b in zip(value, offset(float(time)))]
    return copy


def gates_of(model: SkeletonModel, document: dict) -> dict:
    return report(AnimationSampler(model, document, next(iter(document["animations"]))))


def main() -> int:
    root = Path(__file__).resolve().parents[1]
    document, key = fake_from_spec(root / "docs/animation-specs/attack_main.md")
    model = SkeletonModel(load_json(root / bbmodel_store.CLASSIC))
    result = report(AnimationSampler(model, document, key))
    correlation = result["anti_forgery_correlation"]
    peak_order = result["anti_forgery_peak_order"]
    multi_axis = result["anti_forgery_multi_axis"]
    assert not correlation["pass"], correlation
    assert not peak_order["pass"], peak_order
    assert not multi_axis["pass"], multi_axis
    assert not result["pass"], result
    # 回归已发现的误报：速度门禁失败时，总结果也必须失败。
    baseline = load_json(root / "src/main/resources/assets/kizuna_players_animation/animations/walk.animation.json")
    baseline_key = next(iter(baseline["animations"]))
    with patch("analyze_animation.velocity_gates", return_value={"pass": False, "applicable": True}):
        rejected = report(AnimationSampler(model, baseline, baseline_key))
    assert not rejected["pass"], "总结果遗漏了速度门禁"
    # 爆发窗口：覆盖蹬伸峰值时放行，不声明或窗口错位时仍按 720°/s 拒绝。
    assert not burst_window_passes(model, None), "未声明爆发窗口的蹬伸峰值应被拒绝"
    assert burst_window_passes(model, [[0.12, 0.20]]), "爆发窗口内的蹬伸峰值应放行"
    assert not burst_window_passes(model, [[0.30, 0.38]]), "窗口外的蹬伸峰值不得放行"
    # 同时声明打击时段时（弓梢），爆发窗口里的帧仍按爆发上限查，不能两边都不查。
    assert burst_window_passes(model, [[0.12, 0.20]], [(0.30, 0.36)]), "另有打击时段时爆发窗口内的蹬伸仍应放行"
    assert not burst_window_passes(model, [[0.12, 0.20]], [(0.30, 0.36)], 1650.0), "另有打击时段时爆发窗口不得免查"

    # 相触窗口：两掌贴合放行，分开 1 px 或穿入 0.5 px 都拒绝。
    assert hand_contact_passes(model, 0.0), "贴合的两掌应放行"
    assert not hand_contact_passes(model, 1.0), "相触窗口里分开 1 px 应被拒绝"
    assert not hand_contact_passes(model, -0.5), "相触窗口里穿入 0.5 px 应被拒绝"
    # 手指覆盖层：握拳放行，三片手指都张开（0°）拒绝。
    assert finger_overlay_passes(model, [-10.0, 0.0, 50.0], 80.0, 86.0), "握拳的手指覆盖层应放行"
    assert not finger_overlay_passes(model, [0.0, 0.0, 0.0], 0.0, 0.0), "张开手指的覆盖层应被拒绝"
    # 挂点旋转：40° 用 0.2 s（峰值 300°/s）放行，用 0.05 s（峰值 1,200°/s）按 720°/s 拒绝；挂在挂点前方的点跟着转。
    slow = item_rotation_sampler(model, 40.0, 0.2)
    assert velocity_gates(slow, sample_times(slow))["pass"], "0.2 s 转 40° 的挂点应放行"
    fast = item_rotation_sampler(model, 40.0, 0.05)
    assert not velocity_gates(fast, sample_times(fast))["pass"], "0.05 s 转 40° 的挂点应被角速度门禁拒绝"
    # 挂点平移：没写 item_offset 时挂点照旧贴在手上；写了就按骨骼位移同一约定挪（Bedrock X 反号回 Blockbench）。
    still, _ = item_offset_sampler(model, None).forward_kinematics(0.3)
    hung, _ = item_offset_sampler(model, [0.0, -9.0, 0.0]).forward_kinematics(0.3)
    socket = model.origins["r_item"]
    drop = [a - b for a, b in zip(hung["r_item"].point(socket), still["r_item"].point(socket))]
    assert abs(math.dist(drop, (0.0, 0.0, 0.0)) - 9.0) < 1e-6, f"item_offset 应把挂点挪 9 像素: {drop}"
    side, _ = item_offset_sampler(model, [2.0, 0.0, 0.0]).forward_kinematics(0.3)
    shift = [a - b for a, b in zip(side["r_item"].point(socket), still["r_item"].point(socket))]
    reference, _ = AnimationSampler(model, {"format_version": "1.8.0", "animations": {"k": {
        "animation_length": 0.4, "bones": {"r_item": {"position": {"0": [2.0, 0, 0]}},
                                           "r_forearm": {"rotation": {"0": [-10, 0, 0], "0.4": [-10, 0, 0]}}}}}}, "k").forward_kinematics(0.3)
    expected = [a - b for a, b in zip(reference["r_item"].point(socket), still["r_item"].point(socket))]
    assert math.dist(shift, expected) < 1e-6, f"item_offset 应与骨骼 position 帧同一约定: {shift} vs {expected}"
    world, _ = slow.forward_kinematics(0.3)
    origin = model.origins["r_item"]
    ahead = (origin[0], origin[1], origin[2] - 4)
    moved = [a - b for a, b in zip(world["r_item"].point(ahead), world["r_hand"].point(ahead))]
    pivot_drift = max(abs(a - b) for a, b in zip(world["r_item"].point(origin), world["r_hand"].point(origin)))
    assert abs(moved[1]) > 2 and pivot_drift < 1e-9, (moved, pivot_drift)
    # 坐地「触地即支撑」（campfire_*、idle_squat*）：原样的烤火循环放行；整个人往地下沉 1 px、臀在地上前后滑 1.5 px 拒绝。
    animations = root / "src/main/resources/assets/kizuna_players_animation/animations"
    warm = load_json(animations / "campfire_warm_loop.animation.json")
    seated = gates_of(model, warm)["ground_and_center"]
    assert seated["pass"] and seated["seated_frame_count"] > 0, seated
    sunk = gates_of(model, shifted_pelvis(warm, lambda time: (0.0, -1.0, 0.0)))["ground_and_center"]
    assert not sunk["pass"] and sunk["min_sole_y_px"] < -0.25, sunk
    slid = gates_of(model, shifted_pelvis(warm, lambda time: (0.0, 0.0, 1.5 * math.sin(math.pi * time / 12) ** 2)))
    slide = slid["ground_and_center"]
    assert not slide["pass"] and slide["seat_slip_px"] > 0.5, slide
    # 日常站姿循环进了 STANDING_LOOP_IDS：原样的叉腰循环放行，两脚跟着胯左右滑 1.2 px 拒绝。
    akimbo = load_json(animations / "idle_akimbo.animation.json")
    assert gates_of(model, akimbo)["ground_and_center"]["pass"], "原样的叉腰循环应放行"
    swayed = gates_of(model, shifted_pelvis(akimbo, lambda time: (1.2 * math.sin(math.pi * time / 12) ** 2, 0.0, 0.0)))
    sway = swayed["ground_and_center"]
    assert sway["standing_checks"] == "applied" and not sway["pass"], sway
    assert max(sway["support_foot_slip_px"].values()) > 0.5, sway
    # 脚滑只看鞋底钉没钉住：两脚跟着胯前后滑 1.2 px 也拒绝（以前只量左右和上下，漏掉前后）；记过旧账的放行，比旧账更深仍拒绝。
    glided = shifted_pelvis(akimbo, lambda time: (0.0, 0.0, 1.2 * math.sin(math.pi * time / 12) ** 2))
    glide = gates_of(model, glided)["ground_and_center"]
    assert not glide["pass"] and max(glide["support_foot_slip_px"].values()) > 0.5, glide
    sampler = AnimationSampler(model, glided, next(iter(glided["animations"])))
    depth = max(glide["support_foot_slip_px"].values())
    assert ground_and_center_gates(sampler, sample_times(sampler), depth)["pass"], "登记过的脚滑旧账应放行"
    assert not ground_and_center_gates(sampler, sample_times(sampler), depth - 0.1)["pass"], "比登记更深的脚滑应拒绝"
    # 踩着脚尖抬跟、以跟为轴拧脚、脚跟滚到脚尖：都不算滑；整只脚平移 1 px 算滑。
    steps = [index / 10 for index in range(11)]
    still_toe, still_heel = [(0.0, 0.0, -4.0)] * 11, [(0.0, 0.0, 2.0)] * 11
    assert planted_foot_slip(still_toe, [(0.0, 2.0 * u, 2.0 - u) for u in steps]) < 1e-9, "抬跟不算滑"
    assert planted_foot_slip([(3.0 * u, 0.0, -4.0 + u) for u in steps], still_heel) < 1e-9, "拧脚不算滑"
    turn = [math.radians(90 * u) for u in steps]
    assert planted_foot_slip([(-3 * math.sin(a), 0.0, -3 * math.cos(a)) for a in turn],
                             [(3 * math.sin(a), 0.0, 3 * math.cos(a)) for a in turn]) < 0.05, "以脚掌为轴旋身不算滑"
    assert planted_foot_slip([(-2 * math.sin(a), -0.07, -2 * math.cos(a)) for a in turn], [(0.0, 0.33, 0.0)] * 11,
                             [(2 * math.sin(a), 0.77, 2 * math.cos(a)) for a in turn]) < 1e-9, "抬着脚跟以前掌旋身不算滑"
    roll_toe = [(0.0, max(0.0, 1.0 - 2 * u), -4.0 + max(0.0, 1.0 - 2 * u)) for u in steps]
    roll_heel = [(0.0, max(0.0, 2 * u - 1.0), 2.0 - max(0.0, 2 * u - 1.0)) for u in steps]
    assert planted_foot_slip(roll_toe, roll_heel) < 0.05, "脚跟滚到脚尖不算滑"
    for axis in ((1.0, 0.0), (0.0, 1.0)):
        slide_points = [[(x + axis[0] * u, 0.0, z + axis[1] * u) for u in steps] for x, z in ((0.0, -4.0), (0.0, 2.0))]
        assert abs(planted_foot_slip(*slide_points) - 1.0) < 1e-6, "整只脚平移 1 px 应量出 1 px"
    # 村民几何：玩家版抱臂放到村民骨架上前臂穿进躯干（拒绝），村民版放行。
    robed = SkeletonModel(load_json(root / "models/robed_skeleton.bbmodel"))
    crossed = load_json(animations / "idle_arms_crossed.animation.json")
    crossed_robed = load_json(animations / "idle_arms_crossed_robed.animation.json")
    assert not gates_of(robed, crossed)["arm_intersection"]["pass"], "玩家版抱臂在村民几何上应穿进躯干"
    assert gates_of(robed, crossed_robed)["arm_intersection"]["pass"], "村民版抱臂在村民几何上应放行"
    # 兵器穿身：同一根棍，挂点离开身前放行，挪到头中央拒绝；记过旧账的深度放行，比旧账更深仍拒绝；空手剪辑不查。
    def staff_gate(offset: tuple[float, float, float], known: dict[str, float] | None = None, name: str = "gun_test"):
        key = "animation.kizuna_players_animation.player." + name
        animation = {"animation_length": 0.1, "bones": {}, "hand": "main", "item_offset": [[0.0, list(offset)], [0.1, list(offset)]]}
        sampler = AnimationSampler(model, {"animations": {key: animation}}, key)
        return weapon_body_gates(sampler, sample_times(sampler), known)

    origin = model.origins["r_item"]
    head = next(element for element in model.elements if model.element_bones.get(element.get("uuid")) == "head"
                and element.get("type") == "cube" and not element.get("inflate"))
    center = [(low + high) / 2 for low, high in zip(head["from"], head["to"])]
    # item_offset 的 X 同 Blockbench，正负号与模型坐标相反
    into_head = (origin[0] - center[0], center[1] - origin[1] - 2.0, center[2] - origin[2])
    outside = (into_head[0] + 12.0, into_head[1], into_head[2])
    clear, pierced = staff_gate(outside), staff_gate(into_head)
    assert clear["applicable"] and clear["pass"], clear
    assert not pierced["pass"] and pierced["deepest"]["head"]["depth_px"] > 3.0, pierced
    depth = pierced["deepest"]["head"]["depth_px"]
    assert staff_gate(into_head, {"head": depth})["pass"], "和旧账一样深应放行"
    assert not staff_gate(into_head, {"head": depth - 0.5})["pass"], "比旧账更深应拒绝"
    assert not staff_gate(into_head, name="walk_test")["applicable"], "没登记持械的剪辑不查"
    # 两手都拿东西的：左手那件离主手很远也要量到。把左上臂往身子里收，盾面、短刀扎进身子应拒绝，零姿态垂在身侧放行。
    def two_hand_gate(name: str, angles: tuple[float, float, float]):
        key = "animation.kizuna_players_animation.player." + name
        animation = {"animation_length": 0.1, "hand": "main", "bones": {"l_upper_arm": {"rotation": {"0": list(angles)}}}}
        sampler = AnimationSampler(model, {"animations": {key: animation}}, key)
        return weapon_body_gates(sampler, sample_times(sampler))

    for name in ("stance_shield_test", "stance_dual_test"):
        assert two_hand_gate(name, (0.0, 0.0, 0.0))["pass"], name
        assert not two_hand_gate(name, (0.0, 0.0, -30.0))["pass"], name + "：左手的东西进了身子应拒绝"
    # 拔、收剪辑只量兵器在手的时段：两秒长，兵器有一秒在头里。
    def marked_gate(name: str, inside: tuple[float, float], marker: dict[float, str]):
        key = "animation.kizuna_players_animation.player." + name
        keys = [(0.0, inside[0] <= 0.0), (inside[0] - 0.01, False), (inside[0], True), (inside[1], True), (inside[1] + 0.01, False), (2.0, inside[1] >= 2.0)]
        offsets = [[time, list(into_head if pierced else outside)] for time, pierced in sorted(keys) if 0.0 <= time <= 2.0]
        animation = {"animation_length": 2.0, "bones": {}, "hand": "main", "item_offset": offsets,
                     "timeline": {str(time): [event] for time, event in marker.items()}}
        sampler = AnimationSampler(model, {"animations": {key: animation}}, key)
        return weapon_body_gates(sampler, [index / 60 for index in range(121)])

    draw, stow = "iron_hoop_sheath_draw", "iron_hoop_sheath_stow"
    assert not marked_gate(draw, (1.4, 1.8), {1.0: "equip"})["pass"], "剑到手以后穿头应拒绝"
    assert marked_gate(draw, (0.2, 0.6), {1.0: "equip"})["pass"], "剑还在鞘里、空手过肩应放行"
    assert not marked_gate(stow, (0.2, 0.6), {1.0: "release"})["pass"], "剑回鞘以前穿头应拒绝"
    assert marked_gate(stow, (1.4, 1.8), {1.0: "release"})["pass"], "剑回了鞘、空手过肩应放行"
    assert not marked_gate(draw, (0.2, 0.6), {})["pass"], "没有标记的照旧全程量"
    assert not marked_gate("piglin_sword_gold_splash", (1.4, 1.8), {1.0: "release"})["pass"], "撒东西的 release 不算兵器离手"
    # 门禁认的换手时刻和 held_moments.json 对得上；Quickbar 的测试拿它自己读到的时刻对同一张表，两边改了哪边都会红。
    moments = load_json(root / "src/main/resources/assets/kizuna_players_animation/held_moments.json")
    read = {}
    for path in animations.glob("*.animation.json"):
        name = path.name.removesuffix(".animation.json")
        # 只收鞘的拔、收；拔惊蛰（player_thunder_draw）也叫 _draw，剑全程在手里，没有换手时刻，不进这张表。
        if weapon_of(name) and name.endswith(("_sheath_draw", "_sheath_stow")):
            document = load_json(path)
            start, end = weapon_held_window(AnimationSampler(model, document, next(iter(document["animations"]))))
            read[name] = {"equip": start} if name.endswith("_draw") else {"release": end}
    assert read == moments, (read, moments)
    print("旧伪造 attack_main 夹具被相关性、主链错峰、多轴门禁全部拒绝")
    print(f"correlation ratio={correlation['ratio']:.3f}, pairs={correlation['correlated_pair_count']}")
    print(f"peak order={peak_order['peak_times_s']}")
    print(f"multi-axis bones={multi_axis['count']}")
    print("爆发窗口只放宽窗口内的蹬伸峰值")
    print("相触窗口拒绝分开与穿入；手指覆盖层拒绝张开的手指")
    print("item_rotation 绕挂点转手持物，转得过快被角速度门禁拒绝")
    print("item_offset 按骨骼位移同一约定挪挂点，没写时挂点不动")
    print(f"触地即支撑：沉地 1 px 拒绝（最低点 {sunk['min_sole_y_px']:.2f} px），"
          f"臀滑 1.5 px 拒绝（{slide['seat_slip_px']:.2f} px）")
    print(f"日常站姿循环按站立口径查：两脚跟着滑 1.2 px 拒绝（{max(sway['support_foot_slip_px'].values()):.2f} px）")
    print("村民几何：玩家版抱臂穿进袍子被拒绝，村民版放行")
    print("兵器穿身：拔、收剪辑只量兵器在手的时段；没标记的全程量")
    print("兵器穿身：棍横在身前放行，挪进头里拒绝；旧账只许变浅")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
