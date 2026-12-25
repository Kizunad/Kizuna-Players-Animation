# 铁匠 9 段（玩家版和 `_robed` 各一份）

作者脚本：MotionBricks-Intergrate-Test/scripts/author_smith_pa.py（设计在 smith_actions.py，逐帧反解），
`import_smith_pa.py` 接进 `models/player_skeleton_classic/smith.bbmodel`。站位：铁砧在身前一格，砧面离脚一格。

| 剪辑 | 中文名 | 时长 | 播法 | 换道具、离手的时刻 |
|---|---|---|---|---|
| `gesture_smith_take` | 接过看刃 | 2.0 s | 一次 | |
| `idle_smith_whet_enter` | 砧上磨刀·起 | 0.8 s | 一次 | |
| `idle_smith_whet` | 砧上磨刀 | 4.8 s | 循环，一下 0.8 s | 每下推出在第 0.4 s |
| `idle_smith_whet_exit` | 砧上磨刀·收 | 1.0 s | 一次 | |
| `idle_smith_reforge_enter` | 砧上锻打·起 | 1.2 s | 一次 | 0.40 兵器换到左手，0.60 按上砧面，0.80 右手抓起锤 |
| `idle_smith_reforge` | 砧上锻打 | 4.8 s | 循环，一锤 1.2 s，两重两轻 | 锤落在每锤第 0.6 s |
| `idle_smith_reforge_exit` | 砧上锻打·收 | 1.0 s | 一次 | 0.30 放锤，0.55 兵器换回右手 |
| `gesture_smith_sight` | 对光看刃 | 3.0 s | 一次，首尾接磨刀循环 | 2.10 吹铁屑 |
| `gesture_smith_hand_back` | 倒柄递还 | 1.5 s | 一次 | 0.90 离手 |

- 村民头上有一圈帽檐，`_robed` 磨刀时头比玩家版抬高 10 度，帽檐才不切进执石的手。
- 循环剪辑的脚陷地门禁不查，另量过：最深 0.24 像素。
- 兵器不穿身：磨刀、三段手势按剑量，锻打的循环和收段按锤量，进入段右手先拿剑，整段按剑量、0.80 秒抓锤以后另用锤子量；锻打时左手的兵器另量过。
- 锻打进入段的登记：右手先拿剑、0.8 秒才抓锤，按剑登记，抓锤以后另用锤子量过，不碰头。
