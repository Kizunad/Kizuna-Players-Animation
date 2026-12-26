# 战斗架势变体·刀剑重兵短兵盾

2026-12-26。15 种架势，每种 `_enter`（0.5 秒）、`_idle`（2.4–4.0 秒循环）、`_exit`（0.5 秒），共 45 段，在 `stance_blade.bbmodel`。
全组的分层、走跑怎么叠、命名见规格 `handoff/i5-c4-c8-work/combat-stance/SPEC.md`。单手剑的中平、高举两种在牵头窗口那一组。

| 类别 | 变体 | 样子 |
| --- | --- | --- |
| 单手剑 | `stance_sword_back` | 反握，剑贴在右臂后，左手剑指在前，站得高 |
| | `stance_sword_low` | 右臂垂在身侧，剑斜指右前下，左手背后 |
| 单手刀 | `stance_saber_high` | 刀举过头、刀身往后上，左掌前推，弓步 |
| | `stance_saber_drag` | 身子右拧前压，刀拖在身后 |
| | `stance_saber_cross` | 正身马步，刀横在胸前，左掌抵刀背 |
| 双手重兵 | `stance_heavy_shoulder` | 单手把锤扛在右肩，左手垂在胯边 |
| | `stance_heavy_planted` | 锤头拄在两脚之间，两手叠在柄上 |
| | `stance_heavy_overhead` | 两手把锤举过头，锤头往右后 |
| 双持短兵 | `stance_dual_stagger` | 左手在前、右手在后 |
| | `stance_dual_cross` | 两刃在胸前交叉 |
| | `stance_dual_wide` | 两臂张开，前倾 |
| 匕首 | `stance_dagger_forward` | 正握前探，左掌护喉 |
| | `stance_dagger_reverse` | 反握，刃贴前臂横在颈前 |
| 盾配单手兵 | `stance_shield_front` | 盾挡在身前，刀举在肩后 |
| | `stance_shield_open` | 盾开在左侧，刀往前指 |

## 门禁登记

- `WEAPON_PREFIXES`：sword、saber、shield 三类按 `sword`，heavy 按 `mace`，dual、dagger 按 `dagger`（照最长的护手双刀量）。
- `OFFHAND_PREFIXES`（新）：两只手都拿东西的，另一只手里那件由同一道门一起量；dual 是 `dagger`，shield 是 `shield`（圆板，按盾面取点）。
- `STANCE_VARIANT_LOOP_IDS`、`UNBALANCED_WINDOW_PREFIXES` 各加了自己的名字。

45 段粗臂、细臂共 90 段次，`scripts/analyze_animation.py` 全部通过。

## 接线时留意

- 反握两种（`sword_back`、`dagger_reverse`）靠索引 `item_rotation` 让兵器在手里调头。走跑时上身层取这一段的 `_idle`，`item_rotation` 也要跟着取，不然兵器会翻回正握。
- `heavy_planted` 按锤子的长度摆。柄比它长的兵器，头会扎进地里几像素，要按物品长度抬手，或者不给它用这一种。
- 门禁里 sword 形比铁匠仓的长剑短：长剑、长刀的刃尖和柄尾没有全量到。
