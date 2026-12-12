# gesture_spine_tap · 书脊敲布（鬼市书贩）

> 玩家版 `gesture_spine_tap`（不设 `_robed` 版）。状态：2026-12-05 已验收。
> 共用约定见 [鬼市摊主动作总览](PROGRESS-ghost-keepers.md) 与 [共用约定](conventions.md)。

## 1. 目的与触发

鬼市书贩坐着交谈时的专属一次性动作（角色卡：「用书脊在布上敲一下代替回答；不看人脸」）：眼不抬，把书高举竖起，书脊有力往面前的布上敲一下，放回腿上接着看。首尾逐骨对齐 `idle_read_ground` 首帧。

## 2. 时长与索引

- `gesture_spine_tap`：一次性 1.20 s（24 tick），`priority: 8`、`blend_in: 0.15`、`blend_out: 0.20`、`hand: main`、`loop: false`。
- `phases`: `[{"id": "tap", "start": 0.34, "end": 0.64, "chain": ["waist", "chest", "r_upper_arm", "r_forearm", "r_hand"]}]`。
- 纳入 `GROUND_SUPPORT_PREFIXES` 与 `GRIP_IDS`。

## 3. 分阶段动作（1.20 s）

| 时段 (s) | 动作 |
| --- | --- |
| 0.00–0.36 | 全程低头看书（头俯仰保持 `−28°` 至 `−32°` 不抬眼）；胸微挺蓄势，右手把书往上举起竖立（胸局部 `(−3.4, 1.2, −6.5)`，腕上翘 `−68°`），左手稳托底 |
| 0.36–0.58 | 腰胸前倾、右手带动书脊向下有力往面前的布面敲一下（`(−3.6, −2.0, −5.0)`，小幅过冲回弹） |
| 0.58–1.20 | 略提一下再稳稳放回腿上接着看书，首尾速度为零 |
