# 路人（0.1.2 路过的江湖人）26 段

需求单：handoff/i5-c4-c8-work/passersby/CLIPS-TASK.md（fable-npcgrowth）。作者脚本：MotionBricks-Intergrate-Test/scripts/author_passer_pa.py
（关键姿势 + 样条 + 有界三自由度腿反解 plant2，最后过 SOMA）。分组 `models/player_skeleton_classic/passer.bbmodel`，只做玩家骨架（粗臂、细臂都过门禁）。

| 剪辑 | 中文名 | 时长 | 播法 | 失衡窗口 | 先后窗口 |
|---|---|---|---|---|---|
| `gesture_passer_robber_block` | 横刀拦路 | 1.80 s | 一次 | [[0.1, 0.5], [1.25, 1.65]] | 0.35–0.66 |
| `idle_passer_robber` | 扛刀等钱 | 3.00 s | 循环 | — | — |
| `gesture_passer_robber_weigh` | 掂钱袋 | 2.00 s | 一次 | — | — |
| `gesture_passer_robber_wave` | 挥手放行 | 1.40 s | 一次 | [[0.1, 0.45], [1.0, 1.35]] | — |
| `idle_passer_lackey` | 拄棍晃腿 | 2.60 s | 循环 | — | — |
| `gesture_passer_lackey_jeer` | 敲棍起哄 | 1.60 s | 一次 | — | 0.2–0.6 |
| `gesture_passer_lackey_limp_off` | 捂肋后退 | 1.80 s | 停末帧 | [[0.15, 1.8]] | — |
| `idle_passer_wounded_limp` | 跛行 | 1.10 s | 循环 | — | — |
| `idle_passer_wounded_brace` | 撑膝喘气 | 2.80 s | 循环 | — | — |
| `gesture_passer_wounded_reach` | 抬手求助 | 1.50 s | 一次 | — | 0.2–0.85 |
| `gesture_passer_wounded_dress` | 坐地裹伤 | 4.00 s | 一次 | [[0.0, 1.6], [2.9, 3.9]] | 2.4–2.85 |
| `gesture_passer_wounded_thanks` | 按胸低头 | 1.60 s | 一次 | — | — |
| `idle_passer_scrap_carry` | 挑担走 | 1.00 s | 循环 | — | — |
| `gesture_passer_scrap_set_down` | 落担开筐 | 2.40 s | 停末帧 | [[0.0, 0.8]] | 0.3–1.2 |
| `idle_passer_scrap` | 蹲着翻筐 | 3.20 s | 循环 | — | — |
| `gesture_passer_scrap_appraise` | 掂铁弹刃 | 2.60 s | 一次 | — | 1.3–1.75 |
| `gesture_passer_scrap_haggle` | 摇头伸指 | 1.80 s | 一次 | — | 1.0–1.7 |
| `gesture_passer_scrap_shoulder` | 起担上肩 | 2.00 s | 一次 | [[1.05, 2.0]] | 0.1–0.54 |
| `idle_passer_runaway` | 回头跑 | 1.20 s | 循环 | — | — |
| `gesture_passer_runaway_clutch` | 抓袖求救 | 1.80 s | 停末帧 | [[0.0, 0.75]] | 0.85–1.4 |
| `idle_passer_runaway_hide` | 缩身躲着 | 2.40 s | 循环 | — | — |
| `gesture_passer_chaser_demand` | 指人喝问 | 1.80 s | 一次 | [[0.0, 0.62]] | 0.5–1.1 |
| `gesture_passer_chaser_stand_down` | 收兵作罢 | 2.00 s | 一次 | [[1.4, 1.85]] | — |
| `idle_passer_convoy_lead` | 牵骡子走 | 2.80 s | 循环 | — | — |
| `idle_passer_convoy_rest` | 牵绳歇脚 | 4.00 s | 循环 | — | — |
| `gesture_passer_convoy_show` | 开箱看货 | 2.60 s | 一次 | — | 1.16–1.62 |

镖队商人这三段（0.1.3）由 MotionBricks-Intergrate-Test/scripts/author_convoy_pa.py 生成。右手一直攥着缰绳：走的时候绳在身后，牲口拖一下、
右臂被拉直，身子前倾把它带动，后半程回头看一眼；歇脚时绳收在腰前，低头抬左手抹一把额头的汗；看货时左手往侧后掀开箱盖，捞出一样托到身前。
步速 20 像素/秒（1.25 格/秒，和路人仓 Convoy.PACE 对上），一个复步 0.93 s。

## 和需求单不同处
- 跛行 1.1 s 一循环、16 像素/秒（1 格/秒）：单子要每秒 2 格，一步要 24 像素，腿够不着。
- 挑担走 1.0 s、32 像素/秒（2 格/秒）；回头跑 1.2 s、80 像素/秒（5 格/秒）、六成时间腾空。PA-Mobs 的 playFrom 倍率只收 ≤1，原速按最快做，弱的往慢里播。
- 捂肋后退：单子写退三步；为了两脚相对身子回滑一样快（服务端匀速挪人时脚不滑），改成右左右左四步，身子 0.40–1.80 s 匀速后退 8 像素。
- 补一段起担上肩（fable-npcgrowth 12-16 要的）：首帧 = 蹲着翻筐首帧，末帧 = 挑担走首帧；1.00 s 担子回手，之后上身定成挑担走的样子，只靠腿起。

## 门禁口径
- 失衡窗口前缀 `gesture_passer_`（踉跄、迈步、末帧一脚着地接走路）；坐地裹伤按触地即支撑查（GROUND_SUPPORT_PREFIXES）；
  挑担走、跛行、回头跑列 GAIT_IDS（步态口径：着地脚按步速后移）。
- 换道具的刻数、步速、首尾衔接见需求单「## 动作交付」。
