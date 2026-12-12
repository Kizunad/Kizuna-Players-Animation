# idle_read_ground · 席地看书（鬼市书贩）

> 玩家版 `idle_read_ground_enter`、`idle_read_ground`、`idle_read_ground_exit`（不设 `_robed` 版）。状态：2026-12-05 第三轮（进/出段改锚 `calm_hands_down`）。
> 共用约定见 [鬼市摊主动作总览](PROGRESS-ghost-keepers.md) 与 [共用约定](conventions.md)。

## 1. 目的与触发

鬼市书贩（子夜在荒庙南阶下铺旧布摆书，冷、不看人脸、只看书）主手持书席地盘腿而坐：
- 进入段从平和垂手站蹲下、左手撑地落臀盘腿，捧书低头；
- 循环中双手捧书在膝前低头看，隔几秒右手明显划弧翻一页，中间偶尔把书举近脸前眯眼细看；
- 退出段盘腿收脚、右手撑地蹬起，起身回到平和垂手站。

## 2. 时长与索引

| 段 | 时长 | 索引 |
| --- | --- | --- |
| `idle_read_ground_enter` | 保持末帧 1.25 s（25 tick） | `blend_in` 0.20、`blend_out` 0.20、`hand: main`、`priority: 6`。`timeline` `step_l` 0.22、`step_r` 0.52 |
| `idle_read_ground` | 循环 12.0 s | `blend_in` 0.20、`blend_out` 0.12、`hand: main`、`priority: 6` |
| `idle_read_ground_exit` | 保持末帧 1.10 s（22 tick） | `blend_in` 0.12、`blend_out` 0.25、`hand: main`、`priority: 6`。`timeline` `step_l` 0.84、`step_r` 1.06 |

纳入 `STANDING_LOOP_IDS`、`GROUND_SUPPORT_PREFIXES`（`idle_read_ground` 系列）与 `GRIP_IDS`。

## 3. 关键姿势与进出段

- **看书基准（循环 0 s）**：胯高 `player.seat_hip`、后仰 `player.seat_tilt`，胸前倾 `−16°`、头低垂 `−28°`；双腿外展盘坐（右脚外缘着地在前 `(−1.5, 2.35, −6.8)`、左脚外缘在后 `(1.6, 2.35, −5.4)`）；双手对称捧书于胸前下方（胸局部 `(∓2.6, −2.0, −5.0)`）。
- **进入段 `idle_read_ground_enter`（1.25 s）**：首帧等于 `calm_hands_down` 首帧。`0.04–0.22 s` 先迈左脚至蹲位前脚，再下蹲同时右脚滑前、`0.68 s` 左手撑地缓冲、`0.78 s` 落臀、双腿收成盘腿并捧书低头，末帧等于循环首帧。
- **退出段 `idle_read_ground_exit`（1.10 s）**：盘腿收脚后 `0.32–0.42 s` 右手撑地前倾蹬起，`0.62 s` 站直后左脚先撤（`0.62–0.84 s`）、右脚再归位（`0.84–1.06 s`），双臂自然放下（不经过拳架），末帧逐骨等于 `calm_hands_down` 首帧。

## 4. 循环（12.0 s）

- **1.80–3.80 s & 8.60–10.60 s（右手翻页）**：右手自书页右角抬高 `+2.4 px` 向左上划弧 `+1.6 px` 翻页（指节同步松开再压回书页），头极轻随页面微摆。
- **4.60–7.80 s（凑近眯眼看）**：双手同步把书抬高 `+2.4 px`、凑近脸前，腰胸微前倾、头略偏斜细看，再放回腿上。
