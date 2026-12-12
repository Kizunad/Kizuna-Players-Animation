# 鬼市四个摊主的专属动作：总览

更新：2026-12-05（第三轮：四段待机进/出段改锚至平和垂手站 `calm_hands_down`）。

四个摊主在游戏里均穿专属皮肤（`StorySkins`），PA 对穿皮肤的生物使用玩家骨架，因此本批只做玩家骨架轨道（粗臂制作、细臂共用），不做 `_robed` 版。

轴向与面板值约定见[共用约定](conventions.md)。文中「右手」指 `r_*` 骨。坐标单位是像素，脚底为原点，前方为 −Z，角色右侧为 −X。

## 1. 一览

| 规格 | 段 | 角色与手持物 | 类型与时长 | 首帧 | 末帧 | 状态 |
| --- | --- | --- | --- | --- | --- | --- |
| [idle_lamp_tend](idle_lamp_tend.md) | 提灯照货（进 / 循环 / 出） | 灯下售货人（主手提灯） | 进 0.85 s / 循环 12.0 s / 出 0.85 s | `calm_hands_down` 首帧 / 提灯基准 | 提灯基准 / `calm_hands_down` 首帧 | 已验收 |
| [gesture_sleeve_pinch](gesture_sleeve_pinch.md) | 袖里捏指 | 灯下售货人（主手提灯） | 一次性 1.80 s | 提灯基准 | 提灯基准 | 已验收 |
| [idle_read_ground](idle_read_ground.md) | 席地看书（进 / 循环 / 出） | 鬼市书贩（主手书） | 进 1.25 s / 循环 12.0 s / 出 1.10 s | `calm_hands_down` 首帧 / 盘腿看书基准 | 盘腿看书基准 / `calm_hands_down` 首帧 | 已验收 |
| [gesture_spine_tap](gesture_spine_tap.md) | 书脊敲布 | 鬼市书贩（主手书） | 一次性 1.20 s | 盘腿看书基准 | 盘腿看书基准 | 已验收 |
| [idle_weigh_herbs](idle_weigh_herbs.md) | 称药（进 / 循环 / 出） | 鬼市药婆（空手） | 进 0.85 s / 循环 12.0 s / 出 0.85 s | `calm_hands_down` 首帧 / 称药基准 | 称药基准 / `calm_hands_down` 首帧 | 已验收 |
| [gesture_sigh_count](gesture_sigh_count.md) | 叹气算账 | 鬼市药婆（空手） | 一次性 2.00 s | 称药基准 | 称药基准 | 已验收 |
| [idle_seal_pouch](idle_seal_pouch.md) | 摸封银袋（进 / 循环 / 出） | 封银收货人（副手束口袋） | 进 0.85 s / 循环 12.0 s / 出 0.85 s | `calm_hands_down` 首帧 / 封银袋基准 | 封银袋基准 / `calm_hands_down` 首帧 | 已验收 |
| [gesture_condition](gesture_condition.md) | 讲条件 | 封银收货人（副手束口袋） | 一次性 1.60 s | 封银袋基准 | 封银袋基准 | 已验收 |

## 2. 共用基准与衔接

- **平和垂手站锚点（第三轮改锚）**：非战斗 NPC 不摆拳架。四段待机的进入段首帧、退出段末帧均逐骨等于平和垂手站 `calm_hands_down` 首帧（`CALM_HIP = 11.9 px`，双脚近并排，左脚在前 `z = −0.5`、右脚在后 `z = 0.3`，双臂按关节角直接写，肘微屈 10° 自然下垂，不经共用反解）。
- **闲时姿态与一次性手势衔接**：
  - 闲时进入段末帧 = 循环首帧（`hold_on_last_frame`），退出段首帧 = 循环首帧，末帧 = `calm_hands_down` 首帧（`hold_on_last_frame`）。
  - 一次性交谈手势（`gesture_*`）的首帧与末帧都落在对应摊主闲时循环的基准姿势（循环 0 s），首尾速度为零，宿主可在循环任意时刻按 `blend_in` 淡入手势，播完淡回闲时循环不穿模。
- **呼吸**：周期 4.0 s（吸 1.7 s、呼 2.3 s），呼长于吸，随 12 s 循环整三圈。

## 3. 层级、索引与分组

- **分组**：`gesture_` 已加入 `scripts/bbmodel_store.py` 的 `npc_poses` 行，与 `campfire_`、`idle_` 同收进 `models/player_skeleton_classic/npc_poses.bbmodel`，[资产契约](../asset-contract.md)同步更新。
- **索引**：
  - `mask`: `full`、`fpv`: `false`、`hand`: `main`。
  - 闲时动作 `priority`: **6**（进入 `blend_in: 0.15/0.20, blend_out: 0.12/0.20`；循环 `blend_in: 0.20, blend_out: 0.12`；退出 `blend_in: 0.10/0.12, blend_out: 0.15/0.25`）。
  - 交谈手势 `priority`: **8**（高于闲时循环 6，低于战斗格挡 15 起；`blend_in: 0.15, blend_out: 0.20`，`loop: false`）。

## 4. 门禁与制作方法

- **制作**：MotionBricks 试验仓 `ghost_keeper_actions.py` 与 `author_ghost_keeper_actions_pa.py`（复用 `npc_rig.py`、`npc_clips.py`、`npc_idle.py`、`npc_keyed.py`、`npc_calm.py` 与 `mmm_v6_soma_fp32.onnx`）。
  - 站立系待机进/出段按关节角直接插值并套用 `npc_calm.stagger`（近端先动、远端后到），分左/右两步换脚避免左脚滑动，再叠入 MotionBricks SOMA 腰胸头微动（10% 权重）后重解双腿。
  - 站立与坐姿循环纳入 `analyze_animation.py` 的 `STANDING_LOOP_IDS`；坐地看书与敲布纳入 `GROUND_SUPPORT_PREFIXES`；持物段纳入 `GRIP_IDS`。
- **切入矩阵**：`check_ghost_keeper_entry_matrix.py` 查全部 12 组切入（4 组 `calm_hands_down -> *_enter`、4 组 `idle_* -> *_exit`、4 组 `idle_* -> gesture_*`），每 0.25 s 采样（每组 48 档 × 粗细臂），全部 `pass=true`（最低点 ≥ −0.21 px，手臂穿模 `0.0 px`）。
