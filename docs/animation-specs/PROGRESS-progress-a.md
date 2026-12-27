# 往上练第一轮（甲）：让身、铲过坎、单手挂、看香头，陨铁、宿敌、宝物有主

需求单 handoff/i5-c4-c8-work/PROGRESSION-R1-TASK.md（0.1.2），收在 `progress_a.bbmodel`。制作：MotionBricks `scripts/pp_a_actions.py`、`pp_a2_actions.py`、`pp_a3_actions.py`（关键姿势）→ `author_pp_a_pa.py` → `import_pp_a_pa.py`。全是玩家骨架，没有 `_robed`。

## 玩家的

| 剪辑 | 中文名 | 时长 | 程序要对的 |
|---|---|---|---|
| `slip_left` | 左让 | 0.65 s（13 刻） | 实体第 1–5 刻往左挪 0.75 格 |
| `slip_right` | 右让 | 0.65 s（13 刻） | 实体第 1–5 刻往右挪 0.75 格 |
| `slip_back_left` | 左后撤 | 0.65 s（13 刻） | 第 1–5 刻往左 0.40、往后 0.62 格 |
| `slip_back_right` | 右后撤 | 0.70 s（14 刻） | 第 1–5 刻往右 0.40、往后 0.62 格 |
| `slip_duck` | 低头 | 0.75 s（15 刻） | 不挪；第 4–8 刻最矮 |
| `slip_forward` | 往前抢半步 | 0.80 s（16 刻） | 第 1–5 刻往前 0.5 格 |
| `move_slide_hop` | 铲过坎 | 0.45 s（9 刻） | 见下 |
| `move_ledge_hang_one` | 单手挂住 | 3.0 s 循环 | 几何同 `move_ledge_hang` |
| `idle_incense_gaze` | 看香头 | 8.0 s 循环 | 香头在身前约 1 格 |

- 让身首尾都是 `stance_idle`，优先级 16。位移由程序给：`d(u) = 1 − (1 − u)^1.6`，u 是第 1 刻到第 5 刻的进度。踩着地的脚按上面的名义距离在世界里钉住；按腿力缩放到 0.6–0.9 格时，脚会跟着滑一点。
- 铲过坎首尾都是 `move_slide` 第 0 帧，按每刻滑 0.36 格做：坎的立面离身子中线 1.74 格时起播，第 4 刻碰撞箱贴上坎，第 4→5 刻实体升半格。

## NPC 的（首尾垂手站，`gesture_passer_nemesis_yield` 停在末帧，`_offer` 从那一帧接）

| 剪辑 | 中文名 | 时长 | 关键时刻 |
|---|---|---|---|
| `gesture_passer_seeker_shade` | 遮眼看天 | 3.0 s（60 刻） | 2.06 s 起往坑里看 |
| `gesture_passer_seeker_test_heat` | 试烫 | 3.5 s（70 刻） | 1.70 s（第 34 刻）烫着，没有标记 |
| `gesture_passer_seeker_tongs` | 钳起来 | 4.5 s（90 刻） | `grab` 1.45 夹住、`release` 3.20 松开；1.95 s（第 39 刻）提离地、3.05 s（第 61 刻）放到地上，这两处没有标记；夹住时钳口在身前 1.3 格、高 0.28 格；放下时在右侧 0.97 格、身前 0.89 格、高 0.35 格 |
| `gesture_passer_nemesis_claim` | 拿走你的兵器 | 2.5 s（50 刻） | 0.42 s（第 8 刻）自己的刀换到左手，没有标记；`grab` 1.20 攥住地上那件 |
| `gesture_passer_nemesis_heft` | 掂量 | 3.0 s（60 刻） | 0.78、1.20 两下 |
| `gesture_passer_nemesis_brandish` | 亮给你看 | 2.75 s（55 刻） | 0.86–1.42 抹刃 |
| `gesture_passer_nemesis_yield` | 认栽 | 2.25 s（45 刻）停住 | 0.86 s（第 17 刻）膝着地，没有标记；`release` 1.40 兵器落地 |
| `gesture_passer_nemesis_offer` | 双手奉还 | 4.0 s（80 刻） | `grab` 0.55，1.62 最高，`release` 1.95 对方拿走 |

## 宝物有主

| 剪辑 | 中文名 | 时长 | 关键时刻 |
|---|---|---|---|
| `player_filch_waist` | 摸腰（玩家） | 2.25 s（45 刻） | `grab` 1.20 夹住 |
| `player_filch_caught` | 被抓手腕（玩家） | 2.0 s（40 刻） | 首帧 = 摸腰 1.20 s；0.10 s（第 2 刻）被攥住，没有标记；`release` 1.10 挣脱 |
| `gesture_treasure_ungird` | 解剑 | 2.75 s（55 刻） | `grab` 1.35 解开、左手接住，之后左手连鞘剑 |
| `gesture_treasure_hand_sword` | 递剑 | 2.5 s（50 刻） | `release` 1.35 离手 |
| `gesture_treasure_hand_vial` | 递瓶 | 3.0 s（60 刻） | `grab` 0.55 摸出来，`release` 1.90 离手 |

PA 只认白名单里的事件名（`AnimationClip.EVENTS`），上面写「没有标记」的时刻由程序按刻数对，文件里读不到。

`release`、`grab` 是宿主换手里东西的时刻：剪辑只管手，兵器、瓶子的有无由宿主在这一刻切。

## 门禁登记

- 让身里挪步的五段、铲过坎进 `SHORT_TRAVEL_IDS`（低头不挪位置，按一次性动作查）：时长由位移定死，踩地的脚钉在世界里，关节转速由位移决定，按移动段的上限（1800°/s）查，不按一次性动作的 720°/s。
- 让身里挪步的五段和铲过坎进 `TRAVEL_GROUND_IDS`：原地看脚在滑，门禁只查不穿地；世界里的脚滑由制作端另量。
- 看香头、认栽、奉还进 `GROUND_SUPPORT_PREFIXES`（膝和小腿着地）。
- 坑边来的人、宿敌、宝物有主进 `UNBALANCED_WINDOW_PREFIXES`（上步、收步、起跪单脚撑的那一下）。
- 新增 `LEFT_HAND_WEAPON_IDS`：解剑、递剑、试烫的兵器握在左手，却没有 `_off` 后缀，按左手量穿身。
- 钳起来、遮眼、试烫按新加的 `tongs` 量，宿敌五段、解剑、递剑按 `sword` 量；解剑从 `grab` 起量，拿走你的兵器从 `grab` 起量，认栽、奉还量到 `release`；递剑量全程（离手以后也当剑还在手里，查得更严）。
- 宿敌五段另按 `spear` 量过，不穿身。兵器离地高度门禁不查，制作端另量过，不扎地。

## 东西换手时手在哪（标准体型，单位格；右 +，前 +，从脚底往上量）

| 剪辑 | 时刻 | 右 | 前 | 高 | 东西怎么朝 |
|---|---|---|---|---|---|
| `gesture_passer_nemesis_claim` | `grab` 1.20 s | 0.14 | 0.75 | 0.16 | 平放，刃尖朝左前 |
| `gesture_passer_nemesis_yield` | `release` 1.40 s | 0.08 | 0.62 | 0.18 | 横在膝前，刃尖朝左 |
| `gesture_passer_nemesis_offer` | `grab` 0.55 s | 0.14 | 0.67 | 0.25 | 同上 |
| `gesture_passer_nemesis_offer` | 1.62–1.95 s | 0.27 | 0.64 | 1.35 | 横托在低着的头前上方，近乎水平，刃尖朝左，左手托在刃下 |
| `player_filch_waist` | `grab` 1.20 s | 0.16 | 0.78 | 0.78 | 空手去夹；对方中线离玩家约 0.9 格时正好贴到腰前，再远就够不着 |
| `player_filch_caught` | 0.10 s 被攥住 | 0.13 | 0.77 | 0.85 | 手腕在这里被攥住；0.30 s 提到高 1.31、前 0.58 |
| `gesture_treasure_hand_sword` | `release` 1.35 s（左手） | −0.19 | 0.77 | 1.12 | 竖着，鞘尖朝上 |
| `gesture_treasure_hand_vial` | `release` 1.90 s | 0.00 | 0.60 | 0.98 | 搁进对方掌心 |
