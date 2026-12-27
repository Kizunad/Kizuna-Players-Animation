# 弩和猎弓 14 段

需求单：handoff/i5-c4-c8-work/CROSSBOW-CLIPS.md。作者脚本：MotionBricks-Intergrate-Test/scripts/author_crossbow_pa.py（设计在 crossbow_actions.py，逐帧解算后一次性段过 SOMA），`import_animc_pa.py --set crossbow` 接进 `models/player_skeleton_classic/crossbow.bbmodel`。
只做玩家骨架，粗臂、细臂都要过门禁。

| 剪辑 | 中文名 | 时长 | 播法 | 起 → 止 | 事件（秒） | 失衡窗口 |
|---|---|---|---|---|---|---|
| `hand_crossbow_charge` | 手弩·上弦搭矢 | 0.90 s | 停末帧 | 平和站姿 → 自己的末帧 | 0.23 grab；0.47 release | — |
| `hand_crossbow_hold` | 手弩·平举 | 2.80 s | 循环 | 首尾相接 | — | — |
| `hand_crossbow_fire` | 手弩·射 | 0.50 s | 停末帧 | 平举 → 平和站姿 | 0.05 release | [[0.16, 0.44]] |
| `repeating_crossbow_load` | 连弩·装匣 | 3.50 s | 停末帧 | 平和站姿 → 端弩 | 0.56 grab；1.28 grab | [[0.15, 0.34], [2.58, 2.75]] |
| `repeating_crossbow_hold` | 连弩·端着 | 3.00 s | 循环 | 首尾相接 | — | — |
| `repeating_crossbow_fire` | 连弩·扳杠射 | 0.50 s | 停末帧 | 端弩 → 端弩 | 0.31 release | — |
| `hunting_bow_draw` | 猎弓·拉弓撒放 | 1.90 s | 停末帧 | 平和站姿 → 自己的末帧 | 0.35 grab；1.60 release | [[0.08, 0.22], [0.33, 0.45]] |

## 怎么接
- 每段都有 `_off`，是主手版的左右镜像；表里只列主手。
- 手弩：上弦搭矢 → 平举（循环）→ 射。连弩：装匣 → 端着（循环）→ 扳杠射，连着射首尾同一姿势。
- 七段都是优先级 24、`upper_while_moving`：走着的时候腿听底层。
- 猎弓 1.0 秒拉满，`loop_region` 1.0–1.6 可以一直拉着，1.60 撒放；0.3 秒起跟着视线俯仰。

## 和需求单不同处
- 手弩射 0.50 秒（单子 0.35 秒），猎弓连撒放和收势共 1.90 秒（单子只写了满弓 1.00 秒）。
- 连弩弩托抵在右胯，不是腹前；端着时弩身斜约 40 度。
