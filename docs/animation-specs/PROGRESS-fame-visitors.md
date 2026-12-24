# 名声访客动作进度

更新：2026-12-08。剧情仓名声访客三位（挑战者、赏金客、慕名行商）的活计和手势共 24 段，**已录入 `models/player_skeleton_classic/fame_visitors.bbmodel` 并导出**；仓库门禁粗臂、细臂全部通过，导出一致性通过。只出玩家骨架版（三位都穿专属皮肤，实体打 `skeleton.player`）。逐段 mp4 和每位一条总片在剧情交接目录 `handoff/i5-c4-c8-work/fame-visitors/mp4/`。

- 活计按 PA-Mobs 的规矩三段：`idle_fame_<人>_enter`（垂手站 → 循环首帧）、`idle_fame_<人>`（循环）、`idle_fame_<人>_exit`（回垂手站）；剧情打 `kizuna_players_animation_mobs.idle.fame_<人>`。
- 手势首尾等于该人活计循环首帧；慕名行商卸担 `gesture_fame_admirer_arrive` 的首帧、挑担作别 `gesture_fame_admirer_farewell` 的末帧是「挑担站」（`idle_fame_admirer_carry` 首帧），不是循环首帧。
- `idle_fame_admirer_carry` 是遮罩 `r_arm` 的单臂覆盖层，叠在公共走路上，由宿主自己播；门禁按单臂覆盖层登记（`scripts/analyze_animation.py` 的 `ARM_OVERLAY_IDS`）。
- 赏金客 `gesture_fame_bounty_hunter_pocket`、`gesture_fame_bounty_hunter_yield` 末帧整个人比基准后退 1.4 px、2.6 px（剪辑无根位移），宿主播完让人走开或把实体后挪同样距离。
- 时间线事件 `prop_down`、`prop_up`（货担离手、上手）和 `scroll_out`、`scroll_give`（卷轴出手、交出）只作通知，物品由宿主换。
- 12-12 改捧卷献货 `gesture_fame_admirer_present`：原来双手把卷竖举到脸前，游戏里卷轴挡住整张脸；改成双手托卷在胸前、卷身斜着朝对方递出，脸露在外面。时长、首尾帧、时间线事件不变。客户端实拍改前改后对比在 `handoff/i5-c4-c8-work/fame-visitors/present-fix/mp4/`。

| ID | 名 | 类型与时长 | 遮罩 | 时间线事件 |
| --- | --- | --- | --- | --- |
| `idle_fame_challenger_enter` | 挑战者·跃跃欲试·进入 | 一次性（末帧保持） 0.55 s | full | step_r 0.32 s（tick 6） |
| `idle_fame_challenger` | 挑战者·跃跃欲试 | 循环 6.00 s | full | step_r 2.20 s（tick 44）；step_r 4.80 s（tick 96） |
| `idle_fame_challenger_exit` | 挑战者·跃跃欲试·退出 | 一次性（末帧保持） 0.50 s | full | step_r 0.32 s（tick 6） |
| `gesture_fame_challenger_arrive` | 挑战者·抱拳报名 | 一次性（末帧保持） 3.30 s | full | — |
| `gesture_fame_challenger_talk` | 挑战者·摊掌请教 | 一次性（末帧保持） 2.00 s | full | — |
| `gesture_fame_challenger_concede` | 挑战者·认栽收势 | 一次性（末帧保持） 4.00 s | full | — |
| `gesture_fame_challenger_triumph` | 挑战者·得意收势 | 一次性（末帧保持） 3.40 s | full | — |
| `gesture_fame_challenger_farewell` | 挑战者·拱手告辞 | 一次性（末帧保持） 3.60 s | full | — |
| `idle_fame_bounty_hunter_enter` | 赏金客·按刀候着·进入 | 一次性（末帧保持） 0.55 s | full | step_r 0.32 s（tick 6） |
| `idle_fame_bounty_hunter` | 赏金客·按刀候着 | 循环 8.00 s | full | — |
| `idle_fame_bounty_hunter_exit` | 赏金客·按刀候着·退出 | 一次性（末帧保持） 0.50 s | full | step_r 0.32 s（tick 6） |
| `gesture_fame_bounty_hunter_arrive` | 赏金客·亮榜对人 | 一次性（末帧保持） 4.70 s | full | — |
| `gesture_fame_bounty_hunter_talk` | 赏金客·隔空点人 | 一次性（末帧保持） 1.80 s | full | — |
| `gesture_fame_bounty_hunter_pocket` | 赏金客·掂钱入怀 | 一次性（末帧保持） 3.70 s | full | — |
| `gesture_fame_bounty_hunter_yield` | 赏金客·认栽退走 | 一次性（末帧保持） 3.90 s | full | — |
| `gesture_fame_bounty_hunter_farewell` | 赏金客·回头一瞥 | 一次性（末帧保持） 3.70 s | full | — |
| `idle_fame_admirer_enter` | 慕名行商·掸货理担·进入 | 一次性（末帧保持） 0.55 s | full | step_r 0.32 s（tick 6） |
| `idle_fame_admirer` | 慕名行商·掸货理担 | 循环 9.00 s | full | — |
| `idle_fame_admirer_exit` | 慕名行商·掸货理担·退出 | 一次性（末帧保持） 0.50 s | full | step_r 0.32 s（tick 6） |
| `idle_fame_admirer_carry` | 慕名行商·扶担走（只右臂） | 循环 2.00 s | r_arm | — |
| `gesture_fame_admirer_arrive` | 慕名行商·卸担 | 一次性（末帧保持） 4.90 s | full | prop_down 1.90 s（tick 38） |
| `gesture_fame_admirer_talk` | 慕名行商·竖指称赞 | 一次性（末帧保持） 2.30 s | full | — |
| `gesture_fame_admirer_present` | 慕名行商·捧卷献货 | 一次性（末帧保持） 5.10 s | full | scroll_out 1.25 s（tick 25）；scroll_give 3.30 s（tick 66） |
| `gesture_fame_admirer_farewell` | 慕名行商·挑担作别 | 一次性（末帧保持） 5.50 s | full | prop_up 1.05 s（tick 21） |
| `idle_fame_aggrieved_enter` | 苦主·攥起衣角 | 一次性（末帧保持） 0.80 s | full | step_r 0.48 s（tick 9） |
| `idle_fame_aggrieved` | 苦主·攥着衣角等 | 循环 7.00 s | full | — |
| `idle_fame_aggrieved_exit` | 苦主·松开衣角 | 一次性（末帧保持） 0.70 s | full | step_r 0.48 s（tick 9） |
| `gesture_fame_aggrieved_arrive` | 苦主·指着人讨说法 | 一次性（末帧保持） 3.00 s | full | step_l 0.58 s、2.04 s（tick 11、40） |
| `gesture_fame_aggrieved_talk` | 苦主·拍胸口说理 | 一次性（末帧保持） 2.60 s | full | — |
| `gesture_fame_aggrieved_take` | 苦主·接回东西揣怀 | 一次性（末帧保持） 3.80 s | full | grab 0.60 s（tick 12，接到）；release 1.80 s（tick 36，揣好） |
| `gesture_fame_aggrieved_relent` | 苦主·叹气作罢 | 一次性（末帧保持） 3.00 s | full | — |
| `gesture_fame_aggrieved_driven` | 苦主·踉跄退开 | 一次性（末帧保持） 3.00 s | full | step_r 0.46 s（tick 9）；step_l 1.14 s（tick 22） |

苦主上门（0.1.2，需求单 handoff/i5-c4-c8-work/renown/CLIPS-TASK.md）：设计在 MotionBricks `scripts/renown_actions.py`，由 `author_story012_pa.py --set renown` 解算、`import_story012_pa.py --set renown` 收进来。手势首末帧都是 `idle_fame_aggrieved` 首帧。剪辑没有根位移，踉跄退开的末帧整个人比基准往后（实体朝向的反方向）4.4 px（0.275 格），播完要么让他走开，要么把实体往后挪同样距离再接活计。
