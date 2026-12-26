# 埋人立碑 8 段

作者脚本：handoff/i5-c4-c8-work/burial-anim/tools/burial1_actions.py（逐帧解算后过 SOMA），
MotionBricks-Intergrate-Test/scripts/import_burial_pa.py 接进 `models/player_skeleton_classic/burial.bbmodel`。
只做玩家骨架，没有 `_robed`。

| 剪辑 | 中文名 | 时长 | 播法 | 关键时刻（秒） | 失衡窗口 |
|---|---|---|---|---|---|
| `player_burial_dig_enter` | 动土·起手 | 0.80 s | 停末帧 | 锹在手里掉头，锹头朝下 | [[0.16, 0.34], [0.46, 0.64]] |
| `player_burial_dig` | 动土·循环 | 4.20 s | 循环 | 切土 0.50、2.35；落土 1.55、3.05；拍坟头 3.62 | — |
| `player_burial_dig_exit` | 动土·收手 | 1.10 s | 一次 | 锹往地上一顿，转回原版握法 | [[0.3, 0.45], [0.65, 0.8]] |
| `player_burial_take_relic` | 收遗物 | 3.60 s | 一次 | 1.08 grab（捏席角）；2.02 grab（拿到遗物，第 40 刻） | — |
| `player_burial_set_marker` | 立牌 | 3.40 s | 一次 | 0.74 step_l；牌脚落地 0.80；按到底 1.85；拍牌头 2.30、2.58 | [[0.2, 0.34], [0.48, 0.69], [2.71, 2.89], [3.0, 3.15]] |
| `gesture_burial_thanks` | 亲友·作揖道谢 | 4.20 s | 停末帧 | 弯到底 1.70；再欠身 2.62 | — |
| `gesture_burial_receive` | 亲友·接过遗物 | 4.60 s | 停末帧 | 1.20 grab（接到手，第 24 刻） | — |
| `gesture_burial_confront` | 亲友·质问 | 3.40 s | 停末帧 | 0.72 step_l；2.94 step_l | [[0.41, 0.67], [2.61, 2.85]] |

## 怎么接
- 动土三段的索引带 `item_rotation`、`item_offset`：锹在拳里掉头，锹头朝下。去掉的话锹头朝上，挖不到土。锹拿在主手，按原版锹摆的。
- 起手停在末帧，循环起来时要把起手停掉；循环剪辑画在不循环的下面，不停就一直定在起手那一帧。
- 按住右键时自动放的 `use_item` 同样会盖住动土循环，动土期间要压掉。
- 起手加一圈正好 100 刻（寻常力气）；按力气改快慢时，起手和循环用同一倍数。
- 立牌右键后弹写字界面会挡住动作，界面晚到第 37 刻以后再开。
- 站位：动土的坑在身前约 12 像素；收遗物时席子近沿约 8 像素；立牌时牌子约 9 像素。

## 门禁口径
- `player_burial_take_relic` 按触地即支撑查（GROUND_SUPPORT_PREFIXES）：单膝着地，膝和小腿算支撑。
- `player_burial_dig` 按站姿循环查（IDLE_LOOP_IDS）：两脚不挪。
- `player_burial_`、`gesture_burial_` 可以登记失衡窗口，只开在迈步、收脚那一瞬。
