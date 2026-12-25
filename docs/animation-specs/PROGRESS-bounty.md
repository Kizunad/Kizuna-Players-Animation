# 揭榜（第一步）15 段

需求单：handoff/i5-c4-c8-work/BOUNTY-BOARD-DESIGN.md §七第 1–14 段。作者脚本：MotionBricks-Intergrate-Test/scripts/author_bounty_pa.py
（设计在 bounty_actions.py，逐帧解算后过 SOMA），`import_bounty_pa.py` 接进 `models/player_skeleton_classic/bounty.bbmodel`。
只做玩家骨架，粗臂、细臂都过门禁。

| 剪辑 | 中文名 | 时长 | 播法 | 事件（秒） | 失衡窗口 |
|---|---|---|---|---|---|
| `idle_fugitive_eat` | 逃犯·啃干粮 | 6.00 s | 循环 | — | — |
| `idle_fugitive_kneel` | 逃犯·跪地等发落 | 4.00 s | 循环 | — | — |
| `gesture_fugitive_recognized` | 逃犯·被认出 | 1.75 s | 停末帧 | 0.14 release；0.70 step_r；0.90 equip；1.06 step_l | [[1.43, 1.59]] |
| `gesture_fugitive_yield` | 逃犯·认输 | 2.25 s | 停末帧 | 0.40 release；0.80 step_r；1.08 step_l | — |
| `gesture_fugitive_explain` | 逃犯·分辩 | 3.20 s | 停末帧 | — | — |
| `gesture_fugitive_give_key` | 逃犯·交钥匙 | 2.25 s | 停末帧 | 0.76 grab；1.60 release | — |
| `gesture_fugitive_leave` | 逃犯·离开 | 2.50 s | 停末帧 | 0.66 step_l；1.30 step_r；1.70 step_l | — |
| `gesture_runner_greet` | 差人·问话 | 2.00 s | 停末帧 | 0.48 step_r；1.83 step_r | [[0.3, 0.4], [1.6, 1.77]] |
| `gesture_runner_check_proof` | 差人·验信物 | 3.25 s | 停末帧 | 0.48 step_l；0.56 grab；2.96 step_l | [[0.36, 0.42]] |
| `gesture_runner_pay` | 差人·付赏钱 | 2.50 s | 停末帧 | 0.46 grab；1.70 release | — |
| `gesture_runner_check_captive` | 差人·验犯人 | 2.50 s | 停末帧 | 0.52 step_l；0.88 grab；1.80 release；2.20 step_l | [[0.33, 0.47], [1.85, 2.07]] |
| `gesture_runner_take_chain` | 差人·接锁链 | 2.25 s | 停末帧 | 0.40 grab；1.50 step_r；2.06 step_r | [[1.3, 1.44], [1.83, 2.0]] |
| `player_take_notice` | 玩家·揭榜文 | 2.00 s | 一次 | 0.42 step_l；0.52 grab；1.22 step_l | — |
| `player_compare_notice` | 玩家·举榜比对 | 2.25 s | 一次 | — | — |
| `player_present_proof` | 玩家·交信物 | 1.75 s | 一次 | 0.44 grab；1.24 release | — |

## 怎么接
- 逃犯：啃干粮（循环）→ 被认出 → 架势 → 认输 → 跪地等发落（循环）→ 分辩、交钥匙（都回到跪地循环）→ 离开 → 平和站姿。
- 差人和玩家各段从平和站姿起、回到平和站姿。
- **NPC 循环活计不能只用播放命令播**：`idle_fugitive_eat`、`idle_fugitive_kneel` 要走 PA-Mobs 的活计标签 `idle.<名>`，或给人打 `calm.hands_down`。
  不然日常站姿隔一阵自己换成叉腰、袖手，盖在循环上面（实拍里 1 秒后就站起来了）。

## 和需求单不同处
- 多一段 `idle_fugitive_kneel`：认输之后跪着等玩家拿主意，分辩、交钥匙、离开都从它的首帧接起。
- ID 按 PA-Mobs 标签的写法加了 `gesture_`、`idle_` 前缀。
- 逃犯、差人没有 `_robed` 版：两人用玩家骨架的专属皮肤。

## 门禁口径
- `idle_fugitive_`、`gesture_fugitive_` 按触地即支撑查（GROUND_SUPPORT_PREFIXES）：蹲、跪、手撑地都算支撑。
- `gesture_fugitive_`、`gesture_runner_` 可以登记失衡窗口，只开在迈步那一瞬。
