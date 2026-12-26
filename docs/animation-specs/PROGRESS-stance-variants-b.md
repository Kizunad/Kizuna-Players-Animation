# 战斗架势变体：徒手后十种（0.1.3）32 段

规格：`Kizuna-remote-session/handoff/i5-c4-c8-work/combat-stance/SPEC.md`（opus-anim-stance-a）。设计脚本：同目录 `work-b/unarmed_b.py`、`beast_gait.py`、`bshift.py`，解算库 `work/stancelib.py`（留了一份解算时的版本 `work-b/stancelib.used-1653.py.txt`）。
分组 `models/player_skeleton_classic/stance_unarmed.bbmodel`（徒手前十种同组）。只做玩家骨架。

每种三段：`stance_unarmed_<名>_enter`（0.50 s，停末帧，优先级 3）、`_idle`（循环，优先级 2）、`_exit`（0.50 s，停末帧，优先级 3），都是全身。`_enter` 末帧、`_exit` 首帧就是 `_idle` 首帧。

| 名 | 中文名 | 待机时长 | 站法 | 两手 | 自己的小动作 |
|---|---|---|---|---|---|
| `beckon` | 负手邀战 | 4.0 s | 侧身直立，左脚在前 | 左手平伸、掌心朝上，右手背在腰后 | 四指连勾两下，头跟着点一下 |
| `folded` | 抱臂侧立 | 3.6 s | 身子横过来，左脚尖点地 | 两臂抱在胸前 | 脚跟点两下，手指敲两下，歪头 |
| `beast` | 低伏扑击 | 2.6 s | 胯压到最低，两脚提踵 | 右手撑地，左爪前探 | 左右晃，爪子收放，头跟着找 |
| `horse` | 硬马 | 3.2 s | 四平大马，正面 | 双拳抱在腰侧 | 深吸气撑胸，拳头拧紧 |
| `grapple` | 擒拿架 | 2.8 s | 两脚拉开，上身前压 | 两臂张开前够，掌心朝下，一高一低 | 两手交替上下试探，手指抓放 |
| `wounded` | 硬撑架 | 3.0 s | 右脚在前，身子往右肋折 | 左手捂右肋下，右手勉强抬着 | 喘得急，每圈膝盖软一下、头一垂再撑起 |
| `brawler` | 街头乱架 | 2.0 s | 两脚平行，缩头后仰 | 两拳一高一低，肘朝外 | 两拳各画各的圈，身子左右晃 |
| `slant` | 斜身垂臂 | 4.0 s | 整个身子往右塌 | 两臂直垂 | 手臂慢慢荡，只有手指一直在动 |
| `palm` | 单掌礼架 | 4.0 s | 并步端正 | 右肘外撑、右掌竖在右胸前（不贴下巴），左掌在腿边下按 | 随呼吸一升一按，头微颔 |
| `hidden` | 藏手架 | 3.0 s | 侧身低蹲，前后步拉长 | 两手都收在后腰 | 前后挪重心，头左右瞄，背后手指动 |

**走、跑**：九种用现成 `stance_walk_*`、`stance_run` 的腿和胯，上身播这一种的 `_idle`，胯转角的差补进腰（算法见规格第 2 节，接线时在运行时做）。
低伏扑击一手着地，现成步子对不上，自己一套全身循环：`stance_unarmed_beast_walk`（0.8 s，手脚并用爬行）、`stance_unarmed_beast_run`（0.6 s）。

**门禁登记**（`scripts/analyze_animation.py`）：十段 `_idle` 逐个进 `STANCE_VARIANT_LOOP_IDS`（查陷地、滑脚、重心）；`stance_unarmed_beast` 进 `GROUND_SUPPORT_PREFIXES`（右手撑地承重）；`beast_walk`、`beast_run` 进 `GAIT_IDS`；`stance_unarmed_` 进 `UNBALANCED_WINDOW_PREFIXES`，失衡窗由库按实测的迈步时段生成，不手写。

**还没做**：接线（按类别选架势、运行时补胯转角）、游戏内实拍、村民骨架版。
