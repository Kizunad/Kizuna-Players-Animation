# 医疗自用动作进度

更新：2026-12-03。医疗附属（`meridian_medical`）自己给自己缠伤、上夹板的五段动作，每段有玩家版（粗臂、细臂共用一份轨道）；手臂、躯干三段另有村民骨架版（id 末尾加 `_robed`）。

2026-12-16（0.1.2）：上夹板、包扎的手臂和腿两对重做（原来两段都是弓身双手抱在胸前，分不出在干什么），时长和事件时刻不变；腿的村民骨架版删去——袍块挂在胯上，胯不能再低、也不能前倾，手离膝和小腿最近还差 8–10 px，且没有代码会播（医疗读条只有玩家能起）。将来做「给别人治」时另做施救方剪辑。

制作：MotionBricks 流程的新增脚本（`MotionBricks-Intergrate-Test/scripts/` 下 `medical_actions.py` 设计数据、`author_medical_pa.py` 逐帧解算和写 `.bbmodel`、`import_medical_pa.py` 收进 PA 的 `medical` 分组并接索引）。**这是程序做的第一版，之后可由 Gemini 的版本替换**，id、时长、事件时刻不变即可。

| ID | 用途 | 时长 | 事件 |
| --- | --- | --- | --- |
| `medical_wrap_leg` | 布条、绷带、金疮药用在腿上：右膝跪地，左手按住布头，右手绕左小腿上段由下往上一圈圈缠，最后掖住 | 2.0 s，保持末帧 | `step_r` 0.40 / 1.67，`rub` 0.80 / 1.20 |
| `medical_wrap_arm` | 用在手臂、手上：左前臂横在胸前，右手绕着缠 | 2.0 s | `rub` 0.50 / 1.00 / 1.50 |
| `medical_wrap_torso` | 用在胸、腹、颈、头：两手绕胸前一前一后缠 | 2.0 s | `rub` 0.50 / 1.00 / 1.50 |
| `medical_splint_leg` | 夹板上在腿：右膝跪地，两手把两块板贴到左小腿两侧、比齐、压住，再三处兜过去勒紧 | 3.0 s，保持末帧 | `step_r` 0.40 / 2.67，`rub` 1.30 / 1.80 / 2.10 |
| `medical_splint_arm` | 夹板上在手臂、手 | 3.0 s | `rub` 0.60 / 1.30 / 1.80 / 2.30 |

全部 `mask: full`、优先级 6、淡入 0.20 s、淡出 0.25 s、`hand: main`（左主手整段镜像）、`fpv: false`；首末帧等于 `stance_idle` 首帧。宿主按读条长度给 `playback_rate`（倍率只能放慢 (0, 1]）：读条比剪辑长就放慢，比剪辑短就原速播、读满由宿主 `stop`。

## 设计要点

- 臂只有 7 px 长，肩宽 10 px，自缠的位置都放在臂展八成以内；手按**腕**（手骨枢轴）反解，腕角直接写，不按掌心朝向反解（够不着的朝向会把腕拧过 120°）。
- 腿（0.1.2 重做）：右膝跪地（膝、小腿算支撑面，`analyze_animation.py` 的 `GROUND_SUPPORT_PREFIXES`），左脚在蹲位原处不动，躯干前倾到 −85° 并朝左腿拧，手在左小腿上段干活；右脚迈到跪位（起身迈回），迈步时胯先移到左脚上方。跪地小腿导出抽帧后比解算低约 0.1 px，抬胯门槛用 −0.03。
- 躯干错峰：胯、腰、胸、头依次晚 0.033 s；保持型剪辑最后 0.25 s 停在站姿。
- 躯干缠绕只绕到身侧（60°）不绕到背后：上臂过万向节角，欧拉角会翻支，末帧与站姿接不上。

- 2026-12-24：`medical_wrap_arm`、`medical_splint_arm` 细臂版的前臂中心落进腰、胸（门禁不过）。两段的左右前臂各加一条平滑小修正（首末为 0），上臂、手腕角、时长和事件时刻不变。这条修正直接写在 `medical.bbmodel` 里；重跑 `author_medical_pa.py` 会把它冲掉，要重新加。

## 门禁

`checkAnimationGates` 已登记全部八段（`build.gradle`）。`scripts/analyze_animation.py` 对玩家版量粗臂、细臂，对 `_robed` 版量村民几何，十五项量全部通过（2026-12-03）。声明的阶段只有「躯干链 胯 → 腰 → 胸」一段（站姿 → 工作姿势）：绕圈是匀速来回的小动作，没有单峰主动作，不声明臂链。

## 预览

GIF 在 `handoff/i5-c4-c8-work/medical-gifs/`（三视角，玩家版 classic、slim）。离线渲染器不出村民骨架版。

## 抹药、贴膏药、拔箭（2026-12-23）

三样各出手臂、腿、躯干；手臂、腿另有 `_off`（伤在右边、左手干活），共 15 段，只有玩家骨架。从 `stance_idle` 首帧起，`mask: full`、优先级 6、淡入 0.20 s、淡出 0.25 s，`_off` 的 `hand` 是 `off`，其余是 `main`；两种左主手都整段镜像。宿主选段：伤在主手对侧用原段，伤在主手同侧用 `_off`。

| ID | 时长 | 关键时刻（`rub`） | 末帧 |
| --- | --- | --- | --- |
| `medical_salve_{arm,leg,torso}`、`_{arm,leg}_off` | 3.0 s | 0.50 蘸药（无事件）；0.90、1.50、2.10 各抹一道；2.60 按住 | 停在按住 |
| `medical_plaster_{arm,leg,torso}`、`_{arm,leg}_off` | 2.0 s | 0.40 揭开；1.00 贴上；1.40 压实 | 停在压住 |
| `medical_pull_arrow_{arm,leg,torso}`、`_{arm,leg}_off` | 3.2 s | 0.50 握住；2.00 拔出 | 回到站姿 |

- 手里的东西由宿主画：药罐在不干活的手心里（掌心朝上）；膏药在干活的手上，0.25–1.00 s；拔出的箭在干活的手上，2.00–2.80 s。手臂、腿两种拔箭是拇指朝外攥，箭头在小指那头；躯干是拇指朝身子，箭头在拇指那头。
- 伤臂：手臂三样里伤臂横在身前当台子，抹药时它的手心还托着药罐。拔出后伤臂收到怀里，干活的手捂上去；腿、躯干由另一只手捂。
- 腿：弯腰处理大腿下段和膝，不跪。`_off` 先换步（右脚上前、左脚撤后），两次抬脚那一下重心出支撑面，按 `unbalanced_windows` 申报，都不到半秒。
- 设计数据 `MotionBricks-Intergrate-Test/scripts/wounds_actions.py`，解算 `author_npcd_pa.py --set wounds`，导入 `import_npcd_pa.py --set wounds`。

## 旧包扎、上夹板的 `_off`（2026-12-23）

`medical_wrap_arm_off`、`medical_wrap_leg_off`、`medical_splint_arm_off`、`medical_splint_leg_off`：伤在右边、左手干活，时长和事件同原段，原段没动。腿的两段左膝跪地，进场右脚先上前、左脚再撤后跪下，起身倒着来。解算 `author_medical_off_pa.py`，导入 `import_npcd_pa.py --set medical_off`。

## 止血带、吊臂、取下绷带和夹板（2026-12-24）

共 17 段，只有玩家骨架，`mask: full`（吊臂姿态除外）、优先级 6。`_off` 伤在右边、左手干活，`hand: off`；吊臂的左右说的是**断臂**，`hand: none`，不随左主手镜像。

| ID | 时长 | 关键时刻（`rub`） | 末帧 |
| --- | --- | --- | --- |
| `medical_tourniquet_arm`、`_arm_off` | 3.0 s | 0.42 兜过去；0.92 勒紧；1.55、1.95、2.30 绞棍各拧一圈；2.55 别住 | 停在别住 |
| `medical_tourniquet_leg`、`_leg_off` | 3.0 s | 0.46、0.94；1.60、1.98、2.34；2.55 | 停在别住 |
| `medical_sling_put_on_left`、`_right` | 3.0 s | 0.60 布从肘下穿过；1.50 绕到颈后；2.40 打结抽紧 | 接 `sling_hold` 首帧 |
| `medical_sling_hold_left`、`_right` | 3.2 s 循环 | 无 | 只动断的那条手臂（`mask: l_arm` / `r_arm`，优先级 5），叠在走、跑上 |
| `medical_unwrap_arm`、`_arm_off` | 2.4 s | 0.62、1.05、1.50 各抽一把 | 回到站姿 |
| `medical_unwrap_leg`、`_leg_off` | 2.6 s | 0.64、1.22、1.72 | 回到站姿 |
| `medical_unwrap_torso` | 2.4 s | 0.60、1.26 | 回到站姿 |
| `medical_unsplint_arm`、`_arm_off` | 2.8 s | 0.64、1.02 挑开两道结；1.42 揭下板子 | 回到站姿 |
| `medical_unsplint_leg`、`_leg_off` | 3.0 s | 0.60、1.02 挑开两道结；1.50 两块板往两旁分开 | 回到站姿 |

- 取下的不是倒放缠绕：缠是绕圈，拆是一把一把往外抽；取夹板是挑结、揭板。
- 吊臂姿态登记在 `scripts/analyze_animation.py` 的 `ARM_OVERLAY_IDS`：单臂叠加，只量那条手臂。右臂那份在左臂上解好，再跟着胸口左右翻，两边吊得一样弯。
- 解算 `author_npcd_pa.py --set aids`、`--set undo`，导入 `import_npcd_pa.py` 同名。

## 自己治伤：坐、蹲、跪着处理，村民骨架补齐（2026-12-27）

怪、NPC、同伴自己治伤用，也给玩家骨架的人用。`mask: full`、优先级 19、`fpv: false`，淡入 0.20 s、淡出 0.25 s（`medical_drop_and_rise` 是 0.08、0.12）。除两段抹药停在按住，其余都回到 `stance_idle` 首帧，坐下和起身含在同一段里。`_off` 是伤在右边、左手干活；村民版的右边写作 `_off_robed`。

| ID | 骨架 | 时长 | 关键时刻 |
| --- | --- | --- | --- |
| `medical_wrap_leg_seated`、`_off` | 玩家、村民 | 3.0 s | `rub` 1.05、1.38、1.73 各缠一圈，2.08 掖住 |
| `medical_wrap_arm_crouched`、`_off` | 玩家 | 3.0 s | `rub` 0.87、1.21、1.55，2.05 咬住布头扯紧 |
| `medical_wrap_torso_kneeling` | 玩家 | 3.0 s | `rub` 0.94、1.58 各绕一回，2.15 打结扯紧 |
| `medical_splint_leg_seated`、`_off` | 玩家、村民 | 4.0 s | 1.28–1.42 两块板比上去压住，`rub` 1.84、2.34、2.84 各勒一道 |
| `medical_splint_arm_seated`、`_off` | 玩家 | 4.0 s | 1.34 板子比齐，`rub` 1.97、2.32 各缠一圈，2.85 咬住布头扯紧 |
| `medicine_swallow` | 玩家 | 1.6 s | `sip` 0.78 药进嘴 |
| `medical_look_out` | 玩家、村民 | 1.5 s | 0.52–0.66 看左，0.90–1.02 看右 |
| `medical_drop_and_rise` | 玩家、村民 | 0.6 s | 首帧是低位；`release` 0.26 布脱手 |
| `medical_salve_arm_robed`、`medical_salve_torso_robed` | 村民 | 3.0 s | 同玩家版：0.90、1.50、2.10 各抹一道，2.60 按住 |
| `eat_robed`、`drink_robed` | 村民 | 1.6 s | 吃：0.47、1.09 各咬一口；喝：0.60–0.98 仰头 |

- 袍子不能真跪：玩家骨架缠躯干跪右膝，村民腿上两段是袍子铺开坐着，伤腿从袍边屈出来。
- 坐下起身单脚换位的两小段按 `unbalanced_windows` 申报。
- `eat_robed`、`drink_robed` 放在 `medical` 分组（`scripts/bbmodel_store.py`）。
- 设计 `MotionBricks-Intergrate-Test/scripts/heal_actions.py`，解算 `author_heal_pa.py`，导入 `import_heal_pa.py`，出片 `render_heal_mp4.py`。
