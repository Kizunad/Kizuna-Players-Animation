# 生人平和待机与手势：总览

更新：2026-12-05。资源已生成，全部过 `analyze_animation.py` 门禁，收进 `npc_calm`、`npc_gestures` 两组。每段的 mp4 在会话交接目录 `handoff/i5-c4-c8-work/npc-peace-idle/mp4/`。接线在 PA-Mobs（`MobIdlePoses`，见其 `docs/design.md`「日常姿态」和 `docs/npc-poses-cookbook.md`）。

起因：剧情里的村民、商人、人物卡角色不打架时也一直摆拳架（`stance_idle`）。普查见交接目录的 `npc-peace-idle/AUDIT.md`。这批给他们一套平和的站姿：拳架只在打斗时出现，进出打斗各有一段过渡。

## 1. 一览

锚点是垂手站 `calm_hands_down` 的首帧。其余各段的首末帧都落在这里，或落在各自循环的首帧上，不再接 `stance_idle`。

| 族 | id | 时长 | 说明 |
| --- | --- | --- | --- |
| 垂手站 | `calm_hands_down` | 循环 12.0 s | 重心挪到左腿、右脚往前挪半步、往右看人、低头看脚下、收脚；手指捻两下 |
| 背手 | `calm_hands_behind[_enter/_exit]` | 进 0.62 / 循环 12.0 / 出 0.57 s | 腰板直、下巴微抬；从右往左扫一圈，深吸挺胸，左脚尖碾开碾回，背后手指敲三下 |
| 叉腰 | `calm_akimbo[_enter/_exit]` | 进 0.55 / 循环 12.0 / 出 0.50 s | |
| 抱臂 | `calm_arms_folded[_enter/_exit]` | 进 0.55 / 循环 12.0 / 出 0.50 s | |
| 扶腰带 | `calm_belt[_enter/_exit]` | 进 0.58 / 循环 12.0 / 出 0.53 s | 往左边看，两手提一提腰带，换腿再换回，手指在带上敲两下 |
| 拢袖 | `calm_sleeves[_enter/_exit]` | 进 0.55 / 循环 12.0 / 出 0.50 s | 缩脖耸肩、在袖里把手再拢一拢，朝右点头，轮流抬脚跟 |
| 进出打斗 | `calm_guard_up`、`calm_guard_down` | 0.45 s、0.70 s | 垂手站 ↔ `stance_idle` 首帧（右脚后撤半步） |
| 说话 | `gesture_talk_nod`、`_raise`、`_wave` | 1.0、1.6、1.7 s | 通用的三种小手势（说话是日常动作，可以共用） |

以上每段都有玩家版和村民骨架版（`_robed`）。

角色专属手势（每个角色自己的剪辑，不共用）：

| 来源 | id（骨架） | 时长 |
| --- | --- | --- |
| 鬼市传话 | `gesture_rumor_fret/sweep/eager/hush/point/shrug/waveoff_robed` | 3.5 / 2.6 / 2.4 / 3.2 / 2.4 / 2.0 / 2.0 s |
| 鬼市货郎 | `gesture_peddler_pack/thumb/lean/tut_robed` | 2.0 / 1.6 / 3.0 / 1.8 s |
| 村钟传话（守墓人线、孤星线） | `gesture_rumor_grave_greet/grave_told/fate_greet/fate_told_robed` | 2.4 / 3.8 / 2.6 / 4.1 s |
| 周前辈 | `gesture_grave_friend_residue`（玩家） | 4.0 s |
| 盲眼算命人 | `gesture_fate_teller_stitch_robed` | 4.2 s |
| 给卷（村民） | `gesture_escort_patron/escort_guard/ring_patron/ring_patron_stone/bequest_disciple/frantic_fellow_scroll_robed` | 3.1 / 3.5 / 3.6 / 3.7 / 4.1 / 3.9 s |
| 给卷（人物卡） | `gesture_guan_bosheng/jiang_zhaoyan/ye_tingjiang/fei_tingchao_scroll`（玩家） | 4.7 / 3.3 / 4.3 / 4.9 s |
| 给卷（穿专属皮肤的镖头、镖师、两发赏人、同门） | `gesture_escort_patron/escort_guard/ring_patron/ring_patron_stone/frantic_fellow_scroll`（玩家） | 3.1 / 3.5 / 3.6 / 3.7 / 3.9 s；村民版留给没打 `skeleton.player` 的场合 |

全部 `mask: full`、优先级 6、`hand: main`、`fpv: false`。循环 `loop: true`，其余 `hold_on_last_frame`。手势末尾 0.3 s 停稳在垂手站首帧上。

## 2. 制作

- 生成：MotionBricks 仓的 `scripts/author_npc_calm_pa.py`（设计在 `npc_calm.py`、`npc_market_gestures.py`、`npc_origin_gestures.py`、`npc_scroll_gestures.py`），按骨架逐帧反解，进出段由 `npc_idle.transition` 按骨插值（躯干先蓄力，臂按上臂 → 前臂 → 手错峰）。
- 收进 PA：`scripts/import_npc_calm_pa.py --pa <PA 树>`，按 id 替换或追加索引条目，打印要接进 `AnimationSetContractTest` 的 id。
- mp4：`scripts/render_npc_clip_mp4.py`（三机位，常速两遍、0.5 倍慢放一遍）。

## 3. 门禁口径与做法

- 站姿循环归入 `CALM_LOOP_IDS`，按站立口径查地面、支撑脚滑动和重心。
- 单脚着地的那几帧，重心要压到支撑脚 ±2 px 内。迈步、碾脚之前，先把胯送到支撑脚上方。
- 一次性段（进出段和手势）要求峰值错开。躯干几乎不动的站姿（背手、扶腰带）把头多转几度，过了 `TORSO_STILL`，躯干才有蓄力。
- `hold_on_last_frame` 的段最后 10% 要停稳，所以手势末尾都留了 0.3 s。
- 村民头比玩家大（8×10×8），手凑到额前、衣襟时要离头块远一点。袍子鼓，腰块厚 6 px，前臂拢在腹前时要再往前让 1.6 px。
