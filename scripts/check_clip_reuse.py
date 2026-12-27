#!/usr/bin/env python3
"""剪辑借用检查：一个动作只许一处用，换名字、改速度、左右镜像冒充新剪辑都拦（用户 12-04 规矩，orch 12-16 要求接进检查）。

查四层：
1. 索引：两个 ID 指向同一个 JSON 文件。
2. 指纹：去掉名字和元数据，只留骨骼通道和关键帧，算精确指纹；相同即重复。
3. 近似：每段按归一化时间（整体缩放后相同也算）取样全身各通道，原样、左右镜像、循环段错相位都比，
   全身均方根差小于阈值（默认 1.5°，位置 1 像素折 5°）的列为近似重复。
4. 映射（可选，跨仓时传参）：--books 指功法数据目录（*.txtpb 的 presentation id，按宿主的规则去命名空间、加 _off
   解到剪辑）；同一剪辑被两本书用即借用。--substitutes 指 PA-Mobs 的 MobClipSubstitutes.java：两种生物换到同一剪辑即借用。

允许的写在 scripts/clip_reuse_allow.json：
- variant_suffixes：同一动作给别的手、别的骨架、别的方向出的变体（_off、_robed、左右），去掉后缀同名即算一族，族内相似不报。
- common_pool：用户允许共用的日常动作池（吃喝、坐卧、走跑跳游攀、拾放、开关门箱、挨打倒地、翻书看卷），按 ID 前缀列，
  池内的剪辑被谁用、和谁相似都不报，单列在报告里。
- beast_pool：兽类的日常池。species 按骨架列物种，actions 列动作；同一套骨架的两个物种，同一个日常动作（走跑、落地、受击、倒毙）
  可以相似，左右受击算一个动作。breeds 是同一物种的不同个体（各匹马）：体形不同，同一个动作按自己的骨架另解一份，
  <个体>_<动作> 一律当成 <物种>_<动作> 来比，同名的算一族；和别的动作、别的物种照查。rig_actions 是只给某套骨架加的（鸟在空中的扇翅、滑翔、受击、坠落）。站相、招式、叫声这些认得出是哪种兽的动作不在池里，照查。
- pairs：逐对放行的（写清理由，例如同一动作族按参数出的高低变体）。

用法：python3 scripts/check_clip_reuse.py [--books DIR …] [--substitutes FILE] [--threshold 1.5] [--json]
有违规退出码 1。
"""

from __future__ import annotations

import argparse
import hashlib
import json
import re
import subprocess
import sys
from collections import defaultdict
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src/main/resources/assets/kizuna_players_animation"
INDEX = ASSETS / "player_anim_index.json"
ALLOW = Path(__file__).resolve().parent / "clip_reuse_allow.json"
SAMPLES = 48
ACTIVE_DEG = 2.0            # 标准差超过这么多度的通道才算在动
RELATIVE_CAP = 8.0          # 比例判据只在绝对差小于这么多度时用
POSITION_DEGREES_PER_PX = 5.0
CHANNELS = ("rotation", "position")
HANDED_PREFIXES = ("yunxi_", "xunxi_", "taiji_", "changbing_", "door_breaker_", "wayfarer_", "dao_", "chui_", "gun_", "wj_",
                   "piglin_sword_")


def keyframes(channel) -> list[tuple[float, list[float]]]:
    if isinstance(channel, list):
        return [(0.0, [float(v) for v in channel])]
    out = []
    for t, v in channel.items():
        if isinstance(v, dict):
            v = v.get("post", v.get("vector", v.get("pre")))
        out.append((float(t), [float(x) for x in v]))
    return sorted(out)


def load_clips() -> dict[str, dict]:
    index = json.loads(INDEX.read_text(encoding="utf-8"))["animations"]
    clips = {}
    for entry in index:
        path = ASSETS / entry["file"]
        if not path.exists():
            continue
        doc = json.loads(path.read_text(encoding="utf-8"))
        anim = next(iter(doc["animations"].values()))
        bones = {}
        for bone, chans in anim.get("bones", {}).items():
            bones[bone] = {c: keyframes(chans[c]) for c in CHANNELS if c in chans}
        clips[entry["id"]] = {"file": entry["file"], "length": float(anim.get("animation_length", 0) or 0),
                              "loop": bool(anim.get("loop", False)), "bones": bones, "rig": entry.get("rig", "humanoid")}
    return index, clips


def exact_fingerprint(clip: dict) -> str:
    h = hashlib.sha1()
    h.update(f"{clip['length']:.4f}".encode())
    for bone in sorted(clip["bones"]):
        for c in CHANNELS:
            for t, v in clip["bones"][bone].get(c, []):
                h.update(f"{bone}/{c}/{t:.4f}/{','.join(f'{x:.3f}' for x in v)};".encode())
    return h.hexdigest()


def mirror_name(bone: str) -> str:
    if bone.startswith("l_"):
        return "r_" + bone[2:]
    if bone.startswith("r_"):
        return "l_" + bone[2:]
    return bone


def sample(clip: dict, bone_list: list[str], mirrored: bool) -> np.ndarray:
    """按归一化时间取样，返回 (SAMPLES, 骨数×6)。镜像：左右骨对调，转角的 y、z 取反，位置的 x 取反。"""
    us = np.linspace(0.0, 1.0, SAMPLES, endpoint=not clip["loop"])
    length = clip["length"] if clip["length"] > 0 else 1.0
    cols = []
    for bone in bone_list:
        src = mirror_name(bone) if mirrored else bone
        chans = clip["bones"].get(src, {})
        for c in CHANNELS:
            keys = chans.get(c)
            if not keys:
                cols.extend([np.zeros(SAMPLES)] * 3)
                continue
            ts = np.array([k[0] for k in keys])
            vs = np.array([k[1] for k in keys])
            sign = np.ones(3)
            if mirrored:
                sign = np.array([1.0, -1.0, -1.0]) if c == "rotation" else np.array([-1.0, 1.0, 1.0])
            scale = 1.0 if c == "rotation" else POSITION_DEGREES_PER_PX
            for axis in range(3):
                cols.append(np.interp(us * length, ts, vs[:, axis]) * sign[axis] * scale)
    return np.stack(cols, axis=1)


def family(clip_id: str, suffixes: list[str]) -> str:
    changed = True
    while changed:
        changed = False
        for s in suffixes:
            if clip_id.endswith(s):
                clip_id = clip_id[: -len(s)]
                changed = True
    return clip_id


def in_pool(clip_id: str, pool: list[str]) -> bool:
    return any(clip_id == p or clip_id.startswith(p) for p in pool)


def species_name(clip_id: str, rig: str, pool: dict) -> str:
    """同一物种不同个体的剪辑换成物种的名字：nag_buck → horse_buck。只认登记过的个体、只在兽骨架上。"""
    if rig == "beast":
        for species, breeds in pool.get("breeds", {}).items():
            for breed in breeds:
                if clip_id.startswith(breed + "_"):
                    return species + clip_id[len(breed):]
    return clip_id


def beast_action(clip_id: str, rig: str, pool: dict) -> tuple[str, str] | None:
    """兽类日常池里的剪辑拆成（物种，动作）；不在池里返回 None。物种只在它自己那套骨架的名单里认。"""
    clip_id = species_name(clip_id, rig, pool)
    actions = [*pool.get("actions", []), *pool.get("rig_actions", {}).get(rig, [])]
    for species in pool.get("species", {}).get(rig, []):
        if clip_id.startswith(species + "_") and (action := clip_id[len(species) + 1:]) in actions:
            return species, action[:-2] if action.endswith(("hurt_l", "hurt_r")) else action
    return None


def in_beast_pool(ids: list[str], clips: dict, pool: dict) -> bool:
    """这几段是不是同一套骨架上的同一个日常动作。"""
    if any(i not in clips for i in ids) or len({clips[i]["rig"] for i in ids}) != 1:
        return False
    actions = [beast_action(i, clips[i]["rig"], pool) for i in ids]
    return all(actions) and len({a[1] for a in actions}) == 1


def near_pairs(clips: dict, threshold: float, relative: float) -> list[tuple[str, str, float, str, float]]:
    by_rig = defaultdict(list)
    for cid, clip in clips.items():
        by_rig[clip["rig"]].append(cid)
    found = []
    for rig, ids in by_rig.items():
        bones = sorted({b for cid in ids for b in clips[cid]["bones"]})
        plain = np.stack([sample(clips[c], bones, False) for c in ids])        # (n, S, F)
        mirror = np.stack([sample(clips[c], bones, True) for c in ids])
        n, s, f = plain.shape
        flat = plain.reshape(n, -1)
        sq = (flat ** 2).sum(1)
        loops = [i for i, c in enumerate(ids) if clips[c]["loop"]]

        def rms(a: np.ndarray) -> np.ndarray:
            d2 = sq[:, None] + (a ** 2).sum(1)[None, :] - 2 * flat @ a.T
            return np.sqrt(np.maximum(d2, 0) / (s * f))

        best = rms(flat)
        how = np.full(best.shape, "", dtype=object)
        m = rms(mirror.reshape(n, -1))
        how[m < best] = "镜像"
        best = np.minimum(best, m)
        # 循环段：错相位后相同也算（只在循环之间比）。
        if loops:
            # 所有相位的互相关一次用 FFT 算：corr[i, j, k] = Σ_t a_i(t)·b_j(t−k)，再取最大的那个相位。
            li = np.array(loops)
            fa = np.fft.rfft(plain[li], axis=1)                            # (L, K, F)
            for src, tag in ((plain, "错相位"), (mirror, "镜像错相位")):
                fb = np.fft.rfft(src[li], axis=1)
                cross = np.einsum("ikf,jkf->ijk", fa, np.conj(fb), optimize=True)
                corr = np.fft.irfft(cross, n=s, axis=2).max(axis=2)
                bsq = (src[li].reshape(len(li), -1) ** 2).sum(1)
                d = np.sqrt(np.maximum(sq[li][:, None] + bsq[None, :] - 2 * corr, 0) / (s * f))
                sub = best[np.ix_(li, li)]
                sub_how = how[np.ix_(li, li)]
                sub_how[d < sub - 1e-9] = tag
                how[np.ix_(li, li)] = sub_how
                best[np.ix_(li, li)] = np.minimum(sub, d)
        # 动得多少：各自偏离本段平均姿势的均方根。差值按两段里动得多的那段折成比例，动作幅度大的剪辑改几度也逃不过。
        # 只比动的通道：两段里任一段标准差超过 ACTIVE_DEG 的通道。不动的骨（手指、站着的腿）会把差和幅度一起摊薄。
        # 差值按这些通道上动得多的那段的幅度折成比例：幅度大的招式改几度、换个名字也逃不过。
        for i in range(n):
            for j in range(i + 1, n):
                d = min(best[i, j], best[j, i])
                if d >= RELATIVE_CAP and d >= threshold:
                    continue
                a = plain[i]
                candidates = [(plain[j], "原样"), (mirror[j], "镜像")]
                if clips[ids[i]]["loop"] and clips[ids[j]]["loop"]:
                    candidates += [(np.roll(src[j], k, axis=0), tag) for k in range(1, s)
                                   for src, tag in ((plain, "错相位"), (mirror, "镜像错相位"))]
                b, tag = min(candidates, key=lambda c: float(((a - c[0]) ** 2).mean()))
                active = (a.std(axis=0) > ACTIVE_DEG) | (b.std(axis=0) > ACTIVE_DEG)
                if not active.any():
                    ratio = float("inf")              # 两段都几乎不动：只按绝对差判
                else:
                    d_active = float(np.sqrt(((a[:, active] - b[:, active]) ** 2).mean()))
                    m = max(float(np.sqrt(((a[:, active] - a[:, active].mean(0)) ** 2).mean())),
                            float(np.sqrt(((b[:, active] - b[:, active].mean(0)) ** 2).mean())))
                    ratio = d_active / m
                if d < threshold or (d < RELATIVE_CAP and ratio < relative):
                    found.append((ids[i], ids[j], float(d), tag, float(ratio)))
    return found


def book_uses(dirs: list[Path]) -> dict[str, set[str]]:
    uses: dict[str, set[str]] = defaultdict(set)
    for d in dirs:
        # 只看仓里登记的文件：build/、run/ 里有别的仓数据的拷贝。
        listed = subprocess.run(["git", "-C", str(d), "ls-files", "*.txtpb"], capture_output=True, text=True)
        tracked = [d / line for line in listed.stdout.split()] if listed.returncode == 0 else sorted(d.rglob("*.txtpb"))
        for f in tracked:
            text = f.read_text(encoding="utf-8")
            for m in re.finditer(r'presentation\s*\{\s*id:\s*"([^"]+)"', text):
                path = m.group(1).split(":", 1)[-1]
                uses[path].add(f"{d.name}/{f.stem}")
                if path.startswith(HANDED_PREFIXES):
                    uses[path + "_off"].add(f"{d.name}/{f.stem}")
    return uses


def substitute_uses(java: Path) -> dict[str, set[str]]:
    text = java.read_text(encoding="utf-8")
    uses: dict[str, set[str]] = defaultdict(set)
    tables = {}
    for m in re.finditer(r"Map<String, String>\s+(\w+)\s*=\s*Map\.(?:of|ofEntries)\((.*?)\);", text, re.S):
        tables[m.group(1)] = re.findall(r'"([^"]+)"\s*\)?\s*,\s*(?:Map\.entry\()?\s*"([^"]+)"', m.group(2))
    for m in re.finditer(r'"(minecraft:[\w_]+)"\s*,\s*(\w+)', text):
        for _, target in tables.get(m.group(2), []):
            uses[target].add(m.group(1))
    return uses


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--books", nargs="*", type=Path, default=[])
    parser.add_argument("--substitutes", type=Path)
    parser.add_argument("--threshold", type=float, default=1.5)
    parser.add_argument("--relative", type=float, default=0.25)
    parser.add_argument("--review", type=float, default=0.6,
                        help="比例在 --relative 和这个值之间的列为「待人看」，不算失败")
    parser.add_argument("--json", action="store_true")
    args = parser.parse_args()
    allow = json.loads(ALLOW.read_text(encoding="utf-8"))
    suffixes, pool = allow["variant_suffixes"], allow["common_pool"]
    beasts = allow.get("beast_pool", {})
    allowed_pairs = {tuple(sorted(p["ids"])) for p in allow.get("pairs", [])}
    # 待换：主线上已有、已报 orch 排了重做的；照样列出来，但不让检查失败。新出现的一律失败。
    pending_ids = {i for p in allow.get("pending", []) for i in p["ids"]}
    index, clips = load_clips()
    clips = {k: v for k, v in clips.items() if not in_pool(k, allow.get("ignore", []))}

    violations, pooled, pending = [], [], []

    def named(clip_id: str) -> str:
        return species_name(clip_id, clips[clip_id]["rig"] if clip_id in clips else "", beasts)

    def report(kind: str, ids: list[str], detail: str) -> None:
        item = {"kind": kind, "ids": ids, "detail": detail}
        if all(in_pool(i, pool) for i in ids if i in clips) or tuple(sorted(map(named, ids))) in allowed_pairs \
                or in_beast_pool(ids, clips, beasts):
            pooled.append(item)
        elif any(family(i, suffixes) in pending_ids for i in ids):
            pending.append(item)
        else:
            violations.append(item)

    files = defaultdict(list)
    for e in index:
        files[e["file"]].append(e["id"])
    for f, ids in files.items():
        if len(ids) > 1:
            report("索引同文件", ids, f)

    prints = defaultdict(list)
    for cid, clip in clips.items():
        prints[exact_fingerprint(clip)].append(cid)
    exact = {tuple(sorted(v)) for v in prints.values() if len(v) > 1}
    for ids in sorted(exact):
        report("精确指纹相同", list(ids), "关键帧逐值相同")

    review = []
    for a, b, d, how, ratio in near_pairs(clips, args.threshold, args.review):
        if tuple(sorted((a, b))) in exact:
            continue
        if family(named(a), suffixes) == family(named(b), suffixes):
            continue
        detail = f"{how}后均方根差 {d:.2f}°，占动作幅度 {ratio:.0%}"
        if d < args.threshold or ratio < args.relative:
            report("近似重复", [a, b], detail)
        elif tuple(sorted((named(a), named(b)))) not in allowed_pairs and not in_beast_pool([a, b], clips, beasts):
            review.append({"kind": "待人看", "ids": [a, b], "detail": detail})

    if args.books:
        for clip_id, books in sorted(book_uses(args.books).items()):
            if len(books) > 1:
                report("多书共用", [clip_id], "、".join(sorted(books)))
    if args.substitutes:
        for clip_id, types in sorted(substitute_uses(args.substitutes).items()):
            if len(types) > 1:
                report("多种生物换到同一剪辑", [clip_id], "、".join(sorted(types)))

    if args.json:
        print(json.dumps({"violations": violations, "pending": pending, "common_pool_or_allowed": pooled, "review": review}, ensure_ascii=False, indent=1))
    else:
        print(f"剪辑 {len(clips)} 段；违规 {len(violations)} 组；待换 {len(pending)} 组；公共池/放行 {len(pooled)} 组")
        for v in violations:
            print(f"违规 {v['kind']}：{' / '.join(v['ids'])}（{v['detail']}）")
        for v in pending:
            print(f"待换 {v['kind']}：{' / '.join(v['ids'])}（{v['detail']}）")
        for v in pooled:
            print(f"放行 {v['kind']}：{' / '.join(v['ids'])}（{v['detail']}）")
        for v in review:
            print(f"待人看：{' / '.join(v['ids'])}（{v['detail']}）")
    return 1 if violations else 0


if __name__ == "__main__":
    sys.exit(main())
