# 残页、新箱子、水宫、后堂、埋匣 48 段

作者脚本：MotionBricks-Intergrate-Test/scripts/ 下的 pages1、chest1、chest2、water1、back1、bury1 各自的 `_actions.py`，
import_pp_b_pa.py 接进 `models/player_skeleton_classic/treasure.bbmodel`。只做玩家骨架，没有 `_robed`。
没写单位的关键时刻是秒；1 刻 = 0.05 秒。

| 剪辑 | 中文名 | 时长 | 播法 | 关键时刻 | 失衡窗口 |
|---|---|---|---|---|---|
| `idle_river_elder` | 老人背手看水 | 4.40 s | 循环 | — | — |
| `river_stomp_ring` | 顿足生澜 | 1.50 s | 一次 | 右脚落 0.75 | [[0.66, 0.74], [1.18, 1.37]] |
| `river_push_wave` | 推浪送舟 | 1.90 s | 一次 | 右脚推到 1.00 | — |
| `river_elder_part` | 老人那一脚 | 3.00 s | 停末帧 | 脚尖点到 1.60，脚掌放平 2.02；首末都接 `idle_river_elder` | — |
| `player_hungry_box_feed` | 喂饿匣·循环 | 2.00 s | 循环 | — | — |
| `player_wax_case_press` | 按冷蜡函·循环 | 2.50 s | 循环 | — | — |
| `player_qi_path_hold` | 接气路·蹲着琢磨 | 3.00 s | 循环 | — | — |
| `player_wax_case_carry` | 抱函走（上身） | 1.20 s | 循环 | — | — |
| `player_hungry_box_feed_enter` | 喂饿匣·起手 | 0.80 s | 停末帧 | 掌贴上兽额 0.71 | — |
| `player_hungry_box_feed_exit` | 喂饿匣·停手 | 0.80 s | 一次 | — | — |
| `player_hungry_box_feed_full` | 喂饿匣·喂饱打嗝 | 2.00 s | 一次 | 打嗝 0.30 | — |
| `player_wax_case_press_enter` | 按冷蜡函·起手 | 0.80 s | 停末帧 | 两掌贴上 0.71 | [[0.1, 0.22], [0.33, 0.47]] |
| `player_wax_case_press_exit` | 按冷蜡函·停手 | 0.70 s | 一次 | — | [[0.2, 0.32], [0.43, 0.54]] |
| `player_wax_case_press_done` | 按冷蜡函·蜡化开 | 1.80 s | 一次 | 盖子松开 0.20 | [[0.48, 0.62], [0.78, 0.92]] |
| `player_qi_path_enter` | 接气路·起手 | 1.00 s | 停末帧 | 左掌按进掌印 0.82 | [[0.11, 0.25], [0.35, 0.52]] |
| `player_qi_path_turn` | 接气路·转一片 | 0.60 s | 停末帧 | 铜片到位 0.34；首末帧都等于 hold 的首帧 | — |
| `player_qi_path_exit` | 接气路·收手 | 1.20 s | 一次 | — | [[0.3, 0.5], [0.6, 0.75]] |
| `player_wax_case_lift` | 抱起冷蜡函 | 1.90 s | 停末帧 | 离地 1.12 | [[0.15, 0.3], [0.4, 0.57], [1.3, 1.42], [1.55, 1.7]] |
| `player_wax_case_set_down` | 放下冷蜡函 | 1.60 s | 一次 | 落地 0.74 | [[0.18, 0.3], [0.4, 0.52], [0.96, 1.09], [1.2, 1.34]] |
| `player_qi_gourd_set_down` | 放葫芦拔塞 | 1.80 s | 一次 | 着地离手 0.80，塞子弹开 1.12 | [[0.11, 0.24], [0.35, 0.45], [1.36, 1.69]] |
| `player_qi_gourd_cork` | 塞塞子听响 | 2.00 s | 一次 | 塞进 0.76，拧到 0.92，离地 1.26 | [[0.11, 0.25], [0.35, 0.49], [1.3, 1.44], [1.53, 1.65]] |
| `player_qi_gourd_pour` | 倒葫芦·循环 | 2.00 s | 循环 | 三股在第 7、19、33 刻 | — |
| `player_hungry_box_pry` | 撬饿匣·循环 | 1.50 s | 循环 | 别到底第 12、16 刻 | — |
| `player_hungry_box_carry` | 提着饿匣走 | 1.40 s | 循环 | — | — |
| `player_qi_gourd_pour_enter` | 倒葫芦·起手 | 1.00 s | 停末帧 | 塞子挑开第 9 刻，口对准第 18 刻 | [[0.13, 0.29], [0.45, 0.55]] |
| `player_qi_gourd_pour_exit` | 倒葫芦·收手 | 0.90 s | 一次 | 塞子拍回第 10 刻 | [[0.23, 0.37], [0.51, 0.65]] |
| `player_hungry_box_pry_enter` | 撬饿匣·起手 | 1.00 s | 停末帧 | 刃塞进牙缝第 10 刻 | — |
| `player_hungry_box_pry_give` | 撬开挨咬 | 1.70 s | 一次 | 第 1 刻咬住左手，第 4 刻带到最里，第 14 刻落稳 | — |
| `player_hungry_box_lift` | 提起饿匣 | 2.20 s | 停末帧 | 攥住角第 13 刻，离地第 26 刻 | [[0.51, 0.55], [1.5, 1.57]] |
| `player_hungry_box_set_down` | 放下饿匣 | 1.80 s | 一次 | 一边脚着地第 15 刻，落实第 18 刻，撒手第 20 刻 | [[0.53, 0.59], [1.15, 1.2]] |
| `gesture_backroom_wait` | 跪着等人看 | 3.60 s | 循环 | — | — |
| `gesture_backroom_shutter` | 上门板 | 4.40 s | 停末帧 | 抄起 0.72，落槽 1.70，捶 2.20、2.52 | [[1.18, 1.54], [3.45, 3.59], [3.73, 3.87]] |
| `gesture_backroom_drag_case` | 拖出长匣 | 4.20 s | 停末帧 | 抓住 1.02，拖出 1.36、2.06 | — |
| `gesture_backroom_open_case` | 开匣让你看 | 4.60 s | 停末帧 | 盖翻开 1.30，布揭开 2.15，请看 2.90 | — |
| `player_cache_hold` | 托着匣 | 3.00 s | 循环 | — | — |
| `player_cache_bury` | 埋匣 | 5.60 s | 一次 | 匣放进坑 2.78，土按实 4.36 | — |
| `player_cache_unearth` | 起土 | 4.80 s | 停末帧 | 离坑 2.30 | — |
| `gesture_cache_recite` | 守匣人念字 | 7.30 s | 一次 | 掏出 1.12，开念 2.92，念完 4.95，抬头 5.30 | — |
| `player_casket_hold` | 搂着石匣 | 3.20 s | 循环 | — | — |
| `player_casket_walk` | 抱匣走 | 1.60 s | 循环 | 按水平距离推进度，一圈 0.6 格 | — |
| `player_casket_wade` | 抱匣水底走 | 2.60 s | 循环 | 按水平距离推进度，一圈 0.8 格 | — |
| `player_sluice_turn` | 拧闸·循环 | 3.20 s | 循环 | 两把：0.95、2.35 | — |
| `player_wade_walk` | 涉水 | 1.80 s | 循环 | 按水平距离推进度，一圈 0.85 格 | — |
| `player_casket_lift` | 抱起石匣 | 3.00 s | 停末帧 | 离地 1.50 | [[0.16, 0.52], [2.18, 2.27], [2.5, 2.62]] |
| `player_casket_set` | 放下石匣 | 2.20 s | 一次 | 落地 0.80 | [[0.21, 0.32], [0.45, 0.57], [1.66, 1.77], [1.88, 2.0]] |
| `player_sluice_turn_enter` | 拧闸·起手 | 1.10 s | 停末帧 | — | [[0.15, 0.3], [0.45, 0.59]] |
| `player_sluice_turn_exit` | 拧闸·拧到底 | 1.40 s | 一次 | 卡死 0.24 | [[0.5, 0.67], [0.85, 1.0]] |
| `player_pack_throw_off` | 扔包 | 1.60 s | 一次 | 脱手 1.12 | [[0.9, 1.02], [1.3, 1.42]] |

## 怎么接
- 起手、抱起停在末帧，循环起来时要把它停掉：循环画在不循环的下面，不停就一直定在起手那一帧。按住右键时自动放的 `use_item` 也要压掉。
- 按气力改快慢时，同一套起手、循环、收手用同一倍数。
- `player_wax_case_carry`、`player_hungry_box_carry`、`player_cache_hold` 只管上身，下身让给走路；`player_casket_walk`、`player_casket_wade`、`player_wade_walk` 是全身，由宿主按水平距离推进度。
- 站位：饿匣、冷蜡函、接气路都是人离箱子中心 0.75 格、正对箱子；闸轮竖着正对人，轴心高 1 格、在身前 0.55 格。

## 抱着的东西挂在哪
挂在胸骨上，跟着胸转。坐标是模型静止时的位置：像素，原点在两脚中间，前方是 −z，人的右侧是 −x，朝向和人一致。

| 剪辑 | 东西 | 底面中心 (x, y, z) |
|---|---|---|
| `player_hungry_box_carry` | 饿匣 | (−2.6, 4.6, −8.2) |
| `player_wax_case_carry` | 冷蜡函 | (0, 15.8, −7.6) |
| `player_casket_hold`、`_walk`、`_wade` | 石匣（宽 11、高 7、深 8） | (0, 14.2, −8.0) |
| `player_cache_hold` | 小木匣（宽 8、高 5、深 6） | (0, 11.6, −8.0) |

## 门禁口径
- 单膝跪地的按触地即支撑查（GROUND_SUPPORT_PREFIXES）：喂、撬、搬饿匣，埋匣、起土，铁匠拖匣、等人、开匣。
- 脚不挪的循环按站姿查（IDLE_LOOP_IDS）：老人看水、按函、接气路、搂石匣、拧闸。抱匣走、水底走、涉水按步态查（GAIT_IDS）。
- 顿足生澜、推浪送舟各登记一段发力窗口（IMPACT_WINDOW_IDS）。
- 失衡窗口只开在单脚站、迈步、收脚那几下。
- 撬饿匣三段按握斧查兵器穿身。
