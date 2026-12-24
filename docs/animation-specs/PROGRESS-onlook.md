# 比武围观

需求单 handoff/i5-c4-c8-work/arena/CLIPS-TASK.md（opus-arena，G-035），收在 `onlook.bbmodel`。制作：MotionBricks `scripts/arena_actions.py`（关键姿势，手按落点反解）→ `author_story012_pa.py --set arena` → `import_story012_pa.py --set arena`。

- 每段两份：不带后缀的给穿专属皮肤的人（玩家骨架），`_robed` 给没换皮肤的村民。村民躯干厚，抱胸、托肘这类贴身的手另让了位。
- 首末帧都是垂手站 `calm_hands_down`；两段活计用 `_enter`、`_exit` 进出。一次性的末帧保持，宿主按时长收。
- 都原地演，没有根位移；`gesture_onlook_shield` 的退步由走路做。

| 剪辑 | 中文名 | 时长 | 关键时刻 |
|---|---|---|---|
| `idle_onlook_crane_enter` / `idle_onlook_crane` / `_exit` | 踮脚张望 | 0.8 s / 循环 6.4 s（128 刻）/ 0.7 s | 2.7 s 脚跟落下歇一口气，3.6 s 又踮起来 |
| `idle_onlook_tense_enter` / `idle_onlook_tense` / `_exit` | 攥拳较劲 | 0.7 s / 循环 5.6 s（112 刻）/ 0.7 s | 往右拧、往左拧、憋住下沉、松一口气 |
| `gesture_onlook_clap` | 拍掌叫好 | 2.4 s（48 刻） | `clap` 0.56、0.82、1.06、1.28、1.50 s |
| `gesture_onlook_hail` | 举臂喊好 | 2.2 s（44 刻） | 右拳举过头顶，左手叉腰 |
| `gesture_onlook_approve` | 捻须点头 | 3.0 s（60 刻） | 右手到下巴捋一把，点两下头 |
| `gesture_onlook_flinch` | 缩脖别脸 | 2.2 s（44 刻） | 脸别向左，右小臂挡脸，再偷眼看回来 |
| `gesture_onlook_shield` | 张臂护人后仰 | 2.4 s（48 刻） | 两臂张开，左右各瞄一眼 |
| `gesture_onlook_point` | 指着说给旁人听 | 3.0 s（60 刻） | 右手指前方，头转向左边的人 |
| `gesture_onlook_lean` | 侧身凑耳听 | 3.0 s（60 刻） | 往右歪，右手拢耳，听完点头 |
| `gesture_onlook_groan` | 拍腿叹气 | 2.6 s（52 刻） | `clap` 0.62 s 拍在大腿上，左手摆两下 |
| `gesture_onlook_mimic` | 比划方才那一下 | 3.2 s（64 刻） | 右拳拉过头再慢慢送出去，自己先笑，挠后脑勺 |

门禁：玩家版量 classic、slim，`_robed` 带 `--robed models/robed_skeleton.bbmodel`。没有放宽阈值。踮脚张望三段（两种骨架）登记在 `analyze_animation.py` 的 `TIPTOE_IDS`：脚跟抬起时踝必然移动，照踝量会当成滑脚，所以这几段改量鞋尖前沿的 x、z 位移，阈值照旧；别的剪辑不受影响。
