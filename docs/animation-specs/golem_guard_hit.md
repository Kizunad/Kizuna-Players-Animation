# golem_guard_hit：傀儡硬挡挡中

> 状态：2026-12-05 返工规格。替换 [guard_arms_hit](guard_arms_hit.md)（和 guard_weapon_hit），由 PA-Mobs 按实体类型换。播放者：铁傀儡；铜傀儡播 [golem_copper_guard_hit](golem_copper.md)。
> 来源：orch 12-04 22:59「架子被砸得下沉再顶回去，看得出力从臂传到脚」。

## 和别的剪辑不同在哪

类人挡中是两臂被砸得往脸上一贴、退半步卸力。傀儡太沉，**脚不挪**，劲一节一节往下传：拳先被砸回、前臂往下一压，上臂跟着被按低，胸往后一仰、往右拧，胯最后被压得往下往后一坐（膝深屈）。然后反过来从脚往上顶回：胯先起、胸再往前压，上臂抬回、前臂立回，顶过一点再落回基准。

## 1. 索引条目

```json
{
  "id": "golem_guard_hit",
  "file": "animations/golem_guard_hit.animation.json",
  "mask": "full", "priority": 16, "blend_in": 0.03, "blend_out": 0.05,
  "hand": "main", "fpv": false, "reaction": "hit",
  "phases": [{"id": "impact", "start": 0.0, "end": 0.1,
              "chain": ["r_hand", "r_forearm", "r_upper_arm", "chest", "waist"]}]
}
```

- 剪辑 0.45 s，`loop: false`。首帧、末帧都是[硬挡](golem_guard.md)基准。
- 阶段链从拳排到腰：受击的劲从远端传进身子，和出招的近端到远端反过来。

## 2. 时间轴

| 段 | 时间 (s) | 做什么 |
| --- | --- | --- |
| 吃劲 | 0.00–0.30 | 拳被砸回 8°（0 帧）→ 前臂往下压 14°（0 帧）→ 上臂按低 12°、外张 5°（1 帧）→ 胸后仰 7°、右拧 4°，腰后仰 7°、拧 3.5°（2 帧）→ 头仰 5°、胯往下 0.7 px、往后 0.45 px（3 帧）；左臂晚 1 帧、轻四分之一 |
| 顶回 | 0.22–0.45 | 胯先起 0.15 px、往前 0.1 px（12-06 架子往中线收、更靠前，原 0.25 px 时重心出脚尖）；腰、胸往前压 2.5°、4°；上臂抬回过头 5°、前臂立回 3°；再落回基准 |

## 3. 衔接

叠在 [golem_guard](golem_guard.md) 上；再挡中一次就重播。
