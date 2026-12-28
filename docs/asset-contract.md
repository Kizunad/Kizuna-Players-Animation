# 玩家模型与动画接口

本文件是模组与动画侧的对接契约。目标环境为 Fabric 26.2 / Java 25；以用户提供的 25 关节方案为基础，补齐实际文件格式。模型、正式动画与校准资源由动画侧制作。接口变动先修改本文。

## 资源位置

命名空间统一为 `kizuna_players_animation`，资源由本模组或普通资源包提供：

| 路径（相对 `assets/kizuna_players_animation/`） | 内容 |
| --- | --- |
| `geo/player_skeleton.geo.json` | Bedrock 1.12.0 几何，包含 `geometry.player.classic` 和 `geometry.player.slim` 两个条目 |
| `animations/<动作名>.animation.json` | Bedrock 1.8.0 动画；键为 `animation.kizuna_players_animation.player.<id>` |
| `player_anim_index.json` | `{"animations": [...]}`，每条列出下表字段 |

`.bbmodel` 源文件放在 `models/`，运行时只读导出的 JSON。模型与动画未交付时不打包占位模型；资源缺失会提示日志并保留原版玩家渲染。资源热重载后清空旧播放状态，避免旧骨架与新资源混用。

### classic 模型按组分成几个文件

classic 的动画不放在一个 `.bbmodel` 里，按模组分在 `models/player_skeleton_classic/` 下（2026-11-17 起）。原因：全部放一个文件到 164 段时有 122 MB，GitHub 拒收超过 100 MB 的文件。

| 文件 | 放哪些动画（按动画 id 的前缀定） |
|---|---|
| `base.bbmodel` | 下面都对不上的：行走、跑、吐纳、原版动作、校准 |
| `combat.bbmodel` | `stance_`、`dodge_`、`block_one_hand`、`block_two_hand`、`guard_arms`、`guard_weapon`、`technique_`、`status_` |
| `door_breaker.bbmodel` | `door_breaker_` |
| `peddler.bbmodel` | `peddler_` |
| `wayfarer.bbmodel` | `wayfarer_` |
| `evoker.bbmodel` | `evoker_` |
| `witch.bbmodel` | `witch_` |
| `herb_knife.bbmodel` | `herb_knife_` |
| `villager.bbmodel` | `villager_` |
| `piglin_sword.bbmodel` | `piglin_sword_` |
| `yunxi.bbmodel` | `yunxi_` |
| `fame_visitors.bbmodel` | `idle_fame_`、`gesture_fame_`（剧情名声访客：挑战者、赏金客、慕名行商、苦主的活计和手势，只出玩家骨架版；`GROUPS` 里排在 `npc_poses` 前，不然 `idle_fame_` 归那一组） |
| `baiwei.bbmodel` | `idle_guan_watch`、`gesture_guan_`（`gesture_guan_bosheng_` 除外）、`gesture_steward_`、`pupil_`（白苇馆拜师，只出玩家骨架版；`GROUPS` 里排在 `npc_poses`、`npc_gestures` 前） |
| `onlook.bbmodel` | `idle_onlook_`、`gesture_onlook_`（比武围观的人，玩家版和 `_robed`；`GROUPS` 里排在 `npc_poses`、`npc_gestures` 前） |
| `chenke.bbmodel` | `idle_chenke_`、`gesture_chenke_`（守墓人线的剑客陈恪：向碑行礼、约练成再来等专属手势，只出玩家骨架版、右手握剑；`GROUPS` 里排在 `npc_poses` 前，不然 `idle_chenke_` 归那一组） |
| `npc_poses.bbmodel` | `campfire_`、`idle_`、`gesture_meiwang_`、`gesture_seer_`、`gesture_sleeve_pinch`、`gesture_spine_tap`、`gesture_sigh_count`、`gesture_condition`（NPC 日常姿态、烤火与昧妄、盲眼算命人、子夜鬼市四个摊主的专属手势，玩家版和村民骨架版 `_robed` 都在这里） |
| `restraint.bbmodel` | `restraint_`（囚禁附属：被铐、挣扎、被拴、上铐；关键帧由 `scripts/author_restraint_pa.py` 生成，见[囚禁动作](animation-specs/PROGRESS-restraint.md)） |
| `taiji.bbmodel` | `taiji_` |
| `npc_calm.bbmodel` | `calm_`（生人平和待机：垂手站锚点、五种站姿的进入/循环/退出、进出打斗的抬拳放拳；玩家版和 `_robed`） |
| `npc_gestures.bbmodel` | `gesture_talk_`、`gesture_rumor_`、`gesture_peddler_`、`gesture_grave_friend_`、`gesture_fate_teller_`、`gesture_escort_`、`gesture_ring_patron_`、`gesture_bequest_`、`gesture_frantic_fellow_`、`gesture_guan_bosheng_`、`gesture_jiang_zhaoyan_`、`gesture_ye_tingjiang_`（生人说话、传话、给卷的一次性手势；每个角色自己的剪辑） |
| `whispers.bbmodel` | `gesture_whisper_`（两个路人凑近窃窃私语：夸、闲话、惧怕三组的说和听，偷看玩家两段，散开两段；玩家版和 `_robed`，见[窃窃私语](animation-specs/PROGRESS-whispers.md)） |
| `social.bbmodel` | `gesture_social_`（没名没姓的 NPC 公共「交谈」手势：招呼、打量、见兵器一缩、告辞、扭头不理、指路；玩家版和 `_robed`）、`social_`（玩家自己的打招呼、告辞），见[江湖往来](animation-specs/PROGRESS-social.md) |
| `common.bbmodel` | `gesture_common_`（日常公用：放下、拾取、递、接，各处共用；玩家版和 `_robed`），见[日常公用四段](animation-specs/PROGRESS-common.md) |
| `progress_a.bbmodel` | `slip_`、`move_slide_hop`、`move_ledge_hang_one`、`idle_incense_gaze`、`gesture_passer_seeker_`、`gesture_passer_nemesis_`、`player_filch_`、`gesture_treasure_`（往上练第一轮），见[总览](animation-specs/PROGRESS-progress-a.md) |
| `long_reach.bbmodel` | `spear_lunge`、`attack_staff`、`attack_longaxe`（长兵器左键送远，各有 `_near` 和 `_off`；只给玩家播），见[说明](animation-specs/PROGRESS-long-reach.md) |
| `smith.bbmodel` | `idle_smith_`、`gesture_smith_`（铁匠：砧上磨刀、砧上锻打的进出和循环，接过看刃、对光看刃、倒柄递还；玩家版和 `_robed`），见[铁匠](animation-specs/PROGRESS-smith.md) |
| `bounty.bbmodel` | `idle_fugitive_`、`gesture_fugitive_`（逃犯）、`gesture_runner_`（差人）、`player_take_notice`、`player_compare_notice`、`player_present_proof`（玩家揭榜文、举榜比对、交信物）、`idle_outlaw_`、`gesture_outlaw_`（大头目）、`idle_grave_robber_`、`gesture_grave_robber_`（盗墓贼），见[揭榜](animation-specs/PROGRESS-bounty.md) |
| `divine_npc.bbmodel` | `ember_chop`、`ember_sweep`、`ember_spin`、`ember_upcut`（山寨大头目流火四式，各带 `_off`）、`gesture_fort_chief_`（应战、认输）、`ice_sit_`（寒玉洞练功的人三掌）、`gesture_fei_tingchao_lay_sword`、`gesture_fei_tingchao_yield_sword`（费听潮解剑、交剑），只做玩家骨架，见[神兵三个人物](animation-specs/PROGRESS-divine-npc.md) |
| `treasure.bbmodel` | `river_`、`idle_river_`（踏江残页两式、渡口老人）、`player_hungry_box_`、`player_wax_case_`、`player_qi_`（饿匣、冷蜡函、接气路、养气葫芦）、`player_casket_`、`player_sluice_`、`player_wade_`、`player_pack_`（水宫：石匣、拧闸、涉水、扔包）、`gesture_backroom_`（铁匠后堂）、`player_cache_`、`gesture_cache_`（埋匣、起土、念字），只做玩家骨架，见[残页、新箱子、水宫、后堂、埋匣](animation-specs/PROGRESS-treasure.md) |
| `burial.bbmodel` | `player_burial_`（玩家动土的起手、循环、收手，收遗物、立牌）、`gesture_burial_`（亲友作揖道谢、接过遗物、质问），见[埋人立碑](animation-specs/PROGRESS-burial.md) |
| `relic.bbmodel` | `player_thunder_`（玩家拔惊蛰）、`idle_frost_keeper_`、`gesture_frost_keeper_`（守霜信的人），见[镇场之宝](animation-specs/PROGRESS-relic.md) |
| `escort.bbmodel` | 走镖 18 段（管事派镖、托镖人交货、掌柜验封、劫道的、玩家捧箱放箱签名；`gesture_steward_`、`gesture_escort_` 里只收列了全名的），见[走镖](animation-specs/PROGRESS-escort.md) |
| `crossbow.bbmodel` | `hand_crossbow_`（手弩）、`repeating_crossbow_`（十矢连弩）、`hunting_bow_`（猎弓），主手和 `_off` 左右镜像，见[弩和猎弓](animation-specs/PROGRESS-crossbow.md) |
| `lots.bbmodel` | `lots_`（求签：土地庙神龛前上香、摇签筒，玩家专用，见[求签](animation-specs/PROGRESS-lots.md)） |
| `move.bbmodel` | `move_`（移动：滑铲贴地、攀沿扒沿，玩家专用，位移由程序给，见[移动](animation-specs/PROGRESS-move.md)） |
| `vehicle.bbmodel` | `vehicle_raft_`（竹筏撑篙）、`vehicle_boat_`（渔船双桨）、`vehicle_crossbow_help_`、`vehicle_crossbow_wait_`（床弩左右帮手推绞盘、站着等，见[床弩帮手](animation-specs/PROGRESS-vehicle-help.md)）、`vehicle_crossbow_`（床弩瞄准、绞弦、装弩枪、击发），只做玩家骨架，见[车船器械](animation-specs/PROGRESS-vehicle.md) |
| `undead.bbmodel` | `undead_` |
| `scabbard.bbmodel` | `grave_scabbard_`、`whetstone_`（剑鞘系、解、拔，磨石磨剑、打滑；关键帧由 `scripts/author_scabbard_pa.py` 生成，见[剑鞘与磨石动作](animation-specs/PROGRESS-scabbard.md)） |
| `accessory_draw.bbmodel` | `draw_`（BS3D 快捷栏七种挂件的取用，另有挂件给斜挎包让位时的两段 `_beside`；关键帧由 `scripts/author_accessory_draw_pa.py` 生成，见[挂件取用动作](animation-specs/PROGRESS-accessory-draw.md)） |
| `piglin_gold.bbmodel` | `swallow_gold`、`gold_cast`（猪灵服金诀两段；ID 不带前缀，和猪灵目录的表现 ID 去掉命名空间后一致） |
| `illager.bbmodel` | `illager_`（唤魔者、幻术师按法术的施法五段，卫道士举斧；PA-Mobs 播，见[规格](animation-specs/reuse-fix.md)） |
| `skeleton.bbmodel` | `skeleton_`（骷髅、流浪者自己的拉弓放箭，只作上身层；PA-Mobs 播，见[规格](animation-specs/skeleton-bow-shot.md)） |
| `rival.bbmodel` | `rival_`（陈恪守架保持、受击、收势；Humanoid 守式播） |
| `merchant.bbmodel` | `merchant_`（商人递货；PA-Mobs `MerchantAnimations`） |

- 每个文件都带完整的骨架、几何和内嵌贴图，单独用 Blockbench 打开就能播放、编辑那一组。各文件里动画以外的部分必须一模一样；改骨架或几何要同步所有分组。
- 动画进哪个文件只看名字，规则在 `scripts/bbmodel_store.py` 的 `GROUPS`。加新模组的动画，在那里加一行前缀，文件会在第一次写入时生成。
- 脚本读写都走 `bbmodel_store`：`load_model(目录)` 读回成一整份，`upsert(目录, 动画列表)` 同名替换、没有的追加到它那一组。导出器、门禁、渲染工具的 `--source` 默认就是这个目录，也可以给单个 `.bbmodel`。
- 文件写法：两格缩进的 JSON，关键帧一帧一行。Blockbench 存出来的写法不同，存完跑 `python3 scripts/bbmodel_store.py normalize` 改回来。把别处做好的单个 `.bbmodel`（骨架几何相同）收进来用 `python3 scripts/bbmodel_store.py adopt <文件>`。
- `python3 scripts/bbmodel_store.py list` 看各组大小。单个文件超过 90 MB，`export_bbmodel_animation.py --check` 和单测 `ModelFileSizeTest` 都会失败；到那时把那一组再拆（在 `GROUPS` 里把更长的前缀排在前面）。
- 细臂 `models/player_skeleton_slim.bbmodel` 不带动画，还是一个文件。
- 村民骨架门禁几何 `models/robed_skeleton.bbmodel` 不带动画、不带贴图，只给门禁量 `_robed` 结尾的动画（NPC 日常姿态与烤火的村民骨架版）。它由 MotionBricks 试验仓的 `make_robed_skeleton.py` 从 PA-Mobs 的 `geometry.mob.villager` 换算：骨名、父子关系和 uuid 照 classic，枢轴和盒照村民几何（X 取反、盒照原尺寸、膨胀另记），原版帽沿的 −90° 静态旋转烘成头顶一块水平的盒。PA-Mobs 的村民几何改了要重新生成。

`models/player_skeleton_classic/base.bbmodel` 包含可编辑的 `walk`（1.2 秒）和 `run`（0.7 秒）循环草稿，并内嵌原版 Steve 皮肤供预览。两段分别导出到 `animations/walk.animation.json`、`animations/run.animation.json`，共用既有骨架与 UV；模组中通过 `/kpa play walk`、`/kpa play run` 手动预览。Human 宿主按实际运动与权威吐纳状态统一调度，仅在动作改变时调用播放或停止。循环保持原地，只有重心左右与上下起伏，不用 root 前进位移驱动实体。Steve 贴图来自 Minecraft 1.20.1 客户端，版权归 Mojang / Microsoft，不属于本项目 MIT 授权。

`meditate` 是一段打坐吐纳循环草稿，仍使用上述 classic 模板与内嵌 Steve 皮肤，导出到 `animations/meditate.animation.json`。时长 6 秒，约 2.4 秒吸气、3.6 秒呼气；双腿盘坐、双手搭膝，root 与腿部轨道恒定，腰胸、头部和手指有轻微呼吸变化。前臂仅屈肘 8°，不做轴向扭转。索引为 `full`、`hand: none`、`fpv: false`，淡入淡出各 0.6 秒。Human 正式吐纳会话启动时播放，真实位移先执行权威结束与资源结算，再切换运动动画；转头不结束。动作资源本身不含入座、起身、事件帧或缩放。

旧 `animations/player_actions.animation.json` 已从打包资源和索引移除。动作设计文件位于 [`docs/animation-specs/`](animation-specs/)，classic 的分组 `.bbmodel` 是关键帧源文件，运行时 JSON 均从它们导出。索引中当前交付跳跃、攻击、挖掘、普通使用物品、放置方块、穿戴、望远镜、号角、弩装填/持弩、刷子，以及潜行操作支撑 `crouch_work`、通用潜行 `sneak` / `sneak_walk`、进食 `eat(_off)`、饮用 `drink(_off)`、持盾格挡 `block_shield(_off)`、拉弓 `bow_draw(_off)`、三叉戟蓄力 `trident_charge(_off)`、骑乘 `ride`、睡眠 `sleep`、鞘翅 `elytra`、攀爬 `climb`、游泳 `swim`；另含行走、奔跑、吐纳和校准资源。闪避、通用格挡、破门斩、千里腿、行矢、五脏诀、矛动作、行药诀与炼药、药刀、流金剑与云溪剑谱、NPC 日常姿态与烤火（42 段）、尸修拜月诀（僵尸借玩家骨架播的八段 `undead_*`）、猪灵服金诀（猪灵借玩家骨架播的服金 `swallow_gold`、铸金 `gold_cast`）也已登记，索引共 284 段。主副手剪辑标记 `hand: main/off`。自动门禁通过不代表游戏内视觉验收完成，当前视觉验收状态见文末。

盘腿使用大腿三轴组合旋转，其中 X 约 130°–133°、Z 约 −77° / +91°，超出原方案的初稿逐轴范围。因此本动作仍是坐姿预览草稿，不能标记为已通过原方案角度门禁；正式验收前需校准盘腿姿态的关节范围。

## 骨架与几何

| 骨名 | 父骨 |
| --- | --- |
| `root` | 无 |
| `pelvis` | `root` |
| `waist` | `pelvis` |
| `chest` | `waist` |
| `head` | `chest` |
| `r_upper_arm` / `l_upper_arm` | `chest` |
| `r_forearm` / `l_forearm` | 对应 `*_upper_arm` |
| `r_hand` / `l_hand` | 对应 `*_forearm` |
| `r_thumb` / `l_thumb`、`r_fingers_a` / `l_fingers_a`、`r_fingers_b` / `l_fingers_b` | 对应 `*_hand` |
| `r_item` / `l_item` | 对应 `*_hand`（空骨，不允许动画轨道） |
| `r_thigh` / `l_thigh` | `pelvis` |
| `r_shin` / `l_shin` | 对应 `*_thigh` |
| `r_foot` / `l_foot` | 对应 `*_shin` |
| `r_toe` / `l_toe` | 对应 `*_foot` |

骨名和父子关系固定，枢轴以各自几何文件为准。`root` 无方块，两个挂点为空骨。不能用粗臂几何缩放出细臂，也不在运行时猜测枢轴偏移。

- 模板坐标：像素为单位，脚底原点，Y 向上、前方为 −Z、玩家右侧为 −X。
- **JSON 必须直接使用 Blockbench 的 Bedrock 导出器**。导出器将几何 X 与位移 X 反号，将旋转 X/Y 反号；不能把动画面板数值直接当作导出值。运行时恢复 Blockbench 坐标后按 ZYX 欧拉顺序处理，再转换到 Java 玩家模型空间。
- 零姿态骨骼与方块旋转为零、无缩放，方块轴对齐；切分沿原方案的整像素边界。该约束用于自动生成切口两侧一致的蒙皮权重。
- 纹理固定 64×64，方块使用逐面 `uv` / `uv_size`，允许负 `uv_size`。不使用 box UV 重排切分后的皮肤，也不增加材质或纹理图集。
- 方块的 `inflate` 为 0 表示内层；外层头部为 0.5，其余为 0.25。内外层使用相同的未膨胀方块和权重。运行时按完整原版部件的包围盒统一外扩，再计算各分段边界，保持原版外层的像素比例；不对每段独立膨胀。Blockbench 中逐块 inflate 的预览在切口可能交叠，外层验收应以完整部件外扩后的结果为准。
- 玩家方块三轴尺寸均须为正；实体几何允许恰好一个轴为零的平面（如沼骸蘑菇），必须无膨胀，按显式 UV 面分别烘焙两个朝向。负尺寸、线和点拒绝加载。
- 缺少 UV 的面不画。同一原版部件的父子分段通过连续蒙皮权重连接；独立运动的相邻手指是兄弟骨，不能靠父子蒙皮封住彼此的切口。
- 手掌、手指、脚跟和脚尖沿用户方案切分。沿 Z 切分时，原前后面的 UV 只给实际接触原边界的端面；左右、顶底面按 Z 对应的纹理坐标裁切。拇指与两组手指之间的内部切面必须在内外层都保留，采样对应原版手臂底面中间两行；这些面随各自手指变形，避免独立弯曲时露出空腔，不改动原有外表面的 UV。

## 动画与播放

2026-10-23 姿态修订约定：`jump` 只用于正常陆地离地、下落与落地缓冲；死亡、骑乘、睡眠、飞行、入水/岩浆和攀爬会立即退出跳跃调度并清除落地状态。空中双腿前后错开、分时收伸，不改变实体物理轨迹。

按潜行键挖掘或使用工具时，上层动作只接管 `upper`，原版潜行姿态继续作为底层。静止操作使用 `crouch_work` 错脚承重循环（右脚稍后、左脚稍前，左主手镜像）；开始移动、松开潜行、结束操作或离地时淡回原版底层。`crouch_work` 只负责操作时的支撑姿态。通用潜行由 `VanillaAnimationScheduler` 在着地、非骑乘/入水/攀爬的潜行姿态下播放：水平静止选 `sneak`，移动选 `sneak_walk`，有工具动作且静止时选 `crouch_work`，三者同一时刻只播一个；三者都属于移动/支撑底层，上层动作只取 `upper`。索引为 `full`、优先级 2（高于宿主的 `walk`/`run`）、淡入淡出 0.20 秒、`hand: none`。脚底锁在模型地面，游戏中随原版潜行位置偏移下沉约 2.13 像素，头顶与 1.5 格碰撞箱一致；动作资源仍会覆盖原版视线，视线叠加层见 [head_follow](animation-specs/head_follow.md)。站立 `use_item` 的资源不因此改变。

挖掘修订采用更明确的举镐、下砸、压腕和回举；望远镜由另一只手托住持镜前臂，视线俯仰时双臂绕胸部坐标空间中的共同肩线旋转，保持支撑接触；弩装填强化勾弦、拉回、挂弦三个姿势的区别。上述关键帧仍以 classic `.bbmodel` 为唯一来源，主副手同时导出，自动门禁与离线预览不等同于游戏内验收。

位移单位为像素、旋转为度、时间为秒。只接受有限数值，不执行 Molang。关键帧接受常量 `[x,y,z]` 或时间字符串映射；支持 `linear`、`catmullrom`、`step`，以及 Blockbench 实际导出的 `{pre, post, lerp_mode}`。`pre` 是到达关键帧前的值，`post` 是到达该时刻后的值，因而支持原生 step 导出。`.bbmodel` 里的跳变帧写两个 data_point（[0] 前值、[1] 后值），`scripts/export_bbmodel_animation.py` 导出为同一时刻的 `pre` / `post`。

`loop` 可省略或为 `false`（一次性）、`true`（循环）、`"hold_on_last_frame"`（保持）；`animation_length` 必须为正数。缩放省略或恒为 1。未知骨名报错并忽略该骨轨道；禁止给挂点写轨道。未知事件和无效字段值报错，不猜测替代含义。

原版动作核对：攻击、挖掘、普通使用物品、放置方块、望远镜、号角、弩装填/持弩、刷子和跳跃由 `VanillaAnimationScheduler` 从原版实体字段产出动作 ID 与归一化进度，客户端按 scrub 取样对应资源。水中游泳按真实位移推进划臂相位；闪避与通用格挡由宿主显式调用。攻击与放置剪辑前 `0.60` 的归一化进度跟随挥手进度，结束后按原版挥手时长推进 `0.60→1.00` 的收势尾段；挖掘采用完整循环与连续收势的独立游标。ArmPose 对应 `spyglass`、`toot_horn`、`crossbow_charge`、`crossbow_hold`、`brush`，`ItemUseAnimation.BOW` 对应 `bow_draw`（拉弦段剪辑秒数 = `BowItem.getPowerForTime`，满弓后已使用秒数在 `[1.0, 1.6]` 回绕；松手且拉弓进度 ≥ 0.1 时调度按真实时间推进 1.6→1.9 秒撒放尾段后停止；视线俯仰同望远镜按共同肩线刚性旋转双臂），`ItemUseAnimation.TRIDENT` 对应 `trident_charge`（已使用 tick / 20，`loop_region [0.50, 1.70]`；已使用 ≥ 10 tick 且非激流的松手按真实时间推进 1.70→2.15 秒投掷跟随），`ItemUseAnimation.BLOCK` 对应 `block_shield`（已使用 tick / 20，`loop_region [0.35, 1.95]`），`ItemUseAnimation.EAT` / `DRINK` 对应 `eat` / `drink`（剪辑时间 = 已使用 tick / 20；`eat` 在 `loop_region [0.40, 0.80]` 回绕，`drink` 1.60 秒后保持末帧），`ItemUseAnimation.NONE`（普通及模组物品）与 26.2 新增的 `BUNDLE`（收纳袋按住倒出物品，原版第三人称没有专属 ArmPose）使用 `use_item`；`ItemUseAnimation.SPEAR` 由客户端按本帧使用状态采样 `spear_charge(_off)`，不发送额外服务端进度包。调度对每个 `ItemUseAnimation` 值都有显式决定、不设兜底分支，升级 Minecraft 出现新值时先在本节补写。scrub 目标跨过 `loop_region` 接缝或 `loop: true` 资源的首尾时，客户端把目标暂放在接缝另一侧沿最短方向插值，不倒放整段。跳跃使用单段 `jump`：离地保存 `vy0`，空中以 `clamp(0.30 × (1 − vy / vy0), 0, 0.60) / 0.90` scrub，落地从 `0.60` 播到 `0.90` 的缓冲段后才停止。

挥手路径以原版 `swinging` 和 `swingingArm` 确定正在挥动的手，并按该手物品选择攻击、挖掘或放置模板；持续使用物品的路径仍读取 `getUsedItemHand()`，两种手状态互不替代。挥手模板再按该手物品的 `SwingAnimation` 类型（26.2 新增数据组件，空手与未声明的物品为 `WHACK`）显式决定：`WHACK` 选攻击、挖掘或放置模板；`STAB` 由客户端按完整挥手进度采样 `spear_stab(_off)`；`NONE` 保留原版不摆臂行为。两者均丢弃普通挥砍的收势。

功法每次打击都会另调一次原版挥手（攻击冷却、别人判断对方在出手都靠它）。挥手起手那一刻，玩家若正播着显式起播、`mask` 为 `full` 或 `upper`、优先级高于该挥手模板的剪辑，这一下从头到尾不登记动画，剪辑停止淡出时也不会露出挥砍的后半截；挥到一半重挥时重新判断。没有这样的剪辑（普攻、没交付剪辑的式）照旧播挥手模板。挥到一半才起式的，已经在播的挥砍照旧由式的剪辑盖住。

按住使用一件没有专属使用姿势的物品（使用动画为 `NONE`、`BUNDLE`）时，通用剪辑 `use_item(_off)` 用同一条规则让位：玩家正播着显式起播、`mask` 为 `full` 或 `upper`、优先级高于 `use_item`（15）的剪辑就不登记它，两段之间空三刻以内也不露出来。客户端把循环段一律垫在非循环段底下、不看优先级，不让位的话，按住瞄准的循环（暗器）会整段被它盖住。

客户端自己按挥手状态画的两处用同一条规则（`AnimationPlayer.scrubSwing`）：矛的 `spear_stab(_off)`，玩家看同一层里的剪辑，生物看自动层上面的显式动作层；生物自动层的 `attack_main/off` 看显式动作层。日常姿态与手势的优先级低于挥手模板，不算盖住，生物从待机里打出的第一下照样有挥砍。生物在镜头外起手、画进来时式已收完的，矛的那一下按普攻画。

矛使用四段单臂剪辑：`spear_charge(_off)` 首帧覆盖未使用时的持矛手臂，蓄力时间逐段映射物品 `KineticWeapon` 的延迟、落马、击退与伤害窗口；`spear_stab(_off)` 对应完整原版挥手进度。玩家与生物共用本帧采样，步态、潜行、骑乘与游泳不能盖住该臂，另一只手和腿保持下层动作。专属矛剪辑接管该手时关闭原版物品变换；未接管时沿原版顺序补戳刺和使用变换。第一人称持矛时保留原版双手与命中回弹。规格见 [蓄力](animation-specs/spear_charge.md) 与 [戳刺](animation-specs/spear_stab.md)。

收纳袋第三人称继续使用 `use_item`；第一人称持有使用动画为 `BUNDLE` 的物品时，双手交还原版，
保留实际倒出物品时的挥动反馈。该分流与矛共用第一人称专用持物入口，不改变服务端使用规则。

导出与门禁命令：`python3 scripts/export_bbmodel_animation.py --check` 检查全部分组 `.bbmodel` 与全部打包 JSON（连同分组文件的写法和大小）；`python3 scripts/analyze_animation.py walk run meditate` 按 60 Hz 采样基线的正向运动学门禁（带 `--robed models/robed_skeleton.bbmodel` 时，以 `_robed` 结尾的动画只在村民几何上量，其余照旧量粗臂、细臂；日常姿态的循环按站立口径查地面；`campfire_`、`idle_squat` 开头的按「触地即支撑」查：最低点贴地的骨都算支撑面，坐着时查臀不滑，见 [NPC 日常姿态总览](animation-specs/PROGRESS-npc-poses.md)）；`python3 scripts/render_animation_gif.py walk run meditate --fps 12` 从 `.bbmodel` 直接输出粗臂/细臂三视角 GIF 和接触表。当前环境没有 Blockbench 可执行文件，因此使用仓库内 Pillow 工具完成离线 GIF；有图形界面时仍可用 Blockbench 自带导出复核。

索引条目：

| 字段 | 约定 |
| --- | --- |
| `id` | 唯一动作名，与动画键后缀一致 |
| `file` | 相对命名空间的 `animations/*.animation.json` 路径 |
| `mask` | `full`、`upper`、`lower`、`r_arm`、`l_arm`、`r_fingers`、`l_fingers`；`*_fingers` 只含一只手的拇指和两组手指（不含手掌与 `*_item` 挂点） |
| `priority` | 整数，同层同骨优先级大者胜出；相同值以后开始者优先 |
| `blend_in` / `blend_out` | 非负秒数；一次性结束后冻结末帧并淡出，停止保持或循环动画也使用淡出 |
| `hand` | `main`、`off`、`both`、`none`；main 模板按右主手，off 模板按左副手；none 固定解剖左右 |
| `fpv` | 布尔，仅此标记为真的动画参与独立第一人称手臂播放；全身第一人称直接复用第三人称姿态，不受此标记限制 |
| `fpv_offset` | 可选，只在本地全身第一人称里把四肢平移进画面：`{"arms": 键, "r_arm_turn": 键, "l_arm_turn": 键, "items": 键, "legs": 键}`，至少写一组。`arms` 挪两臂（连同手里的东西），`items` 是手里的东西相对手再挪多少，`legs` 挪两腿；`r_arm_turn`、`l_arm_turn` 让右臂、左臂在平移前先绕自己肩点转，键值是 `[往前抬, 往中线收, 0]`（度，左撇子播放时两组对调），给垂着或收在身侧的手臂用，光平移会把肩头断口带进画面。键的格式、缓动、单位和正负号同 `item_offset`，但按身体的前后上下挪，不随手转；左撇子随剪辑镜像。第三人称、其他玩家看到的、门禁采样都不受影响。视线低头 15° 以内给足，到 45° 退回原位，免得看见四肢离开躯干。随播放权重淡入淡出，上层接管了四肢又没写这个字段就回到原位。平视时镜头在原版眼位、模型又后移 0.25 格，抬到肩高的手也在视野下沿以外，所以需要入画的持续动作才写它；别拿它补第三人称姿势的毛病。用例：平举水桶、急踏调息、踏阶、蛙跳。算入画占比时按 4:3 和 16:9 各算一遍：两侧的手在 16:9 边上露一点，4:3 里就完全看不到 |
| `fpv_torso` | 可选布尔，缺省 `true`。写 `false` 时，只在全身第一人称里不取本段的胯、腰、胸、头轨道（旋转和位移都不取），这四根骨用下层姿势；两臂、手指、持物挂点（含 `item_rotation`）和腿照剪辑。第三人称、其他玩家和独立 `fpv` 手臂入口不读它；门禁和 GIF 预览也不读。当前只有 `herb_knife_cut` |
| `upper_while_moving` | 可选布尔，缺省 `false`。只对 `mask: full` 的条目起作用：写 `true` 时按格挡的移动遮罩取骨，静止架势（`stance_idle`）上整段生效，潜行或移动底层（原版行走、跑、潜行、跳跃、骑乘等，移动架势、进出过渡、闪避、轻步、跃步）正在播时只取 `upper`，腿听底层。不写或写 `false` 的条目照旧，已有动画的取骨一帧不变。门禁和 GIF 预览不读它（它们不叠底层）。流金剑上下卷五式十段使用 `piglin_sword_*`；剑鞘与磨石五段 `grave_scabbard_don/doff/draw`、`whetstone_grind/slip`（2026-12-10）也开：站着做时挪重心、半蹲磨剑，走动中只取上身。苇间剑谱只有跃波进刺 `wj_yuebo(_off)` 和穿梭平抹 `wj_chuansuo(_off)` 不写：两式冲出去时玩家一直在移动，跃步、抹冲步就是动作本身，腿全程照剪辑 |
| `impact_window` | 可选，`[开始秒, 结束秒]`，或多段 `[[开始秒, 结束秒], ...]`（多击的式每击一段，各段按时间先后、互不重叠），剪辑时间。只供门禁声明打击时段（角速度差分的末帧落在任一段内即按打击上限），运行时不读取；当前白名单为 `attack_main/off`、`mine_main/off`、`door_breaker_knock(_off)`、`door_breaker_cleave(_off)`、`door_breaker_ram(_off)`、`door_breaker_hook(_off)`、`door_breaker_close(_off)`、`door_breaker_chain(_off)`、`door_breaker_finale(_off)` 与千里腿八式 `peddler_snap_kick`、`peddler_push_kick`、`peddler_roundhouse`、`peddler_triple_kick`、`peddler_mule_kick`、`peddler_flying_kick`、`peddler_axe_kick`、`peddler_whirlwind`（蹲马步不打击）、`wayfarer_bow_strike(_off)`、袖手拳崩拳 `villager_crushing_fist`、流金剑抖 `piglin_sword_quiver(_off)` 与弹 `piglin_sword_spring_back(_off)`、云溪剑谱 `yunxi_wind_thrust(_off)`、`yunxi_moon_lift(_off)`、`yunxi_cloud_cleaver(_off)`、尸修尸毒 `undead_corpse_venom` |
| `loop_region` | 可选，`[开始秒, 结束秒]`，剪辑时间。scrub 进度到达结束点后在该区间回绕；仅用于保持类的可重复动作（例如 `spyglass`、`brush`） |
| `free_loop_region` | 可选布尔，缺省为假。声明为真时要求保持剪辑和有效的 `loop_region`。自由播放经过区间终点后按同一区间取姿，倍率、晚追踪和停止冻结均取原播放起点计算。现有进度取样不受此字段影响。 |
| `layer` | 可选，只接受 `look`：加性视线层。渲染器每帧按原版视线角度取样并把旋转加到已混合姿态上，不经过播放、优先级与同步；当前为 `head_follow`、`head_follow_pitch` |
| `phases` | 可选，阶段数组或名称到 `[开始秒, 结束秒]` 的映射；数组元素可写成对象 `{"id", "start", "end", "chain"}`，`chain` 可选，是近端到远端至少 3 根已有骨骼（例如踢腿 `["pelvis", "l_thigh", "l_shin", "l_foot"]`），覆盖该阶段按动作 id 推断的主链。仅供门禁在每个声明阶段内按主动作方向检查峰值顺序，时间必须落在剪辑范围内；运行时不读取 |
| `unbalanced_windows` | 可选，`[[开始秒, 结束秒], ...]`。只供门禁声明失衡时段（窗口内不查重心投影），运行时不读取；只允许 `dodge_*`、`technique_dash_*`、`door_breaker_cleave(_off)`、`door_breaker_ram(_off)`、`door_breaker_hook(_off)`、`door_breaker_sweep(_off)`、`door_breaker_close(_off)`、`door_breaker_chain(_off)`、`door_breaker_finale(_off)`、`peddler_*`、`wayfarer_*`、`evoker_earth_legs`、`evoker_water_return`、袖手拳背摔 `villager_shoulder_throw` |
| `burst_windows` | 可选，`[[开始秒, 结束秒]]`，至多一段且 ≤ 0.08 s。只供门禁声明蹬伸爆发时段（窗口内角速度 / 角加加速度上限放宽到 1,500°/s、6×10⁶°/s³），运行时不读取；只允许 `dodge_*`、`technique_dash_*`、`door_breaker_ram(_off)`、`wayfarer_bow_strike(_off)`；与 `impact_window` 同时声明时两种窗口各按各的上限查，其余帧按一次性上限 |
| `slide_window` | 可选，`[开始秒, 结束秒]`。只供游戏内验收：声明该段脚底随实体在世界空间同步滑行不算穿帮，运行时不读取；当前为 `technique_dash_*` `[0.28, 1.01]`（冲刺短跑：着地脚在模型空间锁定，实体被功法推动时随之滑行）、`door_breaker_ram(_off)` `[0.80, 1.50]`（第一次冲量到冲量衰减；施放中 0.4 倍主动移动不属于冲量段，不要求锁脚）、`door_breaker_close(_off)` `[0.45, 1.10]`（冲量一到冲量二衰减，两步原地后撤）、`door_breaker_chain(_off)` `[0.80, 4.35]`（冲量一到冲量三衰减，两次垫步与弓步）、`door_breaker_finale(_off)` `[2.10, 2.90]`（起跳两次冲量到落地后实体滑停）、`wayfarer_bow_strike(_off)` `[1.70, 2.20]`（后撤冲量）、`wayfarer_parthian(_off)` `[0.80, 2.10]`（背跑、起跳冲量） |
| `item_states` | 可选，持物模型的剪辑时间轨道：`{"pull": [[秒, 值], ...], "pulling": [...], "charged": [...], "arrow": [...], "open": [...]}`。前四种给弓、弩，`open` 给任何物品（物品定义经 `kizuna_players_animation:item_state` 数值属性读取，见下文）。每种通道至少一个键，时间在剪辑内且严格递增。`pull`、`open` 取 `[0, 1]` 并线性插值；其余通道取 0 / 1 并阶跃。首键前取首值，末键后保持。仅用于 `hand: main/off`；实际运行时自上而下取该手第一个权重 ≥ 0.5 的持物层；一层都不过半时，取还在淡入（未停止、未过 `blend_in`）的最高一层，所以从原版淡入的剪辑首帧就用剪辑值；交叉淡入仍在新层过半时交接，停止淡出不过半交回原版；都没有或缺省通道交回原版。承接偏移和停止淡出沿用播放器时钟。`pull` 到值后在 `pulling` 关闭帧补同值键，只在 `pulling` 关闭时下降。 |
| `item_rotation` | 可选，持物手挂点的剪辑时间旋转：`[[秒, [x, y, z]], ...]`，至少一个键，时间在剪辑内且严格递增，角度为有限数。角度与 Blockbench 骨骼旋转关键帧同一约定（度），绕本手挂点转（`main` 转 `r_item`、`off` 转 `l_item`，左撇子随剪辑镜像），手里的物品跟着转；相邻键之间按 smoothstep 缓动，每个键都是停顿，首键前取首值、末键后保持。仅用于 `hand: main/off`。挂点跟着接管这条手臂的最高层：上层动画驱动这条手臂（遮罩含这只手、剪辑有这条手臂的轨道）却没写本字段时，挂点转回原版握法；随该层淡入淡出。门禁把它当作挂点的旋转轨道，一起查角速度与角加加速度；`render_animation_gif.py` 预览时挂在挂点上的道具跟着转 |
| `item_offset` | 可选，持物手挂点的剪辑时间平移：格式和缓动同 `item_rotation`（`[[秒, [x, y, z]], ...]`，至少一个键，时间在剪辑内且严格递增，分量为有限数；相邻键 smoothstep，首键前取首值、末键后保持）。值与 Blockbench 骨骼位移关键帧同一约定（像素，在本手的局部坐标里），把挂点（`main` 挪 `r_item`、`off` 挪 `l_item`，左撇子随剪辑镜像）连同手里的物品一起挪；可以和 `item_rotation` 同时写（先挪后转，转仍绕挪过的挂点）。仅用于 `hand: main/off`。没写这个字段的剪辑挂点位置照旧取下层，旧索引行为不变；跟着接管手臂的最高层、随该层淡入淡出，同 `item_rotation`。门禁采样和预览把它当作挂点的位移轨道。用例：平举水桶把原版水桶从两拳上方挪到拳下 |
| `aim_windows` | 可选，`[{"start": 秒, "end": 秒, "mode": 模式}, ...]`，模式为 `pitch` 或 `yaw`，剪辑时间，`start < end`、按时间排列且不重叠。权重在段内由起点后 0.15 s 线性升到 1、终点前 0.15 s 线性降到 0（`start` 为 0 或 `end` 等于剪辑长度时那一头不渐变，由剪辑的淡入淡出接手，供举着瞄准的循环用；`start` 为 0 的一段和下层的瞄准段交叉淡化时叠加，其余多段同时生效取最大），再乘该播放实例的淡入淡出权重 w。`pitch`：视线俯仰 × w 加到头部，双臂绕胸坐标系中两肩枢轴连线刚性转同一角度（同 `bow_draw`）；`yaw`：不补俯仰。两种模式下视线层俯仰权重都乘 (1 − w)，偏航照常由视线层给。多段同时生效时取 w 最大的一段 |
| `swings` | 可选，`[{"start": 秒, "end": 秒, "part": 部位, "weight": 轻重, "trail": [开始, 结束]}, ...]`，剪辑时间，`0 ≤ start < end ≤ 时长`。`trail` 可省，写了就只在这一截画风痕（必须在本段之内），破风声仍从 `start` 响；普攻 `attack_main` / `attack_off` 的兵器段用它去掉抬手和收势，取最快处两边速度不低于它八分之一的那一截（从战斗架势起量）。部位为 `main` / `off`（主手、副手里的兵器）、`r_hand` / `l_hand`、`r_foot` / `l_foot`，按右撇子写，镜像播放时左右对调；轻重为 `light` / `heavy`。渲染器读取（`SwingTrails`）：这段时间里该部位拖一条淡出的风痕，起点放一声破风；兵器段只在那只手真拿着东西时生效，风痕长短按手里那件的模型量（`WeaponSpan`），能割能刺的（`#meridian:kind/cutting`、`kind/piercing`，和原版剑、斧、矛）外缘最亮，别的是四边淡掉的弧光；空手段只在那只手空着时生效。数值不手写：`SwingWindowsContractTest` 按 1/60 s 采样量部位末端速度（连续高于 4 格/s 且峰值 ≥ 6 格/s 的一段算一次挥击，峰值 ≥ 12 格/s 算重），量得的结果写到 `build/swing-windows.json`，`scripts/apply_swing_windows.py` 并入索引；索引与实测差 0.02 s 以上测试不过。流金剑三式 `piglin_sword_*` 只量索引 `phases` 声明的发力段，段外（端剑、弹回、收势，含 `item_rotation` 转回原版握法）的速度记为零，淡入（`blend_in`）期间也记为零：测量从零姿势淡入，游戏里从架势起手没有这一下，破风声要落在刺、点、斩上。其余剪辑照旧。改了这些剪辑的关键帧要重跑这两步。 |
| `reaction` | 可选，只接受 `hit`，只用于 `*_hit` 受击后坐：门禁对被动动作免查反向预备，跟随与回落照查；运行时不读取 |
| `hand_contact_windows` | 可选，`[[开始秒, 结束秒], ...]`。只供门禁声明两手相触时段，运行时不读取：窗口内每帧至少一对「手 ↔ 目标」（手含拇指与两组手指；目标为另一只手、另一条前臂、头、胸、腰、胯、两条大腿）分离轴间隙 ≤ 0.5 px，且所有对穿入 ≤ 0.25 px；窗口外不查。只加要求、不放宽，不设白名单；当前为 `evoker_metal_edge` `[[1.10, 1.52]]`（左剑指贴右手背抹到指尖）、`evoker_fire_burn` `[[0.95, 1.80]]`（两掌相合搓掌、捧到嘴前）、`evoker_wood_thunder` `[[1.40, 1.45]]`（击掌）、`evoker_refine_heart` 每遍 `[T + 1.85, T + 2.30]`（捧掌）与 `[T + 3.50, T + 4.80]`（掌背相靠下插）、`evoker_refine_kidney` 每遍 `[T + 1.90, T + 2.90]`（摩腰到胯侧）与 `[T + 3.60, T + 4.90]`（抚腹摩回腰后）（T = 1、6、…、26，各 12 个窗口）；行药诀服药 `witch_imbibe` `[[0.60, 3.20]]`（左掌贴胸腹导药）、敷两臂 `witch_anoint_arms` `[[0.95, 1.65], [1.85, 2.55]]`（抹右前臂、蹭左臂）、敷两腿 `witch_anoint_legs` `[[1.10, 2.40], [2.53, 2.58]]`（搓大腿、拍腿） |

战斗架势（2026-10-27）：`stance_*`、`dodge_*`、`technique_dash_*`、`block_*_hand(_hit)`、`technique_breath/charge` 只交付资源与 `PlayerAnimationAction` 显式接口，触发由战斗 UI / 宿主负责。

26.2 持物轨道只影响玩家和生物实际主副手中的弓弩模型，不改使用状态、耐久或弹药组件。
`pulling` 对接 `using_item`，弓的 `pull` 换算为 20 tick 的 `use_duration`，弩的 `pull` 对接
`crossbow/pull`，`charged` 对接弩装填模型。显示已装填时默认用箭，另一手持烟花时用烟花模型。
`arrow: 0` 通过 `kizuna_players_animation:arrow` 条件切换为原创无箭拉弓贴图；
`scripts/generate_dry_bow.py` 生成三档资源，`checkDryBowAssets` 检查漂移。
PA 提供 `assets/minecraft/items/bow.json` 的模型分支，资源包若覆盖该文件，需要保留此条件才有无箭效果。
其他模组的物品定义可用数值属性 `kizuna_players_animation:item_state`（`minecraft:range_dispatch` 的 `property`）读剪辑的持物轨道：
字段 `channel`（通道名，例如 `open`）和 `idle`（剪辑没给值时返回的数，缺省 0）。物品在实体主手或副手里时，按同一时钟、持物手和权重规则取值；
物品栏、掉落物、展示框和不在手里的物品没有持有者，返回 `idle`。它不判断物品种类，弓弩谓词的混入仍只接管弓和弩。

破门斩（2026-10-28 起）：`door_breaker_knock(_off)`（叩门，2.55 s，51 tick）、`door_breaker_cleave(_off)`（破门，4.4 s，88 tick）、`door_breaker_ram(_off)`（撞门，4.25 s，85 tick）、`door_breaker_hook(_off)`（破盾，3.5 s，70 tick）、`door_breaker_sweep(_off)`（横扫，4.35 s，87 tick）、`door_breaker_close(_off)`（掩门，4.7 s，94 tick）、`door_breaker_chain(_off)`（连门，7.25 s，145 tick）与 `door_breaker_finale(_off)`（万门一斩，7.05 s，141 tick）都是 `mask: full`、优先级 24，只交付资源与 `PlayerAnimationAction` 显式接口，宿主在功法起手时按真实时间播放；2026-11-02 起手压缩（I7a）后的时长与击中时刻见 [验收记录](animation-acceptance.md#破门斩起手压缩i7a2026-11-02)；
它们不属于下面的上层规则，任何底层上都整段生效，服务端每次打击另调的原版挥手（攻击，优先级 20）不接管任何骨。施放期间移速 ×0.4、不锁移动；撞门冲刺段、掩门两次撤步、连门两次垫步与弓步原地迈步、万门一斩起跳与腾空，位移由冲量负责。
万门一斩时间线有两次 `hit`：`1.2` 前荡轻击、`2.9` 落地竖劈，对应目录两次 `weapon_strike`（1,200 / 2,900 ms）；同其他 `hit` 一样只是客户端通知，伤害由服务端目录结算。
持物手覆盖层 `door_breaker_guard(_off)`（2026-10-30，见 [设计稿](animation-specs/door_breaker_guard.md)）：破门、连门、万门一斩是双手持斧，起手时另一只手非空，宿主在同一 tick 叠播覆盖层（主手版配 `door_breaker_guard`，`_off` 版配 `door_breaker_guard_off`）。
覆盖层 `mask` 为 `l_arm` / `r_arm`、优先级 25、淡入 0.10 s、淡出 0.25 s、`hand` 与所配的式相同，0.40 s 把持物臂收到体侧护持（盾竖持、盾面朝外）后 `hold_on_last_frame`，不带 tick，宿主显式停止；遮罩不含 `*_item` 挂点，持物随手。
宿主约定（归整合会话接线）：另一只手是否非空只在双手式起手那一刻判断，判为非空就同 tick 起播；破门、连门接万门一斩时覆盖层保持、不重播（同 id 重播会从 0 s 重来）；叩门、撞门承接破门时随破门起播，覆盖层从自己的 0 s 起；自然结束或被打断时先停该式，等它淡完（0.25 s，5 tick）再停覆盖层；施放中手变空时覆盖层照播，手里空握。
轻身跃步 `technique_leap`（2026-10-30，见 [规格](animation-specs/technique_leap.md)）：`mask: full`、优先级 17、淡入 0.05 s、淡出 0.10 s、`hand: main`、`fpv: false`；0.40 s 蹬地前冲、收腿前伸后 `hold_on_last_frame`，没有 `timeline`，不带 tick。
宿主在跃步起跳时开始播放，落地或中断（落水、上坐骑、死亡、飞满 200 tick）时显式停止；丢失停止时一直保持末帧，不加兜底时长。落地缓冲由玩家下层原版调度的 `jump`（优先级 16）承担：跃步整段盖住 `jump`，停止后冻结淡出，露出 `jump` 落地段 6 tick；怪物下层没有 `jump`，落地直接淡回底层，不做缓冲。
施放破门斩时起跳，跃步被式（24 / 25）整段盖住，腿照式的剪辑站在空中；是否由宿主禁止施放中起跳待定。
行矢（2026-10-31 起，见 [PROGRESS](animation-specs/PROGRESS-wayfarer.md)）：弓弩九式与拉空弓 `wayfarer_full_draw`（满月，6.0 s，120 tick）、`wayfarer_pearls`（连珠，5.0 s）、`wayfarer_bow_strike`（弓梢，5.0 s）、`wayfarer_repeater`（连弩，5.0 s）、`wayfarer_gale`（横风，6.0 s）、`wayfarer_kneeling`（跪射，7.0 s）、`wayfarer_parthian`（回马，5.0 s）、`wayfarer_arrow_rain`（箭雨，7.0 s）、`wayfarer_convergence`（天地同至，9.0 s）、`wayfarer_dry_draw`（拉空弓，32.0 s）及各自 `_off`（武器在副手），都是 `mask: full`、优先级 24、淡入 0.10 s、淡出 0.25 s、`fpv: false`，只交付资源与 `PlayerAnimationAction` 显式接口，宿主在功法起手时按真实时间播放；已交付哪几段以 PROGRESS 为准。
时间线 `release` 是撒放帧、`hit` 是弓梢打击帧，同其他事件只是客户端通知。`aim_windows` 由渲染器读取（`AimCompensation`）；原版 `bow_draw`、`spyglass`、`toot_horn`、`crossbow_hold` 的俯仰补偿仍按 id，不受影响。
26.2 运行时已接入 `item_states` 与无箭弓模型，使用上表同一时钟、持物手和权重规则。
服务器仍独立处理真实射弹；视觉装填不代表库存中已装入箭。

五脏诀（2026-11-01 起，见 [PROGRESS](animation-specs/PROGRESS-evoker.md)）：强身、附伤、炼元各五式共十五段主剪辑，都是 `mask: full`、优先级 24、淡入 0.10 s、淡出 0.25 s、`hand: main`、`fpv: false`，不分主副手（左主手由运行时整段镜像），首帧、末帧等于 `stance_idle` 首帧；只交付资源与 `PlayerAnimationAction` 显式接口，宿主在起手时按真实时间播放，同破门斩一样在任何底层上整段生效。已交付哪几段以 PROGRESS 为准：2026-11-01 交付附伤寒水 `evoker_water_frost`、锐金 `evoker_metal_edge`、震土 `evoker_earth_quake`、灼火 `evoker_fire_burn`、惊雷 `evoker_wood_thunder`（各 3.5 s，70 tick）。强身心火 `evoker_fire_heart`（4.0 s，80 tick）、金臂 `evoker_metal_arms`（5.0 s，100 tick）、厚土 `evoker_earth_legs`（6.0 s，120 tick）、归水 `evoker_water_return`（5.0 s，100 tick）、舒筋 `evoker_wood_sinew`（5.0 s，100 tick）同日交付。炼元肺炼 `evoker_refine_lung`、脾炼 `evoker_refine_spleen`、肝炼 `evoker_refine_liver`、心炼 `evoker_refine_heart`、肾炼 `evoker_refine_kidney`（各 32.0 s，640 tick）同日交付。
附伤五式共用 0.70 s 起手「唤」，时间线 `cast` 在 2.00 s，只作客户端通知；锐金左剑指贴着右手背抹锋、灼火两掌相合、惊雷两掌相击，索引声明上表的 `hand_contact_windows`；震土右脚 1.95 跺地、2.55 收步各发一次 `step_r`，惊雷 1.40 两掌相击发 `clap`。强身各式开立时右脚落开立位发 `step_r`（心火 0.35、金臂 0.40、厚土 0.40、舒筋 0.35；归水不开立），收步右脚提踵落回后脚位再发一次（心火 2.80、金臂 3.70、厚土 4.70、舒筋 3.75）；左脚落地发 `step_l`（金臂 3.20；厚土 1.40、4.02；归水 0.90、3.30；舒筋 2.50、3.35），厚土右脚 2.70 落步另发一次 `step_r`；`cast` 心火 1.80、金臂 2.60、厚土 3.20、归水 2.40、舒筋 2.80。厚土、归水的索引声明 `unbalanced_windows`（厚土 `[[1.20, 1.45], [2.50, 2.75]]`、归水 `[[0.73, 0.84], [3.05, 3.27]]`）。炼元各式进式右脚 0.50 落开立位、收式 31.40 提踵落回后脚位各发一次 `step_r`，不发 `cast`；心炼两掌相靠、肾炼两掌贴腰胯腹，索引声明上表的 `hand_contact_windows`。握持覆盖层 `evoker_grip` / `evoker_grip_off` 同日交付：`mask` 分别为 `r_fingers` / `l_fingers`，优先级 25、淡入 0.10 s、淡出 0.25 s、`hand: main`、`fpv: false`；0.2 s 两帧同值、`hold_on_last_frame`，只含覆盖手的拇指与两组手指，整段保持架势握拳，没有 `timeline`，不带 tick。宿主在起手时看哪只手有东西就同 tick 叠播对应的一段（两只手都有就两段都叠），中途不加不撤，主剪辑播完或被打断时同时停止。

行药诀与炼药（2026-11-08 接入，见 [PROGRESS](animation-specs/PROGRESS-witch.md)）：七段主剪辑行药诀上卷服药 `witch_imbibe`（5.0 s，100 tick）、敷两臂 `witch_anoint_arms`、敷两腿 `witch_anoint_legs`（各 4.0 s，80 tick），中卷掷引 `witch_lob_seed`（2.2 s，44 tick）、泼引 `witch_fling_seed`（1.8 s，36 tick）、噀催 `witch_spray_trigger`（2.6 s，52 tick），炼药熬药 `witch_brew`（32.0 s，640 tick），都是 `mask: full`、优先级 24、淡入 0.10 s、淡出 0.25 s、`hand: main`、`fpv: false`，首帧、末帧等于 `stance_idle` 首帧，左主手由运行时整段镜像；只交付资源与 `PlayerAnimationAction` 显式接口，宿主起手时播放，有迟滞时用 `playback_rate` 放慢。时间线：服药 `cork` 0.30、`sip` 0.90 / 1.50 / 2.10、`rub` 2.40 / 2.85、`cast` 3.20；敷两臂 `cork` 0.25、`rub` 1.20 / 2.10、`cast` 2.60；敷两腿 `cork` 0.25、`rub` 1.25 / 1.55 / 1.90 / 2.20、`cast` 2.60；掷引 `release` 1.00、后脚落回 `step_r` 1.55；泼引 `cork` 0.15、`cast` 0.80；噀催 `cork` 0.15、`sip` 0.60、`cast` 1.60；熬药 `step_r` 0.50 / 31.40，每遍（T = 1、6、…、26）`T + 0.5 / 1.5 / 2.5` 各一次 `rub`，共 18 次。索引 `phases` 用对象写法给左臂阶段指定 `chest → l_upper_arm → l_forearm → l_hand` 主链（服药导药、敷两臂抹右臂、敷两腿拍腿、噀催）。熬药副手下料覆盖层 `witch_brew_feed_off`：`mask: l_arm`、优先级 25、淡入 0.10 s、淡出 0.25 s、`hand: main`、0.6 s（12 tick）、无事件，手指保持架势左拳，首末帧等于熬药左手在釜沿的姿势，宿主在熬药中副手生效时同 tick 叠播。僵直 `status_stagger`：`mask: full`、优先级 26、`hold_on_last_frame`、淡入 0.05 s、淡出 0.20 s，0.8 s 到位后保持，不带 tick，宿主醒时显式停止；在移动底层上只取上身（同格挡），静止在 `stand` 上两脚会滑到架势踝位（已知）；不叠握持覆盖层。七段主剪辑起手时副手有东西可叠 `evoker_grip_off`（敷药要求副手空着，不叠）。
药刀（2026-11-10 接入，见 [PROGRESS](animation-specs/PROGRESS-herb-knife.md)）：甩腕开刃 `herb_knife_draw`（0.60 s，12 tick，优先级 19、淡入 0.08 s、淡出 0.20 s）和切药 `herb_knife_cut`（1.00 s，20 tick，优先级 21、淡入 0.20 s、淡出 0.25 s），都是 `mask: full`、`hand: main`、`fpv: false`，左主手整段镜像；两段在上层规则里（`herb_knife` 前缀），移动、潜行底层上只取上身。开刃首帧、末帧是 `use_item` 0 s 的持物位，`item_states.open` 0.20 → 0.26 s 由 0 到 1；切药首帧、末帧是待切位，连切同 ID 重播时在同一姿势交接，`open` 全程 1，`item_rotation` `[[0.0, [54, 0, 0]]]` 把刀在手里转平；切药写 `fpv_torso: false`（2026-11-11 用户选定），全身第一人称里不前倾，只留手臂和刀、药材，第三人称不变。只交付资源与 `PlayerAnimationAction` 显式接口：宿主在主手换成药刀时播开刃（Brewing 由本人客户端在换刀那一 tick 用 `PlayerAnimations.play` 自己播，服务端用 `playForTrackers` 只发给追踪者），开始切药时播切药；两段都没有 `timeline`，结算和声音由宿主服务端负责。开刃优先级低于攻击（20），开刃中左键由挥砍盖住；切药高于攻击。
袖手拳（2026-11-16 接入四段，见 [PROGRESS](animation-specs/PROGRESS-villager.md)）：崩拳 `villager_crushing_fist`（3.0 s，60 tick）、撩天 `villager_golem_lift`（5.0 s，100 tick）、背摔 `villager_shoulder_throw`（6.0 s，120 tick）、打木桩 `villager_dummy_drill`（32.0 s，640 tick），都是 `mask: full`、优先级 24、淡入 0.10 s、淡出 0.25 s、`hand: main`、`fpv: false`，首帧、末帧等于 `stance_idle` 首帧，左主手由运行时整段镜像；只交付资源与 `PlayerAnimationAction` 显式接口，宿主起手时播放。时间线：崩拳 `step_l` 0.60 / 2.55、`step_r` 0.98 / 1.80、`hit` 1.00；撩天 `step_l` 0.60 / 2.80、`step_r` 0.95、`hit` 1.90；背摔 `grab` 1.20、`release` 2.55、`hit` 2.60（落地）和七次落脚；打木桩 `step_l` 0.40 / 31.40，二十组每组三下 `hit`（第 k 组在 1.00 + 1.5k 起的 0.30、0.80、1.30 s），共 60 次。时间线事件新增 `grab`，只作客户端通知。崩拳出拳约 1400°/s，声明 `impact_window` `[0.88, 1.15]`；背摔转身、回身各有一段只有左脚着地，声明 `unbalanced_windows` `[[1.68, 2.00], [3.40, 3.72]]`；撩天抡起段的 `phases` 用对象写法把主链取到上臂为止（两臂伸直着抡，肘和腕不领先）。2026-11-17 接入中卷两段：寸劲 `villager_inch_power`（4.0 s，80 tick；`step_l` 0.60 / 2.00、`hit` 1.45）、缠腕 `villager_wrist_lock`（5.0 s，100 tick；`step_l` 0.55 / 2.80、`grab` 0.90、`hit` 1.40 / 2.10、`release` 2.50），共同字段同上四段；两段的角速度都在一次性动作上限以内，不声明打击时段；寸劲的 `phases` 用对象写法把主链写成左臂（出拳的是前手）。
NPC 日常姿态与烤火（2026-11-27 资源接入，见[总览](animation-specs/PROGRESS-npc-poses.md)）：火边 `campfire_sit_down`（1.20 s）、`campfire_warm_loop`（循环 12.0 s）、`campfire_hands_in_sleeves`（0.80 s）、`campfire_sleeves_loop`（循环 8.0 s）、`campfire_stand_up`（1.00 s）、`campfire_stand_up_quick`（0.75 s，坐姿被打断时用：PA 的播放倍率只能放慢，两倍速的 0.5 s 又过不了 720°/s 的角速度上限）；日常姿态 `idle_<姿态>_enter`、`idle_<姿态>`（循环）、`idle_<姿态>_exit`，姿态为 `akimbo`、`arms_crossed`、`squat`、`hands_behind`、`lean_counter`（进入 0.50 s，蹲坐、撑柜台 0.60 s；循环 12.0 s，蹲坐 8.0 s；退出 0.45 s，蹲坐 0.55 s）。每段都有村民骨架版（id 末尾加 `_robed`，给村民、流浪商人这类挂袍子的几何用），玩家版给粗臂、细臂。全部 `mask: full`、优先级 6、`hand: main`、`fpv: false`：首末帧接的站姿也是 `hand: main`（左撇子整段镜像），一族里各段一起镜像，左撇子接段时才不跳。坐下、起身、`squat`、`lean_counter` 的进出段接垂手站 `calm_hands_down`（2026-12-11 改），另三种姿态接 `stance_idle`。循环段 `loop: true`；坐下、收手入袖、起身和各进入、退出段 `loop: "hold_on_last_frame"`：末帧就是下一段的首帧（循环首帧或站姿首帧），宿主接上循环或 STOP 之前停在末帧。只在落脚处写 `step_l` / `step_r`，没有 `hit`。只交付资源；谁在什么时候播、被打断时怎么切由宿主（Story 演员或 PA-Mobs 自动层）决定，接线待做。

医疗自用动作（2026-12-03 资源接入，见[总览](animation-specs/PROGRESS-medical.md)）：`medical` 分组五段 `medical_wrap_leg`（2.0 s）、`medical_wrap_arm`（2.0 s）、`medical_wrap_torso`（2.0 s）、`medical_splint_leg`（3.0 s）、`medical_splint_arm`（3.0 s）；手臂、躯干三段各有村民骨架版（id 末尾加 `_robed`），腿的两段只有玩家版（2026-12-16 删去村民版：袍装骨架在门禁内够不着自己的腿，医疗读条也只有玩家能起）。全部 `mask: full`、优先级 6、`hand: main`、`fpv: false`，首末帧接 `stance_idle`；腿的两段 `loop: hold_on_last_frame`，其余一次性。由医疗附属在使用读条时以 `ServerPlayerAnimations.playFrom` 播放，读条更长时给 `playback_rate` 放慢。

自己治伤（2026-12-27 资源接入，见[总览](animation-specs/PROGRESS-medical.md)最后一节）：`medical` 分组加坐、蹲、跪着处理的 `medical_wrap_leg_seated`、`medical_wrap_arm_crouched`、`medical_wrap_torso_kneeling`（各 3.0 s）、`medical_splint_leg_seated`、`medical_splint_arm_seated`（各 4.0 s），手臂、腿各带 `_off`；腿上两段另有村民骨架版（`_robed`、`_off_robed`，袍子铺开坐着做，补上 2026-12-16 删去的空缺）。另有 `medicine_swallow`（1.6 s）、动手前探头 `medical_look_out`（1.5 s，带 `_robed`）、中途丢下布起身 `medical_drop_and_rise`（0.6 s，带 `_robed`，首帧是低位，不从站姿起）、村民版 `medical_salve_arm_robed`、`medical_salve_torso_robed`（3.0 s，停在按住）、`eat_robed`、`drink_robed`（1.6 s，站着，不循环）。全部 `mask: full`、优先级 19、`fpv: false`；由宿主播放，用时更长就用播放倍率放慢，不快放。

练身卷（2026-12-16 资源接入，Basic-Techniques「练身卷」两门、器械和处理器在 Human）：`training` 分组四段。举石锁 `stone_lock_lift`（2.9 s：起势 0.5 s 从单手提锁垂在体侧到双手握提梁蹲下，`loop_region` [0.5, 2.9] 是一次提举过顶，循环点在「蹲下、石锁在膝前」）、`stone_lock_lift_exit`（0.5 s，从循环点站起、左手松开，右手提锁垂回体侧）；铁砂掌 `sand_palm_strike`（2.3 s：起势 0.5 s 左右各开半步扎马步、两掌提到腰间，`loop_region` [0.5, 2.3] 是左右各插一掌，循环点在「两掌都在腰间」）、`sand_palm_strike_exit`（0.6 s，收掌、两脚先后收回站起）。循环段 `hold_on_last_frame` + `free_loop_region`（同 `guard_arms`），技能表现 `meridian_basic_techniques:stone_lock_lift` / `:sand_palm_strike` 直接对这两个 ID，练到恢复结束停；收势由宿主停循环时接放 `_exit`。全部 `mask: full`、优先级 24、`hand: main`、`fpv: false`。石锁是主手物品，跟 `r_item` 走，锁身沿前臂延长方向（垂手在拳下、举过头在拳上），左手逐帧贴在右拳旁握同一根提梁（`hand_contact_windows`；两拳左右距离逐帧按经典、细臂两套手的方块实际间隙定，贴着不穿）；铁砂掌不拿东西，砂盆是方块。骨架够不到需求单的几处（本骨架肩高 22 像素、肩到握点只有 10 像素、上臂 3 像素）：顶点在额前上方 (0, 1.81, 0.53) 格（需求 (0, 2.35, 0.05)，伸直也只到 2.0 格，正头顶会穿进头）；胸前点 (0, 1.09, 0.53)（需求 (0, 1.25, 0.20)，照原点抱肘要往后翻、前臂扫过腰腹）；蹲下锁点 (0, 0.49, 0.48)（需求 (0, 0.45, 0.30)，再近拳压进大腿）；两拳贴着时中心距约 0.25 格（需求 0.12，一只手就宽 0.25 格）；插掌停点约 (±0.12, 0.34, 0.44) 格（需求 (±0.08, 0.10, 0.75)，俯到底指尖最低约 0.33 格），砂面要放在约 0.4 格、盆心在脚前约 0.5 格，指尖才插进砂里约 1 像素。循环长度：举石锁 48 刻（需求 40 刻）、铁砂掌 36 刻（需求 24 刻），按需求的刻数提、推、插、拔都过不了 720°/s。

练身卷第二批（2026-12-18，opus-stamina 需求）：同在 `training` 分组。平举水桶 `water_bucket_hold`（2.6 s：起势 0.6 s 右手提桶垂在体侧、左手绕到身前握上提梁、两臂伸直前平举到肩高，`loop_region` [0.6, 2.6] 静持：两臂同角细抖（9 Hz、6.5 Hz 各 ±0.3°）、一循环两口气胸口起伏、手往下沉 0.15 像素又顶回去；越到后段抖得越明显交给宿主按疲劳加权）、`water_bucket_hold_exit`（0.6 s，两臂放下、左手松开，回单手提桶）；水桶是主手物品，跟 `r_item` 走，左手握法同石锁（`hand_contact_windows`）。原版水桶是平面贴图、中心在挂点上方 3 像素，平举时会立在两拳上挡脸：两段写 `item_offset` 把挂点沿手的 +z 挪 9.5 像素（平举时朝下），桶正立、垂在两拳下面；起势 0.12–0.56 s 随抬臂渐入，收势 0.1–0.5 s 渐出，两臂垂着时不挪，接原版单手提桶。平举点在 (0, 1.35, 0.55) 格，与需求一致；膝屈、胯沉成半马步，脚不另开步。蛙跳 `frog_jump`（3.5 s：起势 0.5 s 两脚先后外开半步、两臂后摆、深蹲；`loop_region` [0.5, 3.5] 一跳 60 刻：深蹲静候 0.6 s → 再沉、两臂甩到最后 0.2 s → 蹬起 0.2 s（脚跟先起、脚尖最后离地，两臂从身后甩到斜前方，低而开：第一人称里手从视线下面过，不挡镜头）→ 腾空 0.5 s → 落地压下 0.26 s → 缓住 0.24 s → 深蹲静候 1.0 s；循环点在深蹲静候里）、`frog_jump_exit`（0.5 s，站起、两臂前摆压住重心再放下、两脚先后收回）。原地跳：胯只上下（离地最高约 0.56 格，需求约 0.6；再高落地那一下小腿超出窗内上限），水平不动；蹬离到落地压下在 `impact_window` 和 `unbalanced_windows` 里。蹬离时脚跟只抬 14°（门禁把着地时踝点的抬高算进脚滑，≤ 0.5 像素）。

练身卷第三门踏阶（2026-12-18，opus-stamina 需求，orch 定半格台阶）：同在 `training` 分组。面前是**半格**台阶（8 像素，宿主放台阶块；需求单原写一格，可本骨架胯高 12、踝高 1，腿全伸直只有 11 像素，一格 16 像素的台阶脚要抬到胯上方，不跳上不去），台阶前沿在人前方约 0.4 格。`step_up`（2.3 s：起势 0.3 s 两手微屈、膝微屈、眼看台阶；`loop_region` [0.3, 2.3] 一个来回 40 刻：右脚踏上 0.02–0.56 → 右腿蹬起、身子前送上台阶，左脚 0.45–1.05 跟上（后脚脚跟先起）→ 台阶上站直 → 右脚 1.12–1.55 退下（左腿屈膝下坐）→ 左脚 1.58–1.92 退下（落地前脚尖翘、脚跟先着地）→ 回原位；循环点两脚都在地面、膝微屈）、`step_up_exit`（0.3 s，沉肩呼气后站直）。站上去时根骨升 0.5 格、前移约 0.56 格（踝点在人前方 9 像素，人站在台阶中央）；两臂与腿反向摆，抬脚前重心先移到支撑脚上。循环里根骨离开地面，`unbalanced_windows` 盖住 [0.35, 2.25]（门禁不知道有台阶）。

练身卷急踏调息（2026-12-18，opus-stamina 需求，orch 认可）：同在 `training` 分组，原地、不拿东西。`high_knee_breath`（10.4 s：起势 0.4 s 两手垂下、略沉肩吸气，膝微屈；`loop_region` [0.4, 10.4] 一圈 200 刻：前 6 s 急踏 12 步（每步 10 刻，先右，大腿抬到约平髋，脚尖略垂；抬脚前重心先移到支撑脚；两臂屈肘约 90° 与对侧腿同摆，上身微前倾，每步落脚根骨轻沉约 0.05 格）；6.0–6.3 s 重心移到右脚、左脚往外开到约与肩同宽；调息两遍：掌心向上由腹前提到胸前 0.75 s（胸口挺起、抬头）→ 胸前翻掌 → 下按回腹前 0.75 s（胸口落、略低头）；9.2–9.5 s 左脚收回、两手回体侧，站定 0.5 s 接下一轮第一步；循环点在急踏第一步起脚前）、`high_knee_breath_exit`（0.4 s，叹气沉肩、两手垂下站直）。提、按各 15 刻（需求约 20 刻）：保持动作门禁要循环末 1 s 收稳，按完得留出站定。急踏段和两次横跨步在 `unbalanced_windows` 里。`fpv: true`：急踏时两手前后摆到画下沿，调息时两手在胸前。

真炁功法（2026-12-17 资源接入，Story「真炁篇」两套，需求单 handoff/i5-c4-c8-work/V012-A-ZHENQI-TASK.md）：`zhenqi` 分组四段，一套几式连成一条剪辑，段间不回架势。苇间五剑 `weijian_zhenqi_chain(_off)`（3.9 s，78 tick；`hit` 0.60 穿苇直刺、1.35 分苇斜劈、1.95 卷叶上撩、2.65 回风扫苇、3.30 摆尾截后），重脊四刀 `saber_zhenqi_chain(_off)`（3.45 s，69 tick；`hit` 0.50 沉肩斜斩、1.35 悬刃裂盾（0.95–1.20 刀竖举在头右侧停住，是挨打会断的起势）、2.00 伏步刈胫（刀贴小腿高扫过身前）、2.85 抱刀周斩）。技能表现 `meridian_story:weijian_zhenqi_chain` / `:saber_zhenqi_chain` 直接对这两个 ID，`at_millis 0` 起放整条，取代原来逐段借的 taiji_* / dao_* 单式。全部 `mask: full`、优先级 24、淡入 0.10 s、淡出 0.25 s、`fpv: false`，主手版 `hand: main`、副手版 `hand: off`，首末帧等于 `stance_idle` 首帧。大转身动 `root`：支点是左脚前掌，root 一边转一边平移让它不动，另一只脚离地绕着走；苇间五剑扫起左转、2.95 背对正前方、3.30 截向身后（服务端 `facing_offset 180`）、3.72 转满一圈；重脊四刀 2.40–2.96 原地右转一圈。转满那一帧 root 关键写 pre ∓360、post 0（同破门斩横扫），之后保持 0，播完淡出不倒转。副手版 root 反向转、躯干左右对调，脚不对调（架势本来左脚在前）。每一剑（刀）的出手段各声明一段 `impact_window`；上步、跟步、伏步和转身一圈声明 `unbalanced_windows`。骨架够不到需求单的一处：举刀过顶时左手搭不上刀柄（臂长到不了头侧），改为右手竖举、左手立掌护胸，劈落时双手合握。

炼丹工序（2026-12-17 资源接入，Brewing 一阶丹炉，需求单 handoff/i5-c4-c8-work/V012-D-ALCHEMY-ANIM-DRAFT.md 的玩家部分）：`alchemy` 分组七段，全部 `mask: full`、优先级 24、淡入 0.10 s、淡出 0.25 s、`hand: main`、`fpv: false`，首末帧都是空手站姿。站位假定：人面朝炉、站在一格高铁火盆旁边的地面上，炉心在脚前 0.8 格（13 像素，整格火盆碰撞箱让人只能站这么近）；炉脚落在火盆沿的横架上（离地 9.05），炉口沿高 21.05 像素、盖顶 22.55、盖钮顶 24.05（炉口内径 7）。剪辑按铁火盆这一档做；营火座各低 1.05、铁灶座各高 3.63，手差这一点不另做。开炉取丹、出丹渣里盖整只提起 4 像素悬着（盖钮顶到 28.05），左手就提在这个高度；掀开的盖竖靠在炉身左侧外，盖心离地 9–16，放盖、拿盖都要蹲下去。事件点（宿主按这一刻结算）：掀炉盖 `alchemy_lid_open`（30 刻：前倾、双手扶盖沿，第 17 刻盖离炉口，向左后转身把盖斜放在炉身左侧，右脚撤半步避热，末帧站在后撤半步的位置）；投药 `alchemy_feed`（24 刻：右手托药到胸前、左手护在炉口左侧外，微踮脚把右肩送出去，手从炉口沿上面越过去到炉口正上方，第 14 刻手腕下翻药落；炉口沿按小泥炉算，外沿离炉心 5.2 像素、内沿 3.6；首尾都是站姿，连投接自己）；掐诀控火分两段，火档切换时各播一次，温养期间站定不循环——文火 `alchemy_fire_seal_wen`（40 刻：不开步，微屈膝、双手胸前掐诀，第 27 刻短推、不送腰，再小圈收回）、武火 `alchemy_fire_seal_wu`（40 刻：左右各开半步扎马步，诀从胸前沉到腰间蓄住，第 21 刻送腰长推到炉膛口，停一拍，收脚回站姿）；封炉 `alchemy_lid_close`（30 刻：向左俯身双手抬起斜放的盖，端到炉口上方，第 20 刻双掌按盖顶下压封印，停一拍）；开炉取丹 `alchemy_pill_take`（36 刻：短版掀盖不转身——左手第 10 刻提盖钮把盖掀起悬着，右手俯身探进炉口，第 17 刻拈起丹，举到眼前看一眼，左手放回盖子，右手收进怀里）；出丹渣 `alchemy_fail`（30 刻：左手提盖钮掀开即松手，第 10 刻被烟呛到侧头后仰，右手在脸前扇烟，右脚退一步，末帧站在后退一步的位置）。掀盖、封炉、开炉、出渣里的盖都是方块状态，不跟骨骼走，宿主在事件刻换方块状态即可。每段的主动作声明 `phases`；挪脚的段（掀盖后撤、武火开步收步、出渣退步）声明 `unbalanced_windows`。

隔空托引炉盖（2026-12-25 资源接入，Brewing 整座放下的二、三阶丹炉）：盖在人头顶上，手不碰盖，手起盖起、手送盖移、手按盖落。`alchemy` 分组四段，遮罩、优先级、淡入淡出同上七段，首帧是空手站姿。站位假定：人站在炉台上、面朝炉门，炉门中心在脚面以上 24.5 像素、身前约 11 像素。时长和事件刻同一阶的对应段，宿主只换剪辑、不改结算：掀盖 `alchemy_lid_raise`（30 刻：屈膝，双掌掌心朝上在腰前兜住，第 5 刻盖松动，一齐托过头顶，第 11 刻盖升到顶，翻掌往前送，第 17 刻盖移到炉后）；封炉 `alchemy_lid_lower`（30 刻：双掌举到前上方搭住，第 7 刻盖动，往回引，第 12 刻盖正对炉口，翻掌朝下压到腹前、坐胯，第 18 刻盖落，第 20 刻封住）；开盖取丹 `alchemy_ding_take`（36 刻：左掌独自托盖过顶，第 10 刻盖升起、第 14 刻推开，举着不放，右手第 17 刻探进炉门拈丹，左掌压下，第 23 刻盖合，丹举到眼前看一眼收进怀里）；掀盖出渣 `alchemy_ding_fail`（30 刻：左掌急往上掀，第 9 刻盖起，第 10 刻炉门喷烟、手缩回，第 12 刻盖砸下，左小臂横过来掩住口鼻，右掌往前挡烟、往下压，左脚退一步，末帧站在后退一步的位置，声明 `unbalanced_windows`）。盖由宿主画，逐刻位置在 Brewing `pill_model/pill-v2-lv{2,3}-lid.json`。

流金剑上卷（2026-11-24 PA 侧接入三式六段，见规格 [绕](animation-specs/piglin_sword_wind_around.md)、[抖](animation-specs/piglin_sword_quiver.md)、[弹](animation-specs/piglin_sword_spring_back.md)）：绕 `piglin_sword_wind_around(_off)`（1.00 s，20 tick；`hit` 0.35）、抖 `piglin_sword_quiver(_off)`（0.85 s，17 tick；`hit` 0.30 / 0.40 / 0.50，依次点头、躯干、腿）、弹 `piglin_sword_spring_back(_off)`（0.60 s，12 tick；`hit` 0.25，只接被挡，反手横斩向前），都是 `mask: full`、优先级 24、淡入 0.10 s、淡出 0.25 s、`fpv: false`，主手版 `hand: main`、副手版 `hand: off`（剑在前手，另做关键帧，不是镜像），首帧、末帧等于 `stance_idle` 首帧，左主手由运行时整段镜像。三式都写 `upper_while_moving: true`：施放时不减速，走动中出剑腿听底层。绕和抖的刺出段用 `item_rotation` 绕持剑挂点转 58°，把剑身压到和前臂对线；弹是横斩，用原版握法。抖和弹声明 `impact_window`（`[0.24, 0.54]`、`[0.0, 0.32]`）。只交付资源与 `PlayerAnimationAction` 显式接口；宿主收到流金剑目录表现的 `START` 时播放、`STOP` 时停，按持剑手选主手版或 `_off` 版，接线待 Human。剑仓目录要配合改的：三条表现的 `presentation.id` 改成上面的 id，抖的 `recovery_millis` 改为 350，弹的表现改为 `at_millis 0`、打击改为打前方。

流金剑下卷的[缠](animation-specs/piglin_sword_coil.md)（3.35 s）与[流金](animation-specs/piglin_sword_molten.md)（1.15 s）各含主手和副手。缠一次播放到 3.00 s 的 `hit`，仅在 `draw` 阶段测量挥击。流金在 0.80 s 触发 `cast`，全段从战斗架势起播测量剑尖速度。两式使用战斗架势首末帧、移动上身遮罩和原版物品握法。

[泼金](animation-specs/piglin_sword_gold_splash.md)的主副手版均长 0.95 s，0.60 s 发出 `release`，消费物品由宿主执行。仅在 `splash` 段测量剑尖挥击。移动上身遮罩覆盖手指，选定手在放手后张掌再归架。

`AnimationPlayer` 的遮罩规则：原版上层（攻击、挖掘、使用等）在任何架势底层（含静止 `stance_idle`）、闪避、轻步、跃步和格挡上都只取 `upper`；
格挡、受击、调息、蓄力、僵直 `status_stagger`，以及索引写了 `upper_while_moving: true` 的条目，在静止 `stance_idle` 上整段生效，在移动架势底层、进出过渡、闪避、轻步、跃步或原版移动底层上只取 `upper`。

双前臂[抱架](animation-specs/guard_arms.md)从架势抬手 0.40 s，其后按 `loop_region: [0.40, 2.00]` 自由循环呼吸，宿主显式停止。[受击](animation-specs/guard_arms_hit.md)在其上播一次（5 tick），[放下](animation-specs/guard_arms_lower.md)在停止两层后播一次（6 tick）。三段同属架势覆盖动作，均为 `full`、`hand: main`、`fpv: false`，左主手整段镜像。保持优先级 15，受击与放下 16，无时间线事件。

持兵器的[横架](animation-specs/guard_weapon.md)、[受击](animation-specs/guard_weapon_hit.md)与[放下](animation-specs/guard_weapon_lower.md)沿用上述时钟、层级与移动遮罩。剑和斧共用肩、肘、腕的骨骼轨道，主手持物随挂点转到胸前，副手从下方承托。索引使用物品自身的显示变换，无额外 `item_rotation`。

层序为原版姿态 → 循环姿态 → 一次性／保持动作。只有动画实际包含、且在 mask 内的骨参与接管，缺失的通道继承下层。`upper` 包含腰、胸、头、双臂；`lower` 包含胯、双腿；单臂包含上臂至手指；单手手指只含该手拇指与两组手指。只有 `full` 可以改变 root。

`root` 目前有横扫 `door_breaker_sweep(_off)`（2026-10-30）、扫堂 `peddler_ground_sweep` 和不留行 `peddler_whirlwind`（2026-10-31）在用：只转 Y，位置按已转角绕转轴竖线平移补偿，着地转时转轴取转轴脚的踝竖线，使转轴脚的世界位置不动；转满后用跳变帧（pre ±360°、post 0°）换回 0°，末帧为 0，播完淡出不倒转。横扫主手版 0° → −360° 左转、副手版 0° → +360° 右转（1.35–2.60 s，绕左踝，2.65 s 换回）；扫堂只有主手版，0° → +360° 右转（1.60–2.80 s，绕右踝，2.82 s 换回），左主手由运行时镜像成左转；不留行只有主手版，两脚都离地时 0° → −360° 左转（2.85–3.43 s，绕起转时胯水平位置所在的竖线，3.50 s 换回），左主手镜像成右转。淡入淡出按欧拉角线性混合，起转后被打断时已转的角度会在淡出时倒转回去；运行时尚未做最短角度淡出。

左主手且 `hand != none` 时，交换左右骨与单臂、单手手指 mask，位移 X 反号，旋转 Y/Z 反号（镜像不是把旋转 X 反号）。`step_l` / `step_r` 事件同时交换。独立 `fpv` 手臂只取手臂骨，不继承 root、腰和胸的动画位移。

全身第一人称默认开启，可用客户端命令 `/kpa firstperson false` 关闭、`/kpa firstperson true` 恢复（当前客户端会话有效）。它在世界实体阶段复用第三人称渲染器、完整骨架和持物挂点，隐藏本地头、帽、头部装备及插入身体的箭/蜂刺，身体沿朝向略微后移；相机、碰撞和交互坐标保持原版。相机留在实体原位，所以这一通道里剪辑的根骨、胯骨**往前**的位移不作用到自己的身体（否则胸口会盖住镜头，如 `step_up`），往后、左右和竖直的位移照旧；第三人称和别人看到的不变，资源不用写字段。索引写了 `fpv_torso: false` 的剪辑在这一通道里不取胯、腰、胸、头轨道，两臂、持物挂点和腿照剪辑，视线层照常叠加。普通手臂和持物只绘制一次；地图及望远镜瞄准保留原版专用显示，身体仍可见。玩家持物在 `PlayerItemInHandLayer.submitArmWithItem` 入口统一处理，包含原版望远镜特例：全身第一人称瞄准不补画头部镜筒，第三人称使用同帧手掌挂点绘制一份。睡眠、死亡、旁观、游泳/爬行过渡、鞘翅和激流等特殊视角暂不启用全身通道，关闭时沿用原版及已有 `fpv` 手臂入口。

工具挥动 `mine_main/off` 采用 0.8 倍视觉时钟：默认完整循环由 4 tick 延长到 5 tick，急迫/挖掘疲劳仍按原版挥手时长缩放。连续挥手只推进同一游标，不随原版重挥回零；松手后从当前位置以相同速度完成剪辑收势。刷子及普通 `use_item` 的视觉时钟也乘 0.8；攻击、放置、弩装填和真实挖掘/使用判定不变，

`timeline` 的值是事件名或事件名数组，白名单为 `hit`、`release`、`step_l`、`step_r`、`cancel_ok`、`equip`、`cast`、`clap`。`cast`（法诀成形）与 `clap`（两掌相击）只作客户端通知，运行时不另做处理。`equip` 是穿戴动作唯一的层切换点：事件前隐藏对应盔甲层并渲染手中盔甲物品，事件后恢复盔甲层。胸甲、头盔、护腿和靴子均遵循同一约定；靴子层按左右腿分别隐藏。事件按播放时钟推进发送，跨帧、跨循环均不漏发；渲染取样不发送事件。这是客户端通知接口，不直接触发服务端伤害。

时间线白名单另含 `cork`（拔塞）、`sip`（啜饮）、`rub`（搓抹、搅拌）；三者只作客户端通知，声音仍由服务端播放。

暗器另加 `restock`（手里出现下一枚）、`gathered`（捻成三枚）：手里换哪个模型由出暗器的附属按这两个事件做，本模组不处理。

藤牌 `rattan_shield_{raise,hold,hit,lower}`（副手加 `_off`）：举起停在末帧，由调用方接 `hold`；`hit` 叠在 `hold` 上，播完自己停；`lower` 播完自己停。牌在哪只手就播哪一套，别镜像。见[说明](animation-specs/PROGRESS-shield.md)。

穿戴同步从当前进度恢复已经越过的 `equip` 所对应的内部显隐状态，不向公开事件接口补发历史回调。相同起点与请求 ID 的重复同步保留现有显隐状态；新播放才重新初始化。靴子依次恢复两侧：主手模板先恢复惯用手同侧，副手模板先恢复另一侧，左主手随骨架一起镜像；两次事件之间仍持有第二只靴子。

### 原版特殊状态循环（2026-10-26）

`VanillaAnimationScheduler` 在 `isSleeping()` 时播放 `sleep`（优先级 5、淡入淡出 0.30 秒），滑翔超过 4 tick
（与原版滑翔头部切换同一阈值）时播放 `elytra`（优先级 4、0.25 秒），骑乘时播放 `ride`（26.2 类人渲染与服务端均按 `isPassenger()` 判断）
（优先级 3、0.25 秒），三者互斥，均为 `full`、`hand: none` 自由时钟循环，状态结束时停止。资源在身体空间制作，
睡眠放倒、滑翔俯仰与倾斜、坐骑高度仍由原版渲染矩阵负责；骑乘与滑翔是底层，上层动作只取 `upper`。

### 攀爬（2026-10-26）

`onClimbable()` 且未着地、未骑乘时，调度累计实体竖直位移（格），以 `frac(累计)` scrub `climb`（`loop: true`，1.0 秒 = 1 格）；
下滑相位倒退，挂住不动时相位不变，着地或离开可攀爬方块即停止并重置。资源按“面朝梯子”制作，侧身或背对攀爬时手会抓空
（已知限制，不做朝向判断）。攀爬激活时 `attack*`、`mine*`、`place_block*` 只接管动作手臂（主手模板 `r_arm`、副手模板 `l_arm`），
其他上层动作仍取 `upper`。

### 游泳（2026-10-26）

水中泳姿（`isVisuallySwimming()` 且 `isInWater()`）时，调度按原版 `LivingEntity.calculateEntityAnimation` 同一公式每 tick 累计
`min(三维位移 × 4, 1) / 26` 作为相位并 scrub `swim`（`loop: true`，1.3 秒 = 原版 26 单位划臂周期）；陆地爬行不触发，保持原版。
资源在身体空间制作（头向 +Y），放倒与俯仰由原版矩阵负责。

### 视线叠加层（2026-10-26）

所有动作资源的头部旋转轨道都会覆盖原版视线。视线层修复此问题：启用时底层姿态去掉原版头部偏航与俯仰（保留潜行下移等枢轴位移），
各资源照常混合与俯仰补偿后，`LookLayer` 取原版 `head.yaw`（头相对身体，钳制到 ±50°）与 `head.pitch`（±90°，正值低头），
分别以 `t = (yaw + 50) / 100`、`t = (pitch + 90) / 180` 取样 `head_follow` / `head_follow_pitch` 并把面板旋转直接相加。
转到 ±50° 时头约 30°、胸 12°、腰 8°，俯仰 ±90° 时头 62°、胸 16°、腰 12°，合计等于原版角度；双臂随胸小幅反向。
睡眠、泳姿与爬行过渡、鞘翅、激流、死亡和独立 `fpv` 手臂入口不启用；望远镜、号角、持弩、拉弓已在头部补偿俯仰，此时只叠偏航；
饮用时俯仰层按 0.5 权重叠加。两段资源须同时存在并声明 `layer: look`，否则保持原版视线。服务端不发送视线层请求。
`peddler_mule_kick`（千里腿尥蹶，背对目标回头看）播放期间整段不叠视线层（`PlayerMeshRenderer` 按 id 判断，2026-10-31），头由剪辑自己转；开始、结束时视线层是直接关、开，不淡入淡出（已知缺陷，见 [PROGRESS-peddler](animation-specs/PROGRESS-peddler.md)）。

## Protobuf 控制协议 v1

唯一协议源为 [`src/main/proto/kizuna/playeranimation/v1/player_animation.proto`](../src/main/proto/kizuna/playeranimation/v1/player_animation.proto)，Protobuf 包名为 `kizuna.playeranimation.v1`。动画仓库维护字段、编号与语义；调用方固定本仓版本，从同一文件生成代码，不手写或另建平行 schema。几何、关键帧与播放参数继续由已有 JSON 提供。

服务端安装本模组后，通过 Fabric play 通道把 Protobuf 请求发给目标玩家本人和正在追踪该玩家的客户端；客户端处理后用 Protobuf `Result` 回报服务端。玩法侧在服务端主线程调用 `ServerPlayerAnimations`，不从客户端事件推导服务端伤害。Protobuf 解码本身不校验下列业务约束。

| 消息 | 字段与语义 |
| --- | --- |
| `PlayRequest` | `request_id`、`player_uuid`、`animation_id`，可选 `start_tick` 或 `normalized_progress`；后者对应客户端主线程的 `PlayerAnimations.scrub`，范围为 `[0,1]`。可选 `playback_rate` 只用于自由播放，缺省 1，有限值 `(0,1]`；可选 `playback_strength` 是这段剪辑的混合权重，两种播法都能用，缺省 1，有限值 `(0,1]` |
| `StopRequest` | `request_id`、`player_uuid`，以及 `target` 二选一：`animation_id` 停止指定动作，或 `all: true` 停止该玩家全部动作；对应 `stop` / `stopAll` |
| `Result` | 原样回传 `request_id`，用 `code` 表示处理结果；`detail` 是可省略的诊断文字，调用方按 code 分支，不解析文字 |

- `request_id` 必须是 1–128 个字符，由调用方在待处理请求中保证唯一。它用于关联结果；超过上限的无效请求返回空 ID，无法关联。不携带 `start_tick` 时，每次请求都重新播放。服务端同步携带 `start_tick`，同一次播放的补发沿用原请求 ID 与起点，客户端不会重置已经存在的同一实例；显式重播使用新 ID，旧实例淡出。
- `player_uuid` 是带连字符的标准 UUID 字符串，例如 `00000000-0000-0000-0000-000000000001`，指定被渲染的玩家。播放要求该玩家和动画已在接收客户端加载。
- `animation_id` 是 `player_anim_index.json` 中的 `id`，例如 `meditate`，匹配 `[a-z0-9_./-]+`；不是文件路径或完整 Bedrock 动画键。掩码、优先级、循环、淡入淡出、镜像及第一人称参数沿用索引和动画资源，不在消息里重复配置。
- `start_tick` 是目标玩家所在世界的非负总 tick，单位为 1/20 秒。服务端发送时设置；客户端只在起播时将世界 tick 映射为本地播放起点，之后按本地动画时钟推进，避免后来进入追踪范围的玩家从头看到循环动作。旧调用方不设置时从收包时刻开始。补发时跳过已经过去的时间线事件；`normalized_progress` 是原版状态 scrub 的互斥路径，收到后不使用自由时钟，连续同 ID 请求只更新游标。`PlayerAnimationAction` 目录中的一次性动作由服务端按资源时长自动停止并移出补发快照，结束已久的一次性动作也不再显示。目录外的自定义动作仍须显式停止循环、保持或一次性动作；返回 `OK` 表示该同步请求已处理。
- 停止必须显式选择目标；未设置 `target`、空 `animation_id` 或 `all: false` 均为无效请求，不能隐式停止全部。停止不存在或已经停止的动作仍成功，未建立播放器的玩家也视为无需停止；不会因此创建播放状态。
- `playback_rate` 使用字段 6；不能与 `normalized_progress` 同时出现。剪辑时间为真实经过秒数乘倍率，时间线事件与自然结束一同放慢，淡入淡出仍按真实秒。`ServerPlayerAnimations.play(player, action, rate)`、`playFrom(player, animation, startTick, rate)` 提供倍率入口；旧重载等价于倍率 1，且不写入该字段，保留原字节格式。服务端到期为 `startTick + ceil(naturalDurationTicks / rate)`，超出 tick 表示范围时饱和到最大 tick；补发保留原始起点与倍率并跳过历史事件。`/kpa_server play <player> <animation> [rate]` 可用于验证。实体字节入口暂不支持倍率。
- `playback_strength` 使用字段 7；和 `normalized_progress` 一起用时每次取样都可以换（长兵器左键拿它把送远的一段叠在近身的一段上，见 `LongSwings`）。它是**这段剪辑的混合权重**，乘在淡入淡出权重上：1 整段生效，0.5 停在底下那层姿势和剪辑姿势的正中间，时长、事件、自然结束都不变。只管画面，**不是伤害、格挡或判定的倍率**，玩法不要读它。用在首末帧和底层同姿势的叠加段上（挡一下的后坐），减半就是后坐减半；首末帧和底层不同的段调它会停在半路，别用。持物轨道仍按权重过半才接管，`item_states` 的段不要低于 0.5。服务端入口 `ServerPlayerAnimations.play(player, animation, rate, strength)`；旧重载等价于 1，且不写入该字段。补发保留原值。实体字节入口暂不支持。
- 一条可解码的请求处理后返回一个 `Result`；带 `normalized_progress` 的请求（scrub）除外，它每 tick 都可能发，客户端处理成功时不回 `Result`，服务端也不为它登记待回执；处理失败时照常回失败的 `Result`（并记客户端日志），服务端收到 `ANIMATION_NOT_FOUND` 或 `PLAYER_NOT_LOADED` 且该请求仍是登记的 scrub 时，在同一 tick 末把它原样重发给这个观察者，每 tick 至多一次，不等 20 tick 的刷新间隔。`OK` 表示播放已处理或停止已交给播放器；动画可能仍在淡入或淡出，不表示播放结束，也不表示服务端玩法成功。无效请求原样回传能取得且长度合法的 `request_id`，缺失或过长时为空。

| `Result.Code` | 数值 | 语义 |
| --- | --- | --- |
| `CODE_UNSPECIFIED` | 0 | 未设置结果，不能当作成功 |
| `OK` | 1 | 请求已执行，包含无需操作的停止请求 |
| `INVALID_REQUEST` | 2 | 缺少必需值、UUID / 动作 ID 格式错误或停止目标无效 |
| `ANIMATION_NOT_FOUND` | 3 | 播放时动画未成功加载 |
| `PLAYER_NOT_LOADED` | 4 | 播放时玩家未在客户端世界加载 |

通道为 `kizuna_players_animation:play`（S2C `PlayRequest`）、`:stop`（S2C `StopRequest`）和 `:result`（C2S `Result`）。Fabric 自定义载荷内直接存放 Protobuf 字节，不再嵌套长度前缀；消息上限 32 KiB。服务端以 Fabric 实体追踪范围确定接收者，并另发给目标玩家本人（`playForTrackers` 登记的动作除外，见下）；新追踪者在服务端 tick 末尾收到仍登记的动作及其原始 `start_tick`。停止动作从服务端登记状态删除。通道必需接通：正常握手最多等待 600 tick，期间保留待补发快照与回执；超时或接通后丢失通道报错并断开，不提供缺包运行路径。`Result` 仅记录客户端处理结果，不用于服务端玩法授权；网络接线没有 gRPC、客户端任意请求广播或权限协议。时间线 `hit` / `release` 等仍使用已有客户端事件接口。

服务端只保存每位玩家每个动作的最后一次播放请求，不读取客户端资源包，也不运行骨架。`PlayerAnimationAction` 目录中的一次性动作同时登记资源时长，到期后由服务端走统一停止协议并移除；循环、保持和目录外动作由玩法显式停止。补发保留最后一次调用顺序；不重建停止前的淡出实例。

自由播放仅在接收新请求时，用服务器 `start_tick` 与当前世界时间确定已播放秒数，再映射到客户端本地时钟。此后由本地 tick 与帧内插值推进，服务器世界校时不会拉回或跳过正在播放的姿态；同一请求 ID 和原始起点的补发不重新校准。暂停与冻结不推进本地时钟，换世界清理播放状态。玩家、生物、手持物和事件使用同一时钟。服务器仍权威决定施放、伤害和停止，不承诺低 TPS 时视觉事件与玩法结算逐帧一致。

原版状态驱动的 `normalized_progress` 仍按真实拉弓、挥手等状态更新；每次更新从当前可见姿态向新目标插值，更新边界不跳到目标，停止时冻结当前插值姿态。它不对自由播放的动作反复校时。

`ServerPlayerAnimations.play(player, id)`、`stop(player, id)`、`stopAll(player)` 必须在服务端主线程调用，返回本次请求 ID。`playForTrackers(player, action)` 给本人客户端已经自己播放的目录动作用：校验、登记、到期和补发同 `play`，但播放包、补发和这段动作的停止（到期停止和显式 `stop`）都只发给追踪者、不发本人；`stopAll` 仍发给所有人。同一动作之后再用 `play` 登记时恢复发给本人。`ServerPlayerAnimations.scrub(player, id, progress)` 在进度与上一次相同、且距上一次发送不满 20 tick 时不重发，返回上一次的请求 ID；进度变了立即发，进度一直不变时每 20 tick 重发一次，让清过播放表的客户端（例如资源重载）重新摆好姿态。`ServerPlayerAnimations.RESULT` 提供接收客户端与其上报结果（不含 scrub）；只接收发给该客户端且尚在 30 秒（600 tick）回执窗口内的请求结果。每个实际收到请求的客户端分别回应，不做全体成功聚合、自动重试或玩法判定；补发仍可产生原 ID 的新回执。无法解码的包记录错误并丢弃；可解码但业务字段无效的请求返回 `INVALID_REQUEST`。服务器不接收 C2S 播放／停止请求。管理员可用 `/kpa_server play <player> <id>`、`/kpa_server stop <player> [id]` 验证广播，权限等级为 2；已有 `/kpa` 命令仍仅用于本地预览。`ServerPlayerAnimations.animationIds()` 按索引顺序返回本模组自带 `player_anim_index.json` 中的全部 id，供服务端指令补全（`/kpa_server` 的 id 参数即取此列表）；资源包不影响它，播放请求也不据此校验，模组内缺少该索引时直接报错。

同一 v1 内只添加兼容字段；删除字段或枚举值必须同时 `reserved` 原编号和名称，禁止复用。新增必需语义或改变既有字段含义时升级包版本。未知字段可保留并忽略，未知结果码与零值不能按成功处理；未来新增的停止目标也不能在旧接收端退化成停止全部。

### 生成与分发

```bash
./gradlew generateProto protocolZip
```

构建固定使用同版 `protoc` / `protobuf-java` 4.36.2，Java 类型为 `dev.kizuna.playeranimation.protocol.pb.PlayerAnimationProtocol` 内的 `PlayRequest`、`StopRequest`、`Result`。生成代码位于 `build/generated/sources/proto/main/java/`，不提交；模组 JAR 内含生成类及 Protobuf 运行库。

`build/distributions/kizuna-players-animation-0.1.0-SNAPSHOT-proto.zip` 包含本仓的唯一协议源文件、`descriptors/player-animation-v1.desc` 与 MIT License；`./gradlew build` 同时生成此包。调用方可以只消费该包，从中生成所需语言的类型，无需依赖 Minecraft 客户端。Java 调用方若直接依赖本模组已有类型，就不要再次生成同名 Java 类。

## 实体字节入口 v1

唯一协议源为 [`entity_animation.proto`](../src/main/proto/kizuna/playeranimation/v1/entity_animation.proto)，Java 类型为 `dev.kizuna.playeranimation.protocol.pb.EntityAnimationProtocol`。Fabric entrypoint 名为 `kizuna_player_animation`，类型为 `dev.kizuna.playeranimation.api.PlayerAnimationHost`，唯一操作为 `byte[] exchange(byte[] payload)`。调用方只依赖此接口及生成协议，不引用 PA 的渲染、骨架或播放器实现。入口必须在客户端初始化完成后、客户端主线程调用。

| 操作 | 字段与行为 |
| --- | --- |
| `RegisterGeometry` | `geometry_id`、UTF-8 `geometry_json`、`entity_types`，以及可选的 `overlay_geometry_id`。同一 JSON 中的本体与外层共享骨序和枢轴；完成校验后按实体类型替换绑定。玩家仍使用原有玩家模型。 |
| `RegisterLayer` | `texture`、`geometry_id`、UTF-8 `geometry_json`、`body_geometry_id`（一份或多份）。登记穿在生物身上的一件（鞍、笼头）：渲染层凡是经原版 `renderColoredCutoutModel` 用这张贴图提交的，改画这份几何，跟着本体这一帧的骨走；每块只跟自己那根骨，不在关节处揉弯。每件一张贴图，能叠任意几件；哪只穿哪几件由附属自己的渲染层决定。本体都要先注册，骨架相同、枢轴逐根一致，有一份对不上就整条回 `GEOMETRY_INVALID`。没登记的贴图照旧画 `overlay_geometry_id` 那层。画的时候本体枢轴对不上（换绑了别的几何），这件不画并记一次日志。 |
| `BindGeometry` | `entity_id` 与 `geometry_id`：让单个实体改用一份已注册的几何，优先于按实体类型的几何（剧情里换成人形模型的村民一类）。`geometry_id` 必须注册过，否则回 `GEOMETRY_INVALID`；为空表示解除。绑定按客户端实体 ID 记，实体卸载时由调用方解除，断线时全部清掉。 |
| `Play` | `entity_id` 是当前客户端世界的运行时实体 ID；`animation_id` 引用已加载索引；`start_tick`、`normalized_progress`、`loop`、`playback_rate`、`lane` 均使用 presence。目标须为已加载玩家，或已注册几何的已加载生物。 |
| `Stop` | `entity_id` 加 `animation_id` / `all: true` 二选一；缺少目标、空动作名、`all: false` 返回无效请求。停止不存在的状态仍成功，不创建播放器。 |
| `Clear` | 立即移除指定实体的客户端播放状态；用于卸载清理，不保留停止淡出。 |
| `Automatic` | 客户端本地选择的 `base_animation_id` 循环与可选 `action_animation_id` / `action_progress`。只适用于已注册生物；进度为有限 `[0,1]`。同名底层不重启，换动作沿用资源淡入淡出。自动层从中立骨姿态取样，显式 `Play` 在其上混合，结束后自然露出自动层；`Stop` 只停止显式动作，`Clear` 同时清理两层。此操作不通过网络发送。 |

`entity_types` 按 Minecraft `ResourceLocation` 规范化；省略命名空间时使用 `minecraft`，例如 `zombie` 与 `minecraft:zombie` 绑定同一实体类型。注册会先校验全部类型，再替换绑定，失败不会留下部分映射。

`lane` 是接力道的名字，只用于生物，不能为空白，也不能与 `normalized_progress` 同时出现。同一实体、同一条道上一次只有一段：新的一段按自己的淡入时长从上一段当时的姿势转过去，盖满以前上一段不退，不用另发 `Stop`；一次性剪辑播完停在末帧等下一段或 `Stop`，最多等 2 秒，再没人接就淡回底层。新的一段已经接上以后，再来停上一段的 `Stop` 不起作用。旧版 PA 不认识这个字段，会当没写处理：两段各自淡入淡出，上一段要靠 `Stop` 停；所以发送方在接力的 `Play` 后面照旧补一条停上一段的 `Stop`，新旧两端混着连都能播，只是旧客户端换段时仍会抽一下。一串首尾相接的片段（坐下 → 坐着 → 手势 → 坐着）走同一条道；不写 `lane` 时各段自己淡入淡出，两段交接的 0.2 s 里会透出底层姿势。接力和淡回底层时旋转走最短的弧，剪辑之间欧拉角差半圈、整圈的等价写法不会甩一圈。自动层换底层循环（走、跑、站）也走接力。

`normalized_progress` 范围为有限的 `[0,1]`，存在时优先使用 scrub，忽略自由时钟的 `start_tick` 和 `loop`。否则 `start_tick` 使用世界总 tick（1/20 秒），调用方提供非负起点；缺省时从当前时刻重播。携带起点时，同一动作、请求 ID、起点的补发不重置现有实例，并跳过过去的时间线事件。`loop` 缺省沿用资源，显式 `true` 为重复，显式 `false` 为一次播放，二者不能与“未设置”混淆。`request_id` 用于关联响应与带起点补发；此入口不沿用玩家网络协议的非空 ID 校验。

每次调用返回 `EntityAnimationResponse`：正常解析的业务响应回传 `request_id`，`detail` 只用于诊断。非法 protobuf、线程错误和入口捕获的参数异常可能返回空 ID。

| Code | 数值 | 含义 |
| --- | --- | --- |
| `CODE_UNSPECIFIED` | 0 | 未指定，不能视为成功 |
| `OK` | 1 | 注册或播放控制已处理，不代表播放结束 |
| `INVALID_REQUEST` | 2 | 非法字节、线程错误、缺少操作、进度无效、未注册几何或停止范围无效 |
| `GEOMETRY_INVALID` | 3 | 几何解析、实体类型或本体与外层绑定校验失败 |
| `ANIMATION_NOT_FOUND` | 4 | 动作未加载 |
| `ENTITY_NOT_LOADED` | 5 | 播放目标未加载或不是 LivingEntity |
| `UNBOUND` | 6 | PA 客户端处理器尚未绑定 |

实体几何沿用 `format_version: 1.12.0`、完整固定骨名和父子关系，共 24 个可见骨、root 与两个物品挂点；root 和挂点不带盒。玩家几何继续要求 64×64 及原有外层厚度；实体几何允许原版纹理宽高与 dilation，UV 仍必须在纹理边界内。实体 cube 可附 `part`（原版子部件路径）、`inflate_origin` / `inflate_size`（切段前完整盒的膨胀边界）、`rotation` / `pivot`（静态子部件旋转）。这些扩展用于保留鼻子、耳朵、袍子、帽沿和逐面 UV；不改变动画骨层级。可见骨不强制拥有玩家式内外两层。

PA 用同一帧采样矩阵绘制实体本体、标准 `RenderLayer.renderColoredCutoutModel` 覆盖层、原版盔甲与手持物。本体及覆盖层材质仍由原版 renderer 选择，覆盖层可用独立几何，部件显隐沿用原版模型。没有生物播放状态时保留原版渲染。玩家调用仍走玩家播放器、装备显隐和 `PlayerAnimations.EVENT`；生物使用独立实体播放器，不发出玩家事件，卸载和世界切换清理状态。

26.2 的幼年生物使用独立的模型层级、UV 与缩放，不能套用注册的成年生物几何。幼年生物保留原版本体、职业层和装备绘制，成年后恢复 PA 动画；接管判断使用当前帧年龄状态，不使用渲染器上一次提交留下的模型实例。

此入口是进程内调用，不实现服务端同步。Mobs Addon 负责自身 S2C 通道、追踪补发、停止与卸载清理；网络载荷上限由附属控制为 32 KiB，资源注册不经此网络通道。附属的 PA 响应只记入客户端日志，没有服务端结果回执。附属直接从 `-PkpaDir` 指向的 PA 唯一 proto 生成协议；当前使用本地 `0.1.0-SNAPSHOT` 构建，尚未声明已发布的固定版本。字段演进继续遵守 v1 兼容与编号保留规则。

## 挂点与范围

`r_item` / `l_item` 的精确 pivot 由几何交付；运行时叠加挂点的父级变换与原版第三人称物品 display。位置仍需 `calib_item` 在游戏中校准，不把推算值标为验收完成。

当前交付的 pivot 按 1.20.1 原版 `ItemInHandLayer` 和 `PlayerModel.translateToHand` 推算：原版在手臂局部空间依次做 `Rx(-90°)·Ry(180°)`，再平移 `(±1/16, 0.125, -0.625)` 格；换算到手臂枢轴相对的像素偏移（模型空间 Y 向下）为 `(∓1, 10, -2)`，即右臂 `(-1, 10, -2)`、左臂 `(1, 10, -2)`。细臂持物还会先将右臂枢轴向内移 0.5 像素（左臂镜像），该修正只用于持物，不改变骨架肩枢轴。模板坐标（Y 向上）下 `r_item`：粗臂 `(-6, 12, -2)`，细臂 `(-5.5, 11.5, -2)`，左侧 X 取反；Bedrock 导出后右侧 X 为正。原版持物姿势为 `pitch*0.5 - 0.31415927` rad，即上臂向前 18°。挂点与原版持物矩阵通过自动化对照，游戏内视觉校准仍待执行。

当前实现玩家皮肤、外层开关、第三人称动画、手持物、全身第一人称与独立 `fpv` 手臂播放；Vanilla 盔甲保留原版材质与渲染生命周期，顶点使用身体同一帧的多关节蒙皮，并由动作资源提供穿戴姿势。双手动作的物品矩阵取 `r_item` 与 `l_item` 两挂点的世界位置中点，只渲染一次，避免左右各画一件。穿戴动作按 `equip` 事件隐藏和恢复装备层，事件前物品从对应主/副手挂点开始，双手阶段切换到两挂点中点。披风、自定义 3D 装备分骨与旧 PlayerAnimator 动画转换仍不在范围内。

Vanilla 盔甲适配约定：从原版内、外层模型的绑定几何读取面、厚度与归一化 UV，按像素细分；以未膨胀位置选择现有皮肤分段骨并复用蒙皮权重。逐帧只读取身体同一次渲染的骨骼矩阵，皮革染色及覆盖层、纹饰与附魔光效共用该网格。头盔保持刚体，袖子、胸腰和腿靴跟随对应关节；细臂仍使用原版四像素宽的盔甲袖子，肩高对齐细臂骨架。穿戴事件、第一人称头盔/手臂显隐及未播放动画的非玩家实体渲染保持各自既有规则。几何缓存随资源重载清空；不新增盔甲动画、独立骨架或材质注册表。此约定限于 Vanilla 盔甲，不承诺任意自定义装备模型；实际弯折厚度仍需游戏内验收。

细臂挂点的 0.5 像素内移是零姿态位置。原版 `translateToHand` 在手臂旋转前修正肩部位置；运行时在原版底层姿态中将偏移差值转换回挂点局部空间，后续整体、胸部、前臂和手腕动画都带动它，避免肩部绕 Y/Z 旋转后出现偏差。该修正只作用于挂点，不移动皮肤网格。

## 验收状态

服务端同步于 2026-10-14 使用一个独立 Fabric 1.20.1 服务端和两个真实 Fabric 客户端验证：目标本人和范围内观察者播放／停止成功并回传 Protobuf 结果；观察者移到 1024 格外后不接收新动作且清空卸载实体的播放器；重新进入范围恢复已登记动作；未知动作返回 `ANIMATION_NOT_FOUND`；换维度清理双方状态。48 项自动化测试通过，含原有动画／模型测试、协议字节格式、输入边界、补发进度、重播优先级及历史事件抑制。未覆盖真实公网延迟、跨版本客户端或大量玩家压力测试。

截至 2026-11-07，打包包含粗臂、细臂骨架模板、64×64 调试皮肤 `models/player_debug_skin.png`
和 158 段索引动画，包括千里腿、行矢、五脏诀、四段矛动作、行药诀与炼药九段（2026-11-08 接入，尚未进游戏验收）和药刀两段（2026-11-10 接入）。旧聚合动作文件已移除，
动画均由 classic `.bbmodel` 分段导出并通过一致性检查。双体型数值门禁与 Java 回归通过。

26.2 客户端验收覆盖矛主副手与左惯用手、持矛生物、弩装烟花、五脏诀双体型、
弓弩与重锤握位、收纳袋第一人称倒出，以及四种新坐骑的乘客挂点。PA 客户端 34 项通过，
Mobs 客户端完成 167 张整帧采集和自然施放检查；截图按上述项目抽查。
新坐骑检查的是静态乘客挂点，尚未覆盖鹦鹉螺水下游动；本轮未重做公网多人验收。

细臂肩枢轴保留既有资源。临时改为 26.2 原版肩高后的矛、弓、弩与锐金动作双体型门禁通过，
既有骨架游戏画面抽查未发现需要改动的错位。这是抽样对照，不表示全部动作均在新枢轴下实机验收。

`walk` / `run` 已检查骨骼 UUID、循环首尾、导出数据一致性，并在 Minecraft 客户端预览屏中使用实际动画播放器与蒙皮渲染器录制 Steve 的三视角动图。2026-10-21 完整世界验收确认 Human 运动观察器按实际输入自动切换行走、疾跑和停止，持续运动沿用同一播放请求。位置包间隙采用两 tick 停步确认，第三个静止样本才停止动作。

`meditate` 已检查循环首尾、导出一致性和双体型运行时采样：骨骼矩阵有限，root 与腿部稳定，含外层的网格不穿地；同样使用 Minecraft 预览屏录制三视角动图。前臂去除轴向扭转后的 GIF 视觉预览已获用户确认通过。2026-10-21 完整世界验收确认正式吐纳驱动外世界打坐、开脉光迹附着骨架、转头保持吐纳，以及实际移动先正式结束吐纳再切行走；逐帧盘腿关节和挂点校准仍待完成。

上述 26.2 画面来自 Linux 游戏客户端；Windows 原生第三人称录制及全动作双客户端逐段验收另记。

生人平和待机与手势（2026-12-05 资源接入，见[总览](animation-specs/PROGRESS-npc-calm.md)）：垂手站 `calm_hands_down`（循环 12.0 s，是其余各段的锚点：首末帧都落在它的首帧上，不再接 `stance_idle`）；站姿 `calm_<姿态>_enter`、`calm_<姿态>`（循环 12.0 s）、`calm_<姿态>_exit`，姿态为 `hands_behind`、`akimbo`、`arms_folded`、`belt`、`sleeves`（进入 0.55–0.62 s、退出 0.50–0.57 s，各自的时长以索引为准）；进出打斗 `calm_guard_up`（0.45 s，垂手站 → `stance_idle` 首帧）、`calm_guard_down`（0.70 s，反过来）；手势 `gesture_<名>`（1.0–4.7 s，首末帧都是垂手站首帧，末尾 0.3 s 停稳）。每段都有村民骨架版（`_robed`），只给一种骨架演的角色只出那一种（人物卡角色只出玩家版，鬼市、村钟、给卷的村民只出 `_robed`）。全部 `mask: full`、优先级 6、`hand: main`、`fpv: false`；循环 `loop: true`，其余 `hold_on_last_frame`。站姿循环按站立口径查地面和重心（`analyze_animation.py` 的 `CALM_LOOP_IDS`）。谁在什么时候播由 PA-Mobs `MobIdlePoses` 决定，时长从本索引读。

白苇馆拜师（0.1.2，见 [PROGRESS](animation-specs/PROGRESS-baiwei.md)）：关泊声 `gesture_guan_accept_card`、`gesture_guan_decline_card`、`gesture_guan_approve`、`idle_guan_watch`（循环 4.0 s，带 `_enter`、`_exit`），以及 `gesture_guan_correct_wrist`、`_correct_stance`、`_receive_blade`、`_slow_palm`、`_give_copy`、`_hang_plate`、`_farewell_pupil`；执事 `gesture_steward_address`、`_note`、`_doubt`，优先级 6、`fpv: false`，一次性的末帧保持；玩家 `pupil_present_card`（40 tick）、`pupil_bow_master`（70 tick）、`pupil_offer_incense`（100 tick），优先级 24、`fpv: true`，播完即停。全部 `mask: full`、`hand: main`，只有玩家骨架版。时间线：收帖 `grab` 0.60、`release` 2.70；递帖 `step_l` 0.72 / 1.88、`release` 1.34；拜师礼 `step_l` 1.60 / 3.12。 给抄本 `equip` 0.80、`release` 2.45；挂名牌 `release` 1.30；上香 `release` 3.72。

比武围观（0.1.2，见 [PROGRESS](animation-specs/PROGRESS-onlook.md)）：`idle_onlook_crane`（循环 6.4 s）、`idle_onlook_tense`（循环 5.6 s），各带 `_enter`、`_exit`；`gesture_onlook_clap`、`_hail`、`_approve`、`_flinch`、`_shield`、`_point`、`_lean`、`_groan`、`_mimic`。玩家版和 `_robed` 各一份，`mask: full`、优先级 6、`fpv: false`，一次性的末帧保持。时间线：拍掌 `clap` 0.56 / 0.82 / 1.06 / 1.28 / 1.50；拍腿 `clap` 0.62。
