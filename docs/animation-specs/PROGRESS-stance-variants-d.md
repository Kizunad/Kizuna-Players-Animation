# 战斗架势变体·背枪、棍、弓弩、扇、软兵、暗器、杂物

2026-12-26。18 种架势，每种 `_enter`、`_idle`（2.4–3.8 秒循环）、`_exit`，共 54 段。前四类在 `stance_long.bbmodel`，后四类在 `stance_misc.bbmodel`。
全组的分层、走跑怎么叠、命名见规格 `handoff/i5-c4-c8-work/combat-stance/SPEC.md`。中平枪、低尖枪两种在牵头窗口那一组。

| 类别 | 变体 | 样子 |
| --- | --- | --- |
| 长枪 | `stance_spear_back` | 右手反背腰后，枪斜贴后背，枪尖从左肩后上方出头，左掌前探 |
| 棍 | `stance_staff_brow` | 两手竖握，棍立在身前偏右，和眉齐，站得窄而正 |
| | `stance_staff_shoulders` | 棍横担在肩后，两腕搭着，身子松垮偏侧 |
| | `stance_staff_armpit` | 棍尾压在右腋下，棍梢斜指前下，左掌立在胸前 |
| 弓 | `stance_bow_low` | 弓斜垂身前右下，左手捏弦停在弓把旁，略俯身 |
| | `stance_bow_half` | 全侧身，弓臂平伸，弦拉到半路 |
| 弩 | `stance_crossbow_aim` | 右手托机、左手托前，端平贴脸瞄着 |
| | `stance_crossbow_low` | 单手提弩斜朝地，左手虚按腰侧，站得直 |
| 扇 | `stance_fan_veil` | 侧身窄步，开扇立在口鼻前，左手背后 |
| | `stance_fan_point` | 弓步，手臂送直，合扇扇尖点人，左手剑指 |
| 软兵 | `stance_whip_swing` | 右手垂提，鞭圈垂在手的外下方，腕子画圈带着鞭走 |
| | `stance_whip_wrap` | 右前臂横在胸前，鞭盘在臂上，马步沉 |
| 暗器 | `stance_dart_sleeve` | 右臂平伸、掌心向下对着人，左手托肘 |
| | `stance_dart_fingers` | 低身，右手夹镖收在耳后，左手前伸遮着 |
| 杂物 | `stance_prop_lantern` | 灯笼或火把高举在脸侧往前照，左臂屈肘护在胸侧 |
| | `stance_prop_gourd` | 歪着身子提葫芦到嘴边，左手叉腰 |
| | `stance_prop_hoe` | 两手把锄头抡在肩后，张着腿，缩着头 |
| | `stance_prop_bench` | 两手把长凳端在身前，凳腿朝人 |

## 门禁登记

- `WEAPON_SHAPES` 新加 bow、crossbow、fan、whip、hoe、lantern、gourd、bench，按正式物品的第三人称 display 量，同类取最长的一件；枪、棍用原有的 spear、staff。
- `WEAPON_PREFIXES` 按类别登记。**暗器两种没有登记**：袖箭绑在小臂上、镖捏在指间，都比手短，门禁只查身体，不查手里的东西。
- `STANCE_VARIANT_LOOP_IDS`、`UNBALANCED_WINDOW_PREFIXES` 各加了自己的名字。

## 接线时留意

- 弓在右手、弦在左手，和 `bow_draw` 一致。
- 门禁只量兵器的一条中线，弩臂、鞭圈、锄头这类宽的量不到。另外用正式物品模型的顶点把 18 种量过一遍（`handoff/i5-c4-c8-work/combat-stance/work-d/model_check.py`，粗臂，手和手指不算），据此改了四种。改完还剩的，都不到 2 像素：
  - 兵器贴着持握的手臂：背枪、腋下夹棍、弩垂腰、长凳、绕臂的鞭，1.3–1.8。
  - 进入、退出途中擦过腿或胯：背枪、弩、长凳，最深 1.9；镖退出时擦头 0.8。
  - 待机时：担肩的棍压着后背 1.2、后脑 0.8；齐眉的棍尾贴右腿 1.1；弩托贴脸 0.5。
- `whip_swing` 用索引 `item_rotation` 让鞭子绕柄转 150 度：游脊的手持模型往上盘一圈，照原样拿会穿过小臂（最深约 2 像素）。走跑时上身层取这一段的 `_idle`，`item_rotation` 也要跟着取。进入的头一下、退出的末一下还会蹭着小臂，因为游脊平时垂手拿着就是穿的，要改物品模型才能消掉。
- `whip_wrap` 的鞭身就是缠在右前臂上的，模型和小臂有约 1.3 像素相交。
- 铁扇只有合拢的模型，不给它用 `fan_veil`；摇光拿在手里就是开的。
- 长凳现在没有手持 display，拿起来只有原大的三分之一。`prop_bench` 按这条建议值摆：`{"rotation":[90,180,0],"translation":[-5.6,0,0],"scale":[0.85,0.85,0.85]}`，要装饰仓补上，游戏里才对得上。
- 青竹节鞭是硬兵，不要套软兵两种，归到单手剑或锏那一类。
- 伞、拂尘全仓没有物品，没做。
