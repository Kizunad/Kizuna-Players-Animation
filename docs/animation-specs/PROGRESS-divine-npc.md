# 神兵三个人物

需求单 handoff/i5-c4-c8-work/divine/CLIPS.md（0.1.2），收在 `divine_npc.bbmodel`。制作：MotionBricks `scripts/divine_actions.py`（关键姿势，手和剑身方向反解）→ `author_divine_pa.py` → `import_divine_pa.py`。全是玩家骨架，没有 `_robed`。

- 首尾：四式、三掌都从战斗架势 `stance_idle` 起、回到它；应战从垂手站到架势，认输反过来；费听潮两段首尾都是垂手站。
- 练功的人起身 `gesture_frost_keeper_wake` 收在垂手站，进推冰前先播 `calm_guard_up`。
- 刀剑按流火、坠星的实物模型量穿模（门禁 `flowing_ember`、`falling_star`）。`release` 之后兵器不在手里，宿主也要在这一刻才把兵器拿走。
- `phases` 是错峰用的窗，`impact_window` 才是出手段；甩火两者不重合，挥击段（`swings`）按 `impact_window` 量。

| 剪辑 | 中文名 | 时长 | 关键时刻 |
|---|---|---|---|
| `ember_chop`（`_off`） | 大头目·劈柴 | 1.30 s（26 刻） | 第 11 刻劈到膝；右脚踏前再撤回 |
| `ember_sweep`（`_off`） | 大头目·燎草 | 1.20 s（24 刻） | 第 9 刻扫到正前；右脚后撤半跪，刀在小腿到膝盖高 |
| `ember_spin`（`_off`） | 大头目·甩火 | 1.50 s（30 刻） | 第 13 刻甩到正前；绕左脚转身一圈，动 root |
| `ember_upcut`（`_off`） | 大头目·挑炭 | 1.25 s（25 刻） | 第 10 刻挑起 |
| `gesture_fort_chief_accept` | 大头目·应战 | 2.0 s（40 刻） | 刀扛肩，左手勾两下 |
| `gesture_fort_chief_yield` | 大头目·认输 | 3.9 s（78 刻） | 0.74 s 右膝落地，`release` 2.02 s 刀推到对方脚前松手，之后自己站起来 |
| `ice_sit_push` | 练功的人·推冰 | 1.40 s（28 刻） | 第 12 刻双掌到底，停 0.3 s |
| `ice_sit_press` | 练功的人·压雪 | 1.50 s（30 刻） | 第 14 刻右掌按下 |
| `ice_sit_backhand` | 练功的人·拂霜 | 1.20 s（24 刻） | 第 8 刻左手背横甩 |
| `gesture_fei_tingchao_lay_sword` | 费听潮·解剑 | 3.15 s（63 刻） | 1.20 s 到 2.40 s 双手横剑停住 |
| `gesture_fei_tingchao_yield_sword` | 费听潮·交剑 | 2.75 s（55 刻） | 1.40 s 剑柄朝前递出，`release` 1.62 s 松手，1.98 s 退半步 |
