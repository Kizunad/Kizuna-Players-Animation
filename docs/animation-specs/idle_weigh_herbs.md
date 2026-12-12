# idle_weigh_herbs · 称药（鬼市药婆）

> 玩家版 `idle_weigh_herbs_enter`、`idle_weigh_herbs`、`idle_weigh_herbs_exit`（不设 `_robed` 版）。状态：2026-12-05 第三轮（进/出段改锚 `calm_hands_down`）。
> 共用约定见 [鬼市摊主动作总览](PROGRESS-ghost-keepers.md) 与 [共用约定](conventions.md)。

## 1. 目的与触发

鬼市药婆（东边「秘药杂符」棚里，空手、精明嘴碎）站在摊后称药：
- 左手高提一杆小秤（胸前虚握），右手垂在右腰旁待取药；
- 循环中右手捏药放进秤盘，再拨动秤砣滑移、凑近细看秤星、满意点点头；
- 隔一阵左手放低休息，右手到身侧把药包上下掂三下。

## 2. 时长与索引

| 段 | 时长 | 索引 |
| --- | --- | --- |
| `idle_weigh_herbs_enter` | 保持末帧 0.85 s（17 tick） | `blend_in` 0.15、`blend_out` 0.12、`hand: main`、`priority: 6`。`timeline` `step_l` 0.44、`step_r` 0.72 |
| `idle_weigh_herbs` | 循环 12.0 s | `blend_in` 0.20、`blend_out` 0.12、`hand: main`、`priority: 6` |
| `idle_weigh_herbs_exit` | 保持末帧 0.85 s（17 tick） | `blend_in` 0.10、`blend_out` 0.15、`hand: main`、`priority: 6`。`timeline` `step_r` 0.38、`step_l` 0.72 |

纳入 `STANDING_LOOP_IDS`。

## 3. 关键姿势与进出段

- **称药基准（循环 0 s）**：日常站位，重心微偏左腿（`weight_shift +0.5`）；左手抬至左胸前高悬提秤（胸局部 `(2.2, 0.9, −5.8)`），右手自然垂在右腰旁外侧（`(−6.0, −4.0, −2.6)`），左右一高一低、轮廓分明。
- **进入 / 退出段（各 0.85 s）**：首帧/末帧逐骨对齐 `calm_hands_down` 首帧；按关节角直接插值并套用 `npc_calm.stagger`（左臂为主链，肘不经共用反解），分左右两步换脚避免滑步。

## 4. 循环（12.0 s）

- **1.30–3.10 s（捏药入盘）**：右手拇食指捏药划弧凑近左秤盘上方放入，左秤盘略沉一下（`−0.6 px`）。
- **3.10–5.60 s（拨秤砣、看秤星、点头）**：右手沿着秤杆从左向右滑拨秤砣，腰胸前探、头低凑近看秤星，随后清晰点头两下。
- **6.00–9.30 s（掂药包）**：左手暂放低到左腰旁休息，重心换到右腿，右手在右身侧掌心朝上（`y_rot +62°`）上下掂三下药包，最后回基准。
