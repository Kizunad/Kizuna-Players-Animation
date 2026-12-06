# golem_guard_lower：傀儡收架

> 状态：2026-12-05 返工规格。替换 [guard_arms_lower](guard_arms_lower.md)（和 guard_weapon_lower），由 PA-Mobs 按实体类型换。播放者：铁傀儡；铜傀儡播 [golem_copper_guard_lower](golem_copper.md)。

## 和别的剪辑不同在哪

类人放下是两手从脸前收回到架势拳位。傀儡没有架势，放下就是**吐一口气、靠自重垂下去**：架子先往前一松、前臂往外一张（拳离开脸），拳先放开往下翻，前臂伸直，上臂跟着落下，两臂垂到身侧往后荡一下；胯升回、胸挺起、头抬起，挺过一点再落回零。

## 1. 索引条目

```json
{
  "id": "golem_guard_lower",
  "file": "animations/golem_guard_lower.animation.json",
  "mask": "full", "priority": 16, "blend_in": 0.05, "blend_out": 0.05,
  "hand": "main", "fpv": false,
  "phases": [{"id": "release", "start": 0.0, "end": 0.3,
              "chain": ["r_hand", "r_forearm", "r_upper_arm"]}]
}
```

- 剪辑 0.60 s，`loop: false`。首帧是[硬挡](golem_guard.md)基准，末帧零姿态（傀儡原版站姿）。
- 阶段链从拳排到上臂：收架从拳先松开起。身子那口气（先含后挺）不在链上。

## 2. 时间轴

| 段 | 时间 (s) | 做什么 |
| --- | --- | --- |
| 一松 | 0.00–0.16 | 上臂往上一送 6°、前臂往外张 4°、腕往里扣再翻；胸、腰往前一含 4°，胸、腰反向拧 3.5°（吐气） |
| 落 | 0.06–0.42 | 拳先回零、前臂伸直、上臂最后落；右先左后 2 帧；拳松开；胯升回，胯、腰、胸依次回正，头抬起 |
| 荡 | 0.30–0.60 | 上臂往后荡 5°、腕甩 5° 回零；腰挺过 9°、胸挺过 11° 再落回 |
