# 江湖往来（搭话）

需求单 handoff/i5-c4-c8-work/social/CLIPS-TASK.md（fable-npcgrowth，0.1.2），收在 `social.bbmodel`。制作：MotionBricks `scripts/social_actions.py`（关键姿势，手按落点、掌心朝向、指尖朝向反解）→ `author_social_pa.py`（逐帧解腿，SOMA 补腰、胸、头的微动）→ `import_social_pa.py`。

- NPC 的手势进公共「交谈」池，给没名没姓的村民、路人用。宿主打 `kizuna_players_animation_mobs.gesture.social_<名>` 标签触发，PA-Mobs 按骨架选带不带 `_robed`。
- 首末帧都是垂手站 `calm_hands_down`（村民是 `calm_hands_down_robed`）的首帧。NPC 的末帧保持，玩家的播完就停。
- `_off` 是换左手做的版本（右臂伤了用），由宿主选。先后次序是剪辑名、`_off`、`_robed`，例如 `gesture_social_greet_palm_off_robed`。欠身告辞两手都用，没有 `_off`。
- 玩家的 `_held` 给做动作的那只手拿着东西时用：腕不翻、拳不松，东西不会甩。

| 剪辑 | 中文名 | 时长 | 关键时刻 |
|---|---|---|---|
| `gesture_social_greet_nod(_off)` | 点头招呼 | 1.2 s（24 刻） | 0.20 s 抬眼扬下巴，0.46 s 点到最低，0.44 s 到 0.68 s 手在腰前、掌心转向上 |
| `gesture_social_greet_palm(_off)` | 抬手招呼 | 1.4 s（28 刻） | 0.46 s 亮掌，0.74 s 往外摆到头，0.9 s 起收 |
| `gesture_social_farewell_bow` | 欠身告辞 | 1.4 s（28 刻） | 0.6 s 到 0.8 s 两手合在腹前、躯干前欠约 16° |
| `gesture_social_farewell_wave(_off)` | 摆手告辞 | 1.5 s（30 刻） | 0.42 s、0.70 s 各往外摆一下，0.58 s 点头，1.1 s 上身转到头（脚不动） |
| `social_hail(_off)` | 抬手打招呼 | 1.0 s（20 刻） | 0.54 s 掌心扬到最高 |
| `social_hail_held(_off)` | 抬手打招呼（拿着东西） | 1.0 s（20 刻） | 0.54 s 提到最高 |
| `social_part(_off)` | 抱拳告辞 | 1.2 s（24 刻） | 0.44 s 拳掌合上，0.58 s 往前一送 |
| `social_part_held(_off)` | 抱拳告辞（拿着东西） | 1.2 s（24 刻） | 同上，只有空着的手搭上去 |
| `gesture_social_greet_wary` | 打量 | 1.4 s（28 刻） | 0.44 s 右脚退半步落地、肩侧过去，0.50 s 眼睛落在对方脚下，0.90 s 扫到脸、下巴微抬，1.3 s 收脚 |
| `gesture_social_flinch` | 见兵器一缩 | 1.2 s（24 刻） | 0.40 s 两手抬到胸前半挡、上身缩到最后，左脚退小半步，0.76 s 起慢慢放下 |
| `gesture_social_rebuff(_off)` | 扭头不理 | 1.2 s（24 刻） | 0.6 s 手往外一拨，头扭开；只动上身（索引 `mask: upper`），可以边走边播 |
| `gesture_social_point_front(_off)` 等五段 | 指路：正前、左前、右前、左、右 | 1.6 s（32 刻） | 0.6 s 手臂指到位、头跟着看过去，1.1 s 回头看对方，手还指着 |

指路的方向相对他自己：臂的方位角正前 0° 到 −1°、左前右前 ±42° 到 44°、左右 ±88° 到 90°。左前、左用左手，其余用右手；`_off` 是换另一只手指同一个方向，不是镜像。

门禁全部走默认判据，没有加窗口，也没有放宽阈值。
