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

## 第二步 14 段

需求单同上，第七节第 15–24 段，另加连接用的几段。作者脚本：MotionBricks-Intergrate-Test/scripts/author_outlaw_pa.py（设计在 outlaw_actions.py，逐帧解算后一次性段过 SOMA），`import_animc_pa.py --set outlaw` 接进 `models/player_skeleton_classic/bounty.bbmodel`。
只做玩家骨架，粗臂、细臂都要过门禁。

| 剪辑 | 中文名 | 时长 | 播法 | 起 → 止 | 事件（秒） | 失衡窗口 |
|---|---|---|---|---|---|---|
| `idle_outlaw_whet` | 头目·磨刀 | 5.00 s | 循环 | 首尾相接 | — | — |
| `gesture_outlaw_recognized` | 头目·认出 | 2.35 s | 停末帧 | 坐着磨刀 → 架势 | 1.36 step_r | [[2.01, 2.15]] |
| `gesture_outlaw_yield` | 头目·认输 | 2.25 s | 停末帧 | 架势 → 扶刀跪 | 0.72 step_l；1.26 step_r | [[0.4, 0.67]] |
| `idle_outlaw_kneel` | 头目·扶刀跪着 | 4.00 s | 循环 | 首尾相接 | — | — |
| `gesture_outlaw_bargain` | 头目·买命 | 2.65 s | 停末帧 | 扶刀跪 → 扶刀跪 | 0.48 grab | — |
| `gesture_outlaw_give_scarf` | 头目·摔缠头 | 2.00 s | 停末帧 | 扶刀跪 → 扶刀跪 | 0.50 grab；1.02 release | — |
| `gesture_outlaw_leave` | 大头目·起身离开 | 3.00 s | 停末帧 | 扶刀跪 → 平和站姿 | 1.10 grab；1.36 step_r；2.14 release | — |
| `gesture_grave_robber_leave` | 盗墓贼·起身离开 | 3.25 s | 停末帧 | 抱头缩着 → 平和站姿 | 0.84 step_r；1.14 step_l；1.62 step_r；1.84 step_l；2.06 step_r；2.34 step_l | [[0.01, 0.4], [0.68, 0.8]] |
| `idle_grave_robber_sift` | 盗墓贼·翻土 | 5.50 s | 循环 | 首尾相接 | — | — |
| `gesture_grave_robber_throw_dirt` | 盗墓贼·扬土就跑 | 1.90 s | 停末帧 | 蹲着翻土 → 平和站姿 | 0.24 equip；0.90 release | [[0.56, 0.62]] |
| `gesture_grave_robber_yield` | 盗墓贼·抱头 | 2.00 s | 停末帧 | 架势 → 抱头缩着 | 0.78 step_r；1.06 step_l | [[0.71, 0.85], [1.08, 1.4], [1.53, 1.84]] |
| `idle_grave_robber_cower` | 盗墓贼·缩着发抖 | 4.00 s | 循环 | 首尾相接 | — | [[0.06, 1.14], [1.25, 2.69]] |
| `gesture_grave_robber_confess` | 盗墓贼·往外掏 | 3.50 s | 停末帧 | 抱头缩着 → 抱头缩着 | 0.54 grab；1.10 release；1.38 grab；1.88 release；2.30 grab；2.78 release | — |
| `gesture_grave_robber_give_spade` | 盗墓贼·交铲 | 2.40 s | 停末帧 | 抱头缩着 → 抱头缩着 | 0.50 equip；1.64 release | [[2.05, 2.27]] |

### 怎么接
- 大头目：磨刀（循环）→ 认出 → 架势 → 认输 → 扶刀跪着（循环）→ 买命、摔缠头（都回到跪着）→ 起身离开。
- 盗墓贼：翻土（循环）→ 扬土就跑；架势 → 抱头 → 缩着发抖（循环）→ 往外掏、交铲（都回到缩着）→ 起身离开。
- 四段循环都走 PA-Mobs 的活计标签 `idle.<名>`，理由同第一步。

### 门禁口径
- `idle_outlaw_`、`gesture_outlaw_`、`idle_grave_robber_`、`gesture_grave_robber_` 按触地即支撑查：坐、跪、蹲、手撑地。
- 大头目两个前缀登记成持剑（WEAPON_PREFIXES）：右手一直拿着刀。盗墓贼的铲不在兵器表里，作者自己量过。
