# 车船器械（一档）15 段

需求单：handoff/i5-c4-c8-work/VEHICLES-DESIGN.md 第 6 节。作者脚本：MotionBricks-Intergrate-Test/scripts/author_vehicle_pa.py
（设计在 vehicle_actions.py，逐帧反解），`import_vehicle_pa.py` 接进 `models/player_skeleton_classic/vehicle.bbmodel`。
只做玩家骨架，粗臂、细臂都过门禁。索引一律 `full`、优先级 24、`hand: none`、`fpv: true`。

| 剪辑 | 中文名 | 时长 | 播法 | 事件（秒） |
|---|---|---|---|---|
| `vehicle_raft_stand` | 竹筏·拄篙站着 | 3.0 s | 循环 | — |
| `vehicle_raft_push` | 竹筏·撑篙 | 2.2 s | 循环 | 1.40 release（0.60 扎到底，看器械剪辑） |
| `vehicle_raft_turn_l` | 竹筏·左转 | 2.0 s | 循环 | — |
| `vehicle_raft_turn_r` | 竹筏·右转 | 2.0 s | 循环 | — |
| `vehicle_raft_back` | 竹筏·倒撑 | 2.4 s | 循环 | — |
| `vehicle_raft_drift` | 竹筏·横篙漂着 | 3.0 s | 循环 | — |
| `vehicle_boat_sit` | 渔船·歇桨坐着 | 3.0 s | 循环 | — |
| `vehicle_boat_row` | 渔船·推双桨 | 1.8 s | 循环 | — |
| `vehicle_boat_turn_l` | 渔船·左转 | 1.8 s | 循环 | — |
| `vehicle_boat_turn_r` | 渔船·右转 | 1.8 s | 循环 | — |
| `vehicle_boat_back` | 渔船·倒划 | 2.0 s | 循环 | — |
| `vehicle_crossbow_aim` | 床弩·瞄准 | 3.0 s | 循环 | — |
| `vehicle_crossbow_crank` | 床弩·绞弦 | 1.6 s | 循环 | 0.00 grab；0.80 grab |
| `vehicle_crossbow_load` | 床弩·装弩枪 | 1.0 s | 停末帧 | 0.72 release（0.42 落槽，看器械剪辑） |
| `vehicle_crossbow_fire` | 床弩·击发 | 0.8 s | 停末帧 | 0.10 release |

## 怎么接
- 竹筏除横篙外都从同一姿势起止；横篙和它们之间留约 0.4 秒过渡。渔船五段从同一坐姿起止（歇桨那段多几度呼吸晃动）。
- 装弩枪、击发都从瞄准的首帧起、回到瞄准的首帧。
- 手位跟着器械剪辑的 `hands_blocks`（竹筏、渔船）和 `bolt_tail_blocks`（弩枪）走，人和器械要同进度、同倍速播。
- 渔船坐姿的人位原点在坐面往下 0.6 格（原版乘客坐点）。
- 绞弦每圈绞盘转 180 度，角度表在 handoff/i5-c4-c8-work/vehicles/anim-tracks/winch.json。

## 要留意
- `hand: none`：篙、桨、拉杆不按主副手换边，左撇子也不镜像。
- 剪辑 id 不进 `PlayerAnimationAction`，和 `move_` 一样按 id 播。
- 上下船、就位、离位没有单独剪辑，靠淡入淡出接。
