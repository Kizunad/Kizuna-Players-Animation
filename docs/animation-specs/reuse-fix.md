# 复用普查修复：十三段专属剪辑

> 状态：2026-12-04 规格与资源同批交付（任务书 `handoff/i5-c4-c8-work/REUSE-FIX-TASK.md`「一、动作」A1、A2、A3、A5、A6）。
> 先做后审：本页没有经过审阅方事前确认。原型脚本 `handoff/i5-c4-c8-work/reuse-anim/scripts/author_reuse_pa.py`，
> GIF 在同目录 `gif/`（粗臂、细臂各原速、慢放一份）。

这十三段换掉的是原来借用的剪辑：唤魔者、幻术师施法借玩家的 `technique_charge`，卫道士举斧借 `trident_charge`，
陈恪守架借通用抱架 `guard_arms`（及其 `_hit`、`_lower`），村民交易借 `use_item`，熬药副手添水、加炭、拨灰都借下料
`witch_brew_feed_off`。原来的剪辑都还在，给原来的主人用；以下各段只给这里写的宿主播。

除熬药三段外都是 `mask: full`、`hand: main`、`fpv: false`，由 PA-Mobs（施法、举斧、递货）或 Humanoid（陈恪）借玩家骨架播，
左右以右主手模型为准，首帧逐骨等于 `stance_idle` 首帧。保持段写 `"loop": "hold_on_last_frame"`、`loop_region`、
`free_loop_region: true`、`phases: [[0, 进入段末]]`：显式播放播完进入段后在循环段里回绕，PA-Mobs 自动层按
`MobAnimationSelection.holdProgress` 播一遍进入段再在循环段里回绕；循环首尾逐骨相同。

## 施法五段（A1）

PA-Mobs 在客户端读原版同步的 `SpellcasterIllager.DATA_SPELL_CASTING_ID`（mixin `SpellcasterIllagerAccess`），
按法术选段：1 召唤恼鬼、2 尖牙、3 变色归唤魔者，4 分身、5 致盲归幻术师；编号还没同步到时，唤魔者按尖牙、幻术师按分身。
都是循环 2.00 s，优先级 17，淡入 0.15 s、淡出 0.25 s；进入段 0.40 s，分身 0.55 s（两手要从站姿翻到脸前交叉）。两臂高举、手里聚气是共同的底子，每段的手势、身法各不相同：

| 剪辑 | 原版法术 | 进入段 | 循环段 |
| --- | --- | --- | --- |
| `illager_evoker_fangs` | 尖牙（FANGS） | 两臂高举过头，掌心相对聚气，身子往后仰 | 手越举越高，往前下一按（掌心朝下按到腰前），尖牙随之冒出；再慢慢把手兜回头顶 |
| `illager_evoker_summon` | 召唤恼鬼（SUMMON_VEX） | 两臂张成 V 字举过肩，掌心朝上 | 两手往外、往下画半圈落到胯两侧（掌心仍朝上，身子微躬），再兜着往上一托回到 V 字，挺胸仰头 |
| `illager_evoker_wololo` | 变色（WOLOLO） | 右臂直指前方，掌心朝外、指尖朝上；左手扬到左耳边 | 右手指尖画两个小圈，头和上身随念咒的节拍左右摇两下，左手跟着一扬一落 |
| `illager_illusioner_mirror` | 分身（DISAPPEAR） | 两小臂在脸前交叉成 X，低头 | 两臂往左右平平拉开，身子往左一拧又往右一拧，再收回交叉，交叉着抖两下 |
| `illager_illusioner_blind` | 致盲（BLINDNESS） | 两掌在胸前合十、指尖朝前 | 收到胸口吸一口气（上身往后、手肘夹紧），往前推到脸的高度、十指一下弹开，推着抖一会儿，再慢慢收回合十 |

## 举斧 `illager_vindicator_axe_ready`（A2）

卫道士原版 ATTACKING 手势（发现目标举斧）时播。进入 0.60 s、循环 2.00 s，优先级 15，淡入 0.10 s、淡出 0.20 s。
双手握斧：右手握柄中段，左手握在右手下方 4.5 px 处（斧柄局部），斧头扛到右肩上方、刃口朝前上；胯、腰、胸前压，头抬着盯前方。
循环里重心左右晃一下，斧子往上颠两下（等着劈），头跟着目标微转。两脚全程不挪。斧在 GIF 里按 `AXE_GRIP_CENTER` 挂在右手。

## 陈恪守架三段（A3）

Story 目录的守架表现 ID 是 `meridian_story:rival_guard`。Human 的 `HumanTechniqueAnimations.ownGuard` 把它认成「自带三段剪辑的守式」，
Humanoid 守式按它播 `rival_guard`、`rival_guard_hit`、`rival_guard_lower`，不再跟着主手在抱架、兵器架之间换。
通用格挡仍是 `guard_arms` / `guard_weapon`。

按 STORY-CAST 里陈恪的写法（外门剑客，守得稳、脚下不挪）摆横剑架：剑身横在胸前，剑尖指向他的左边、剑面朝前；
左手剑指贴在剑脊约六成处；两脚就站在原地，胯沉 1.2 px、摆正。

| 剪辑 | 长度 | 内容 |
| --- | --- | --- |
| `rival_guard` | 进入 0.50 s、循环 1.60 s；优先级 15，淡入 0.05、淡出 0.08 | 进入段摆好横剑架；循环里深吸一口（胸起伏一次），剑尖细细地左右找空当两下，头跟着对面微转一次 |
| `rival_guard_hit` | 0.50 s 一次性，`reaction: hit`；优先级 16 | 剑身被砸得往胸口一沉一缩（0.06 s 到底），膝一软、上身往后一仰，左手剑指顶住剑脊；随即腰胯一顶把剑推回原位，头往前一探。首末帧都等于守架循环首帧 |
| `rival_guard_lower` | 0.55 s 一次性；优先级 16 | 左手剑指一抹离开剑脊垂下，右腕一翻把剑尖往右下一甩、剑身斜指地面，身子直起来、下巴一扬；末帧等于 `stance_idle` 首帧 |

## 商人递货 `merchant_hand_over`（A6）

PA-Mobs 的 `MerchantAnimations.offer(entity)` / `withdraw(entity)` 播、停（交易窗口开、关）；自动层的 TRADE 动作也选这段。
进入 0.40 s、循环 2.40 s，优先级 15，淡入 0.10 s、淡出 0.20 s。
微躬身，右手托着货往前一递（掌心朝上，托在胸前），左手在腹前虚接。循环里右手把货往前一送、点一下头；
左手 0.9–1.4 s 往前伸去接钱，1.4–1.9 s 收回来往左腰钱袋里一揣，再回腹前；右手跟着往回收一点又递出去。

## 熬药副手三段（A5）

都是 `mask: l_arm` 的单臂覆盖层，优先级 25，淡入 0.10 s、淡出 0.25 s，叠在 `witch_brew` 上；首末帧是下料覆盖层同一个左臂架势，
手指钉在架势左拳。Brewing 的 `BrewCastAnimations.offHandMotion` 按用之前副手里的东西挑：水桶、水瓶倒水，锹拨灰，能烧的加炭，其余下料
（下料仍是 `witch_brew_feed_off`）。

| 剪辑 | 长度 | 内容 |
| --- | --- | --- |
| `witch_brew_pour_off` | 0.90 s（18 tick） | 左臂往前上抬到釜口之上（上臂前屈 32°、肘伸 22°），手腕往里一翻把桶口倒下去（0.42 s 翻到底，事件 `release`），倒的时候桶晃两下，再翻回来收到釜沿 |
| `witch_brew_stoke_off` | 0.70 s（14 tick） | 左臂先往后上一扬，再往前下甩出去、肘几乎伸直，手腕一抖把炭丢进火里（0.34 s，事件 `release`），收回釜沿 |
| `witch_brew_rake_off` | 0.90 s（18 tick） | 左臂伸向前下，手腕压住锹柄，前臂和上臂一推一拉往回刮两下（0.40、0.62 s，事件 `rub`），刮完收回釜沿 |

## 寻隙剑谱三式（orch 12-04 18:58 走查追加）

《寻隙剑谱》（Story `xunxi.txtpb`）三式原先只有图标和名字、没有动作。各做自己的剪辑，正副手各一（副手版整段镜像），
表现 ID `meridian_story:xunxi_<式>`；Human 的 `HANDED_PRESENTATIONS` 收了 `meridian_story:xunxi_`。
寻隙是陈恪、守墓人一路的剑：不抢先手，盯住人等空当，一剑只去一处。和苇间（耳侧、腰侧收剑直线送出）、太极（圆转连绵）、
云溪（快、剑指架势）分开：寻隙的架势剑端在身前正中、剑尖平指对面咽喉，持剑臂半屈贴肋，另一只手垂在左胯外侧，
身子侧一点、下巴压低，像在从剑脊上瞄人。打击两式由族生成器出（`reuse-anim/scripts/xunxi_family.py`，
借用的是苇间族的生成核心，不是苇间的剪辑），错步避锋由 `author_reuse_pa.py` 出（脚真的迈步）。

| 剪辑 | 式卡 | 内容 |
| --- | --- | --- |
| `xunxi_held_thrust`（`_off`） | 顿剑直刺：起手 500 ms、收势 450 ms，第 10 刻落剑 | 剑往回拉到右颊下、剑身贴着视线、剑尖仍指着那人，手肘抬平、身子后坐，在顶点顿住；最后 0.15 s 才直直送出到胸口高，后脚蹬、胯往前一顶，另一只手往后一甩压住身子 |
| `xunxi_back_lift`（`_off`） | 撤步回撩：第 4 刻撤步，第 9 刻撩到，收势 400 ms | 先撤：重心后坐、身子往右后拧，剑尖顺势垂到右后下方，另一只手往前探着护住；落稳后剑从右后下方贴着身侧兜上来，一撩到身前胸口高，剑尖朝前上，胯拧回。和苇间卷叶上撩（身前竖线崩起）分开 |
| `xunxi_side_step_left` / `_right`（各带 `_off`） | 错步避锋：第 2 刻横挪 1 格，生效 100 ms，收势 450 ms，整式 0.65 s | 前脚往挪的方向迈出 3 px 落稳、后脚钉着；胯、腰、胸往左拧成侧身（剑侧的肩在前），往挪的方向侧倾，头反着拧回、脸仍朝前；剑收到胸前、剑尖指正前方，另一只手往后下一甩撑住；收势里前脚收回原站距、回到站姿。不出剑 |

错步左右按功法库 `SIDE` 冲量同一取向挑：输入的横向分量朝右才是 `_right`，其余（含没有输入）是 `_left`
（`HumanTechniqueAnimations.resolve`）。没有输入、缺省一侧被堵而改走另一侧的那一下，剪辑方向会反，罕见，不另处理。
错步两段带 `unbalanced_windows`（迈步那两段单脚着地），`UNBALANCED_WINDOW_PREFIXES` 收了 `xunxi_`。

## 溯息诀起式 `suxi_enter`（orch 12-04 18:58 走查追加）

溯息诀（Basic `later_breathing`）是运功开关：起手 100 ms，此后靠真元维持。原先没有动作。Basic 目录加一条
`presentation { id: "meridian_basic_techniques:suxi_enter" duration: ONCE }`，按 ONCE 播完整段 1.50 s，不随起手结束停。
不借调息：调息（`technique_breath`）是站着两手抬平吐纳一个长回合；这里是坐定入式，短：
坐胯沉身（膝一屈、胯沉 1.8 px）、两手从体侧收到小腹前掌心朝上相叠（右下左上）；吸一口，两掌托着往前上提到心口，胸起头微仰（0.80 s，事件 `cast`）；
呼，两掌沉回小腹、手指一合，肩一松；起身，两手先往两胯外前方分开（不从腰前擦过）再垂回体侧。首末帧都是站姿首帧。

## 门禁

十段全身剪辑和溯息诀起式、错步四段进 `analyze_animation.py` 的 `REUSE_FIX_IDS`（并入 `FULL_BODY_IDS`），三段覆盖层进 `ARM_OVERLAY_IDS`（`"l"`），
寻隙打击四段进 `IMPACT_WINDOW_IDS`；二十二段都进 Gradle `checkAnimationGates`。切换见[过渡表](transitions.md#复用普查修复2026-12-04-资源接入)。
