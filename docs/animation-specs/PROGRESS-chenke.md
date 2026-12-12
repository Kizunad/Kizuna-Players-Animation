# 陈恪动作进度

更新：2026-12-13。剧情仓守墓人线的剑客陈恪（`RivalVisit`、`RivalDuel` 按名字调 `kizuna_players_animation_mobs.gesture.chenke_<名>`、`idle.chenke_wait`）。只出玩家骨架版（陈恪是玩家模型，实体打 `skeleton.player`），右手握原版铁剑（`hand: main`）。录入 `models/player_skeleton_classic/chenke.bbmodel`。设计在 MotionBricks `scripts/npc_chenke.py`，生成 `author_chenke_pa.py`，导入 `import_chenke_pa.py`。逐段 mp4 在剧情交接目录 `handoff/i5-c4-c8-work/chenke/mp4/`。

- 手势首尾等于垂手站 `calm_hands_down` 首帧（他不摆别的姿态时 PA-Mobs 播的就是它，剑在垂着的手里、原版那样剑尖朝前）。
- 剑的朝向按世界方向算：腕位置反解，手骨朝向由剑身该指的方向、剑面法线直接求出；绕小臂长轴的拧转最多 70° 交给小臂，余下留在腕上（关节角、欧拉角不换支）。
- `gesture_chenke_tomb_bow` 用索引 `item_rotation` 把剑在拳里翻成反握（绕挂点 X 转半圈）；挂点角和手骨一样随 stagger 往后错 0.09 s。
- 首见一幕的节拍（Story `RivalVisit`）：行礼 0 刻、认剑 60、问 140、约定 220、走 290。行礼 72 刻，认剑第 60 刻叫、排到 72 刻起播（PA-Mobs 手势排队，不截断），60 刻播完，140 刻问之前收住；问 52 刻，220 刻约定之前收住。

| ID | 名 | 类型与时长 | 遮罩 | 剑 |
| --- | --- | --- | --- | --- |
| `gesture_chenke_tomb_bow` | 向碑行礼 | 一次性（末帧保持） 3.60 s（72 tick） | full | 0.23–0.71 s 翻成反握，2.73–3.11 s 翻回（`item_rotation`） |
| `gesture_chenke_promise` | 约练成再来 | 一次性（末帧保持） 2.92 s（58 tick） | full | 正握 |
| `gesture_chenke_recognize` | 认剑 | 一次性（末帧保持） 3.00 s（60 tick） | full | 正握 |
| `gesture_chenke_ask` | 问那两手 | 一次性（末帧保持） 2.60 s（52 tick） | full | 正握 |
| `gesture_chenke_invite` | 约剑 | 一次性（末帧保持） 2.70 s（54 tick） | full | 正握，剑尖点地 |
| `gesture_chenke_teach` | 口授 | 一次性（末帧保持） 3.50 s（70 tick） | full | 正握，竖在身前偏右 |
| `gesture_chenke_laugh_curse` | 笑骂 | 一次性（末帧保持） 3.10 s（62 tick） | full | 正握，松垂；拍腿事件 `clap` |
| `idle_chenke_wait_enter` | 抱剑等人·进 | 一次性（末帧保持） 1.30 s（26 tick） | full | 正握，转竖贴左肘前 |
| `idle_chenke_wait` | 抱剑等人 | 循环 8.00 s（160 tick） | full | 正握，竖抱 |
| `idle_chenke_wait_exit` | 抱剑等人·出 | 一次性（末帧保持） 1.30 s（26 tick） | full | 正握，放回身侧 |

## 每段

### `gesture_chenke_tomb_bow` 向碑行礼
右手提剑到身前低处，剑尖从前方往下转、在拳里翻成反握；拳提到胸口下方，剑尖朝下竖在身前；左掌从左前盖住右拳成抱剑礼（0.62–0.98 s）；从腰往前躬约 30°、头跟着低（0.98–1.38 s），停到 2.0 s；直起，停一拍；左手先放（2.42–2.8 s），右拳落回身前低处、剑翻回正握，手放回身侧。收势慢，像对故人。躬身时剑身始终竖直朝下，剑尖最低离地约 4 px，不扫腿。

### `gesture_chenke_promise` 约练成再来
面朝对方。右手把剑先往前平端、再转成横在胸前（剑尖朝左、拳心朝下、剑面斜着朝人）；不是守架：身子不沉不侧、脚不动。左手掌心朝上托到剑身中段下面（0.42–0.78 s），剑在掌上轻拍两下（0.92–1.24 s）；剑转回朝前、手放回身侧；左手抬到胸前朝对方往外一摆（回去练，练成了我再来），放下。

### `gesture_chenke_recognize` 认剑
转过身来，眼睛先落到对方手里那柄旧剑上（他左前下方），下巴朝它一抬；自己的剑提到小腹前、剑尖朝前下偏左，低头看一眼，拇指在剑格上来回蹭两下（他的老习惯）；再抬眼看人，头微偏、轻点一下，像笑；剑放回身侧。

### `gesture_chenke_ask` 问那两手
考小辈的口气：剑尖往前下一沉（不对着人）；左肩先往后一收，左手抬到胸前竖起两根指头，手腕左右晃两下；头往右一歪、下巴略收，上身往前凑一点；放下。

### `gesture_chenke_invite` 约剑
「来，空坪上过两手」：上身往右前转向空坪，剑往右前下方一送、剑尖在地上点一下（点完弹起一点），头跟着朝空坪一摆，再转回来看人、下巴一点；收剑回身侧。剑最低离地约 1.4 px，不进地。

### `gesture_chenke_teach` 口授
讲那一路剑怎么走：剑竖到身前偏右（剑尖朝上偏外、剑面朝对方，不挡自己的脸），左手竖两指搭到剑格上，顺着剑身慢慢往上比到剑尖，到头往前上一挑，眼睛跟着手指走；点一下头，左手收回，剑放回身侧。

### `gesture_chenke_laugh_curse` 笑骂
架子被拆开那一下：右脚往后撤半步、上身往后一仰，随即左手往左大腿上一拍（0.96 s，事件 `clap`），弯腰笑，肩和头一颠一颠；笑完右脚收回、直起身。剑在右手里松松垂着、往外让开。

### `idle_chenke_wait_enter` / `idle_chenke_wait` / `idle_chenke_wait_exit` 抱剑等人
进：右拳沿身前提到左肘前、剑转竖；左臂先绕到身前下方再收上来压在右小臂上（不从腰侧直插，免得穿腰）；身子跟着往左拧一点、胸略一挺，头先低一眼看剑再抬起；指头各按拍子攥。循环：两臂抱着不动，重心换一次腿、肩松一下，首帧即循环首帧。出：倒过来，右手腕比小臂后到 0.1 s，收到垂手站首帧。抱的位置在胸前偏前，细胳膊（slim）也不进胸。
