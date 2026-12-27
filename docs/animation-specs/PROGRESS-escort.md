# 走镖 18 段

需求单：handoff/i5-c4-c8-work/ESCORT-DESIGN.md 第八节。作者脚本：MotionBricks-Intergrate-Test/scripts/author_escort_pa.py（设计在 escort_actions.py，逐帧解算后一次性段过 SOMA），`import_animc_pa.py --set escort` 接进 `models/player_skeleton_classic/escort.bbmodel`。
只做玩家骨架，粗臂、细臂都要过门禁。

| 剪辑 | 中文名 | 时长 | 播法 | 起 → 止 | 事件（秒） | 失衡窗口 |
|---|---|---|---|---|---|---|
| `idle_client_hug_crate` | 托镖人·抱箱站着 | 4.00 s | 循环 | 首尾相接 | — | — |
| `gesture_steward_assign_crate` | 管事·派箱 | 3.00 s | 停末帧 | 平和站姿 → 平和站姿 | 0.52 grab；2.10 step_r；2.34 release | [[1.86, 2.07], [2.5, 2.7]] |
| `gesture_steward_no_work` | 管事·没活 | 2.25 s | 停末帧 | 平和站姿 → 平和站姿 | 1.06 grab | — |
| `gesture_steward_take_payment` | 管事·收赔 | 3.00 s | 停末帧 | 平和站姿 → 平和站姿 | 1.36 grab | — |
| `gesture_steward_name_price` | 管事·开价 | 2.00 s | 停末帧 | 平和站姿 → 平和站姿 | — | — |
| `gesture_steward_know_token` | 管事·认镖牌 | 4.00 s | 停末帧 | 平和站姿 → 平和站姿 | 0.50 grab | — |
| `gesture_steward_enrol` | 管事·挂名 | 3.50 s | 停末帧 | 平和站姿 → 平和站姿 | 1.86 grab；2.84 release | — |
| `gesture_steward_strike_name` | 管事·辞去挂名 | 2.25 s | 停末帧 | 平和站姿 → 平和站姿 | 1.16 step_l；1.98 step_l | [[0.93, 1.1], [1.76, 1.94]] |
| `gesture_keeper_check_seal` | 掌柜·验封条 | 3.25 s | 停末帧 | 平和站姿 → 平和站姿 | 0.46 grab；2.54 release | — |
| `gesture_keeper_pay_carrier` | 掌柜·付酬 | 2.25 s | 停末帧 | 平和站姿 → 平和站姿 | 0.42 grab；1.60 release | — |
| `gesture_client_entrust` | 托镖人·托付 | 3.00 s | 停末帧 | 抱箱 → 平和站姿 | 0.88 step_l；1.90 release | [[0.65, 0.82], [2.35, 2.47]] |
| `gesture_client_refused` | 托镖人·被拒 | 2.00 s | 停末帧 | 抱箱 → 抱箱 | — | — |
| `gesture_passer_robber_eye_cargo` | 劫匪·点箱 | 2.00 s | 停末帧 | 平和站姿 → 平和站姿 | 0.50 step_r；1.72 step_r | [[0.23, 0.47], [1.45, 1.7]] |
| `gesture_passer_robber_seize_crate` | 劫匪·抄箱 | 2.25 s | 停末帧 | 平和站姿 → 平和站姿 | 0.52 step_l；0.70 grab | [[0.4, 0.45]] |
| `gesture_escort_cold_look` | 镖师·冷眼挡门 | 2.00 s | 停末帧 | 平和站姿 → 平和站姿 | 0.54 step_l；0.70 grab；1.68 step_l | — |
| `player_present_crate` | 玩家·递箱 | 1.75 s | 一次 | 平和站姿 → 平和站姿 | 0.70 step_r；1.14 release | — |
| `player_set_down_crate` | 玩家·放箱 | 2.25 s | 一次 | 平和站姿 → 平和站姿 | 0.94 release；1.58 step_r；2.08 step_r | — |
| `player_sign_roll` | 玩家·画押 | 2.25 s | 一次 | 平和站姿 → 平和站姿 | 0.44 grab；1.86 release | — |

## 怎么接
- 除托镖人外都从平和站姿起、回到平和站姿。托镖人：抱箱站着（循环）→ 托付，或 → 被拒（回到抱箱）。
- 抱箱站着是循环活计，走 PA-Mobs 的活计标签 `idle.<名>`，只用播放命令播会被日常站姿盖掉。
- 手的间距按 9×7×7 像素（宽、高、深）的封箱编。
- 分组表里逐个列名：`gesture_steward_`、`gesture_escort_` 这两个前缀别组也在用。
