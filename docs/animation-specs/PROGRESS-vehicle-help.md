# 床弩帮手推绞盘 2 段，另有站着等 3 段

作者脚本：MotionBricks-Intergrate-Test/scripts/author_vehicle_pa.py（设计在 vehicle_actions.py 的 `helping`，逐帧反解），
`import_vehicle_pa.py --only` 接进 `models/player_skeleton_classic/vehicle.bbmodel`。只做玩家骨架。
索引一律 `full`、优先级 24、`hand: none`、`fpv: true`。

| 剪辑 | 中文名 | 时长 | 播法 | 握杠（秒） | 事件（秒） |
|---|---|---|---|---|---|
| `vehicle_crossbow_help_l` | 床弩·左帮手推绞盘 | 1.6 s | 循环 | 1.44 到下一圈 0.50 | 1.44 grab |
| `vehicle_crossbow_help_r` | 床弩·右帮手推绞盘 | 1.6 s | 循环 | 0.64 到 1.30 | 0.64 grab |

- 左帮手两手攀杠，往下一蹲，拿身子坠着扳；右帮手里手先搭、外手跟上，俯身往下压。
- 人位：床弩的 `winch_l`、`winch_r`，朝向和主手一样；转身对着绞盘已经做在剪辑里。
- 和主手的 `vehicle_crossbow_crank` 同相位、同倍速播。每侧的杠主手隔一根用一根，帮手接空出来的那根，错拍已经算在剪辑里。
- 握杠时手心离杠轴平均约 2 像素，最多 3.5。
- 循环最低点：左 -0.5 像素（小腿底角），右 -0.25 像素。

## 站着等

弦绞满到击发之间，两个帮手站在绞盘边等；渔船船头站一个乘客。索引和上面一样，都是循环。

| 剪辑 | 中文名 | 时长 | 内容 | 人位 |
|---|---|---|---|---|
| `vehicle_crossbow_wait_l` | 床弩·左帮手等着 | 3.2 s | 外手叉腰，里手抹一把汗往下甩，扭头看弩手 | `winch_l` |
| `vehicle_crossbow_wait_r` | 床弩·右帮手等着 | 3.2 s | 弓腰喘气，里手撑大腿，外手揉肩，脖子左右拧 | `winch_r` |
| `vehicle_boat_fisher` | 渔船·船头乘客 | 3.6 s | 随船晃，俯身看右边水面，左臂张开找平衡 | `fisher` |

- 两个帮手的脚位和 `vehicle_crossbow_help_l`、`_r` 相同，两条之间过渡时脚不滑；转身对着绞盘已经做在剪辑里。
- 乘客不扶桅：桅杆在身后 1.4 格，手够不着。
