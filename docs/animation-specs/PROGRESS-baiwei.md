# 白苇馆拜师

需求单 handoff/i5-c4-c8-work/SECT-BAIWEI-DESIGN.md 第六节（opus-sect，0.1.2），收在 `baiwei.bbmodel`。制作：MotionBricks `scripts/baiwei_actions.py`、`baiwei2_actions.py`（关键姿势，手按落点、掌心朝向、指尖朝向反解）→ `author_story012_pa.py --set baiwei`（第二批 `baiwei2`；逐帧解腿，SOMA 补腰、胸、头的微动）→ `import_story012_pa.py --set baiwei`。

- 关泊声、执事穿专属皮肤，按玩家骨架演，所以只有玩家版，没有 `_robed`。宿主打 `kizuna_players_animation_mobs.gesture.guan_<名>`、`…idle.guan_watch` 标签触发，末帧保持。
- 递帖、拜师礼、上香是玩家自己做的，走 `PlayerAnimationAction.PUPIL_PRESENT_CARD`、`PUPIL_BOW_MASTER`、`PUPIL_OFFER_INCENSE`，播完就停。
- 首末帧都是垂手站 `calm_hands_down` 首帧；只有点头称是从看练剑的负手站起，末帧回到垂手站，所以它自己就把看练剑收了尾，不用再播 `idle_guan_watch_exit`。
- 拿着的东西由宿主放在主手，按下表的时刻放上、拿走。

| 剪辑 | 中文名 | 时长 | 关键时刻 |
|---|---|---|---|
| `gesture_guan_accept_card` | 收帖 | 3.5 s（70 刻） | `grab` 0.60 s（第 12 刻）帖进手，1.28 s 到 1.98 s 展开看，`release` 2.70 s（第 54 刻）进袖，3.18 s 点头 |
| `gesture_guan_decline_card` | 不收帖 | 2.0 s（40 刻） | 0.74 s 右掌虚按到位，0.84 s 到 1.34 s 摇头 |
| `idle_guan_watch_enter` / `idle_guan_watch` / `_exit` | 看练剑 | 0.8 s / 循环 4.0 s（80 刻）/ 0.7 s | 左脚 0.48 s 落地；循环里眼睛从右上跟到左下再跟到前方，1.9 s 重心换到左脚 |
| `gesture_guan_approve` | 点头称是 | 1.5 s（30 刻） | 0.54 s 左脚收回，0.92 s 点到最低 |
| `pupil_present_card` | 递拜帖 | 2.0 s（40 刻） | 0.72 s 左脚上半步，1.12 s 躬身递到，`release` 1.34 s（第 27 刻）松手，1.88 s 收脚 |
| `pupil_bow_master` | 行拜师礼 | 3.5 s（70 刻） | 0.40 s 到 0.76 s 整衣，1.60 s 左膝落地，1.66 s 抱拳举到眉前，2.14 s 到 2.32 s 拜到底，3.12 s 收脚站起 |
| `gesture_guan_correct_wrist` | 点拨手腕 | 2.25 s（45 刻） | 左脚 0.60 s 上、1.90 s 收；0.90 s 左手两指点到右腕，1.28 s 右腕翻过来停住 |
| `gesture_guan_correct_stance` | 点拨步子 | 2.25 s（45 刻） | 右脚 0.70 s 挪出去，1.02 s、1.34 s 脚尖各点一下，1.84 s 收；右手 0.70 s 起指着地上 |
| `gesture_guan_receive_blade` | 接剑 | 1.25 s（25 刻） | `hit` 0.45 s 两指贴上剑脊，0.68 s 带到右外侧 |
| `gesture_guan_slow_palm` | 慢推一掌 | 1.75 s（35 刻） | 左脚 0.56 s 上、1.54 s 收；`hit` 1.05 s 掌到胸口的高度 |
| `gesture_guan_give_copy` | 给抄本 | 3.0 s（60 刻） | `equip` 0.80 s（第 16 刻）册子出怀，拿在右手；1.00 s（第 20 刻）换到左手；`release` 2.45 s（第 49 刻）左手递出松手 |
| `gesture_guan_hang_plate` | 挂名牌 | 3.5 s（70 刻） | 左脚 0.66 s 上、2.32 s 收；`release` 1.30 s（第 26 刻）牌挂上钉，离地约 1.95 格 |
| `gesture_guan_farewell_pupil` | 送客 | 2.5 s（50 刻） | 右脚 0.66 s 撤、2.36 s 收；0.92 s 手引到位，1.54 s 低头道别 |
| `gesture_steward_address` | 执事问话 | 2.5 s（50 刻） | 先抱拳欠身，再两手一摊等回话 |
| `gesture_steward_note` | 执事记账 | 2.25 s（45 刻） | 册子在左手、笔在右手，全程拿着 |
| `gesture_steward_doubt` | 执事不信 | 2.25 s（45 刻） | 册子在左手，`clap` 0.80 s 合上 |
| `pupil_offer_incense` | 弟子上香 | 5.0 s（100 刻） | 1.32 s 到 1.70 s 举香过额，2.30 s 到 2.52 s 躬身，左脚 3.30 s 上、4.34 s 收，`release` 3.72 s（第 74 刻）插稳松手 |

门禁走默认判据，没有加窗口，也没有放宽阈值；`idle_guan_watch` 登记在 `IDLE_LOOP_IDS`，循环段也查脚底和重心。

给抄本的册子到左手以后要平放在掌上，右手才抹得到封面：物品的 `thirdperson_lefthand` 写 rotation `[0, -90, 0]`、translation `[-2.6, 0, 0]`、scale `0.55`。用原版缺省摆法，册子会竖在掌外。

上香的香细长，右手竖着握；松手那一刻手在身前约 13 像素、离地约 14 像素（模型像素，16 像素一格），香炉口照这个位置摆。
