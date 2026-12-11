# 路人窃窃私语

两个路人站着，玩家走近时凑到一起耳语，偷看玩家一眼，再散开。按玩家风评分三组：夸（praise）、闲话（plain）、惧怕（dread）。每段出玩家骨架版（粗臂轨道，细臂共用）和村民骨架版（`_robed`），收在 `whispers.bbmodel`。宿主经 PA-Mobs 的 `gesture.<名>` 标签播。

- 首末帧都是垂手站 `calm_hands_down`（村民是 `calm_hands_down_robed`）的首帧，末帧保持。任意一段播完可以直接接另一段。
- 站位：两人相距 1.25 格，相对而立、各朝玩家外撇 30°。从玩家看，说的人在左，听的人在右。剪辑按这个距离做：站近了会碰头，站远了拍胳膊够不着。
- 说的人用右手挡嘴（朝玩家那一侧），手背朝外。
- 同组的说和听同长、同一刻起播。说的人凑到最近的时刻在下表；听的人的反应晚约 0.3 s。
- 玩家在说的人右侧、听的人左侧，所以偷看分两段，不能互换。
- 散开的两段两人都能用；两人用同一段时起播错开约 0.3 s。
- 耸肩、缩脖用两侧上臂和头的位移通道做（上提最多约 1.3 px、头下缩 0.9 px）。

| 剪辑 | 中文名 | 谁 | 时长 | 对拍 |
|---|---|---|---|---|
| `gesture_whisper_praise_tell` | 附耳夸人 | 说 | 3.5 s | 0.75 s 凑到最近，1.5 s 左手竖拇指 |
| `gesture_whisper_praise_hear` | 听得点头 | 听 | 3.5 s | 1.05 s 起反应，2.65 s 拍对方胳膊 |
| `gesture_whisper_plain_tell` | 附耳闲话 | 说 | 3.0 s | 0.6 s 凑到最近 |
| `gesture_whisper_plain_hear` | 听过就算 | 听 | 3.0 s | 0.95 s 起耸肩，1.9 s 重心换到左脚 |
| `gesture_whisper_dread_tell` | 缩颈低语 | 说 | 3.5 s | 0.3 s、0.75 s 左右各瞄一眼，1.28 s 凑到最近 |
| `gesture_whisper_dread_hear` | 听得一惊 | 听 | 3.5 s | 1.5 s 起一僵，左脚后撤半步 |
| `gesture_whisper_peek` | 偷看一眼（往左） | 听的人 | 1.6 s | 0.5 s 到 0.9 s 看着玩家 |
| `gesture_whisper_peek_tell` | 偷看一眼（往右） | 说的人 | 1.6 s | 0.52 s 到 0.92 s 看着玩家 |
| `gesture_whisper_part_calm` | 散开 | 两人 | 1.8 s | — |
| `gesture_whisper_part_hurry` | 慌忙散开 | 两人 | 1.4 s | — |

村民骨架版 id 加 `_robed`，时长和对拍相同。门禁全部走默认判据，没有加窗口，也没有放宽阈值。
