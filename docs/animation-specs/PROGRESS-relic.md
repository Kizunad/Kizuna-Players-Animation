# 镇场之宝 7 段

需求单：handoff/i5-c4-c8-work/wild-loot/relics/README.md。作者脚本：MotionBricks-Intergrate-Test/scripts/author_relic_pa.py（设计在 relic_actions.py，逐帧解算后一次性段过 SOMA），`import_animc_pa.py --set relic` 接进 `models/player_skeleton_classic/relic.bbmodel`。
只做玩家骨架，粗臂、细臂都要过门禁。

| 剪辑 | 中文名 | 时长 | 播法 | 起 → 止 | 事件（秒） | 失衡窗口 |
|---|---|---|---|---|---|---|
| `player_thunder_grip` | 拔惊蛰·握柄 | 2.25 s | 一次 | 平和站姿 → 较劲首帧 | 0.72 step_l；1.52 grab | — |
| `player_thunder_strain` | 拔惊蛰·较劲 | 4.00 s | 循环 | 首尾相接 | — | — |
| `player_thunder_jolt` | 拔惊蛰·雷震退 | 2.50 s | 一次 | 较劲首帧 → 平和站姿 | 0.20 release；0.74 step_r；2.10 step_r | — |
| `player_thunder_draw` | 拔惊蛰·拔出举起 | 3.25 s | 一次 | 较劲首帧 → 平和站姿 | 0.30 grab；1.04 step_r | — |
| `idle_frost_keeper_sit` | 守霜信·打坐 | 8.00 s | 循环 | 首尾相接 | — | — |
| `gesture_frost_keeper_stir` | 守霜信·肩一动 | 1.75 s | 停末帧 | 盘坐 → 盘坐 | — | — |
| `gesture_frost_keeper_wake` | 守霜信·睁眼起身 | 3.00 s | 停末帧 | 盘坐 → 平和站姿 | 1.80 step_r；2.00 step_l | [[1.53, 1.59], [1.68, 1.79]] |

## 怎么接
- 拔惊蛰：握柄 → 较劲（循环）→ 雷震退，或者 → 拔出举起。人站在剑正面 13 像素处，和石头底平；剑首离地 16.7、握把 10–15（世界像素）。
- 守霜信的人：打坐（循环）→ 肩一动（回到打坐）→ 睁眼起身，停在平和站姿。
- 打坐是循环活计，不能只用播放命令播，日常站姿会盖上来：走 PA-Mobs 的活计标签 `idle.<名>`，或给人打 `calm.hands_down`。

## 门禁口径
- `idle_frost_keeper_`、`gesture_frost_keeper_`、`player_thunder_` 按触地即支撑查（GROUND_SUPPORT_PREFIXES）：盘坐、弓步俯身。
- `player_thunder_draw` 登记成持剑（WEAPON_PREFIXES），量剑身穿不穿头和躯干。
