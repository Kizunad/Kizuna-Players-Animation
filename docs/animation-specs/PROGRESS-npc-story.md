# 剧情路上的拦路头目和拳师的专属手势

五段都是村民骨架版（`_robed`），收在 `npc_story.bbmodel`。宿主经 PA-Mobs 的 `gesture.<名>` 标签播，PA-Mobs 按骨架加后缀。

- **拦路头目**（Story `RoadScrolls`：孤星线拦路散兵 `road_scout`、批命后路上的散兵 `baleful_road`）是 `minecraft:pillager`，不穿皮肤。PA-Mobs 给灾厄村民播 `_robed`；灾厄村民的胯、胸、头和村民几何一样。头目不归平和控制器管，手势播完交回自动层的拳架 `stance_idle`，所以首末帧都是 `stance_idle` 的首帧（在村民骨架上解）。
- **拳师**（Villager-Fist `FistMasterGestures`：开始交易、卖出上卷、卖出中卷）是村民，归平和控制器管，首末帧都是 `calm_hands_down_robed` 的首帧，末帧保持。
- 拳师是练家子：脚下不挪，腰背挺，出手干脆。三段的高低、手路、节奏各不相同，也和名声挑战者的撤步抱拳不同。

| 剪辑 | 中文名 | 谁 | 时长 | 对拍 |
|---|---|---|---|---|
| `gesture_road_scout_block_robed` | 横跨一步拦路 | 拦路散兵头目 | 2.70 s | 0.26–0.58 s 右脚横跨（`step_r`），0.66 s 右臂一横，1.40 s、1.58 s 食指点两下，2.02–2.38 s 收脚 |
| `gesture_baleful_stray_knuckle_robed` | 磕拳 | 路上散兵头目 | 2.40 s | 0.54–0.98 s 甩两下手腕，1.44 s 拳磕进左掌（`clap`），1.68 s 碾一下 |
| `gesture_fist_master_greet_robed` | 抱拳招呼 | 拳师 | 2.6 s + 收稳 | 0.5 s 抱拳到下巴前，0.78 s、1.1 s 拱两下，1.75 s 左掌往右前一摊 |
| `gesture_fist_master_hand_outer_robed` | 袖里抽卷递上卷 | 拳师 | 3.6 s + 收稳 | 0.7 s 右手探进左袖口，1.3 s 抽出，2.35 s 两手端卷推到身前，2.95 s 松手 |
| `gesture_fist_master_pass_inner_robed` | 压身凑近塞中卷 | 拳师 | 3.8 s + 收稳 | 0.22 s、0.6 s 左右各瞟一眼，1.2 s 右手探进左襟，1.85 s 压低身子塞出去，2.22 s、2.52 s 左手拍两下 |

两段拦路头目的设计是 opus-npc-acts 12-04 给这两段写的稿（MotionBricks `npc_story_acts.py`），叠了 SOMA 躯干微动。门禁全部走默认判据，没有加窗口，也没有放宽阈值；五段都列进了 `checkAnimationGates` 的 `--robed` 组。
