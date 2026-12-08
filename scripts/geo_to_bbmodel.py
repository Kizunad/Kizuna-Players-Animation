"""把一份基岩版实体几何（.geo.json）转成门禁和出图读的骨架 .bbmodel（只有骨和方块，不带贴图和 UV）。

用于非人形骨架（四足）的门禁档案：几何由生物附属生成（例如 PA-Mobs 的 geometry.mob.ravager），本仓存一份转好的骨架，
门禁不依赖别的仓。坐标照 PA Skeleton：x 取反；方块自身的转角换成 Blockbench 元素转角（-rx, ry, -rz），
绕方块的 pivot 转，和运行时的 translate·rotateZYX(-rz, ry, -rx)·translate 一致。

用法：python3 scripts/geo_to_bbmodel.py <geo.json> <identifier> <out.bbmodel>
"""
from __future__ import annotations

import argparse
import json
import uuid
from pathlib import Path
from typing import Any

NAMESPACE = uuid.UUID("6f0b1f4e-6a53-4bb4-9d55-2f1c3b5e8a10")


def _uid(*parts: str) -> str:
    return str(uuid.uuid5(NAMESPACE, "/".join(parts)))


def convert(document: dict[str, Any], identifier: str) -> dict[str, Any]:
    geometry = next(g for g in document["minecraft:geometry"] if g["description"]["identifier"] == identifier)
    bones = {bone["name"]: bone for bone in geometry["bones"]}
    children: dict[str | None, list[str]] = {}
    for bone in geometry["bones"]:
        children.setdefault(bone.get("parent"), []).append(bone["name"])
    elements: list[dict[str, Any]] = []

    def outline(name: str) -> dict[str, Any]:
        bone = bones[name]
        px, py, pz = bone.get("pivot", (0, 0, 0))
        uuids = []
        for index, cube in enumerate(bone.get("cubes", [])):
            (ox, oy, oz), (sx, sy, sz) = cube["origin"], cube["size"]
            inflate = float(cube.get("inflate", 0))
            element = {"name": f"{name}_{index}", "type": "cube", "uuid": _uid(identifier, name, str(index)),
                       "from": [-(ox + sx) - inflate, oy - inflate, oz - inflate],
                       "to": [-ox + inflate, oy + sy + inflate, oz + sz + inflate],
                       "origin": [-px, py, pz], "rotation": [0, 0, 0], "part": cube.get("part", "")}
            if "rotation" in cube:
                cx, cy, cz = cube["pivot"]
                rx, ry, rz = cube["rotation"]
                element["origin"] = [-cx, cy, cz]
                element["rotation"] = [-rx, ry, -rz]
            elements.append(element)
            uuids.append(element["uuid"])
        return {"name": name, "origin": [-px, py, pz], "rotation": [0, 0, 0], "uuid": _uid(identifier, "bone", name),
                "children": uuids + [outline(child) for child in children.get(name, [])]}

    description = geometry["description"]
    return {"meta": {"format_version": "4.10", "model_format": "bedrock", "box_uv": False},
            "name": identifier.split(".")[-1], "model_identifier": identifier.removeprefix("geometry."),
            "resolution": {"width": description.get("texture_width", 64),
                           "height": description.get("texture_height", 64)},
            "source": identifier,
            "elements": elements, "outliner": [outline(root) for root in children.get(None, [])],
            "textures": [], "animations": []}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("geo", type=Path)
    parser.add_argument("identifier")
    parser.add_argument("out", type=Path)
    args = parser.parse_args()
    model = convert(json.loads(args.geo.read_text(encoding="utf-8")), args.identifier)
    if args.out.exists():
        # 剪辑的关键帧存在这份模型里（export_bbmodel_animation.py 从这里导出），重生成几何时原样保留。
        model["animations"] = json.loads(args.out.read_text(encoding="utf-8")).get("animations", [])
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(model, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
