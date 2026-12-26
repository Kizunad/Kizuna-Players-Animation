# 战斗架势变体

现有的 `stance_idle` 一套不变。每种变体三段：`stance_<类别>_<变体>_enter`（0.5 秒）、`_idle`（2–3.6 秒循环）、`_exit`（0.5 秒）。`_enter` 末帧、`_exit` 首帧就是 `_idle` 首帧。

## 这一批（徒手 10、单手剑 2、长枪 2）

| id（`stance_` 后面） | 名字 | 待机 | 看点 |
|---|---|---|---|
| unarmed_santi | 三体式 | 循环 | 前掌前劈，后掌按在腹前，重心在后腿 |
| unarmed_ball | 抱球起手 | 循环 | 两掌上下相对，抱在身前 |
| unarmed_tiger | 虎形 | 循环 | 弓身前压，两爪一高一低 |
| unarmed_crane | 鹤形 | 循环 | 单脚站，两臂张起，手成喙 |
| unarmed_snake | 蛇形 | 循环 | 身子拧低，前手如蛇头探出，后手高起 |
| unarmed_drunk | 醉架 | 循环 | 身子后仰歪斜，两手虚捏酒杯，胯画圈 |
| unarmed_boxer | 高位拳架 | 循环 | 站得高，两拳护颧，脚跟一弹一弹 |
| unarmed_longfist | 亮掌 | 循环 | 侧身拔直，前掌立推，后掌高架 |
| unarmed_elbow | 顶肘式 | 循环 | 侧身马步，前肘朝前顶，后拳收在腰侧 |
| unarmed_bridge | 问手桩 | 循环 | 正身内扣膝，一手摊出，一手护肘 |
| sword_level | 单手剑·中平前指 | 循环 | 右脚在前侧身，剑平指，左手剑指在后 |
| sword_high | 单手剑·高举过头 | 循环 | 剑举过头顶前指，左手剑指在身前 |
| spear_level | 长枪·中平枪 | 循环 | 右手把根在腰侧，枪尖平指 |
| spear_low | 长枪·高把低尖 | 循环 | 右手把根举在头侧，枪尖斜指下 |

## 走跑怎么叠

腿和胯播 `stance_walk_*`、`stance_run`，上身播变体的 `_idle`。上身层从腰起，变体自己的胯转角会丢，接线时要在运行时补进腰：
`R(腰') = R(步子的胯)⁻¹ · R(变体的胯) · R(变体的腰)`（ZYX，只补转角，跟层的淡入一起混）。这一步还没接。

## 登记

- `scripts/bbmodel_store.py` 的 `GROUPS`：stance_unarmed、stance_blade、stance_long、stance_misc，排在 combat 前面。
- `scripts/analyze_animation.py`：拿兵器的进 `WEAPON_PREFIXES`；每个 `_idle` 逐个进 `STANCE_VARIANT_LOOP_IDS`；进退段的失衡窗前缀进 `UNBALANCED_WINDOW_PREFIXES`。漏了哪条，门禁都照样显示通过。
- `build.gradle` 的 `checkAnimationGates` 和 `AnimationSetContractTest` 的段名单。

## 门禁查不到、改动时要看的

待机里肘、腕慢慢漂开，到循环接头弹回来：门禁只拦 720°/s 以上的。待机段的最高转速应在 100°/s 以内，超了就查是哪根骨。
