# 神兵待机动作进度

更新：2026-12-24。样板六段的正式版（SOMA）已过门禁，粗臂、细臂都过，已导入 PA 索引和 `weaponidle` 分组，触发写好了；**还没跑过 GameTest，还没有游戏内实拍，用户还没验收动作**。任务书 `handoff/i5-c4-c8-work/WEAPON-IDLE-TASK.md`、`handoff/i5-c4-c8-work/MODEL-INTEGRATION-TASK.md`（C 线），全部 47 段的清单 `handoff/i5-c4-c8-work/weapon-idle/LIST.md`。

制作：MotionBricks 流程的 `scripts/weaponidle_actions.py`（设计数据）、`scripts/author_weaponidle_pa.py`（逐帧解算、SOMA 微动、兵器轨迹换算、写 `.bbmodel`），产物进 `weaponidle` 分组。

| ID | 动作 | 时长 | 兵器 |
| --- | --- | --- | --- |
| `weaponidle_sword_flourish` | 挽剑花：右前侧一圈，小臂翻过来在身前反着一圈，竖剑一顿，放下 | 3.6 s | 掌指间转 |
| `weaponidle_sword_toss` | 抛接：掂两下，沉膝抛起，剑翻一整圈，接住卸力，放下 | 3.1 s | 空中 0.84–1.70 s，抛的面往外斜 32° |
| `weaponidle_sword_form_one` | 剑·练功第一套：提剑起势，左弓步平剑慢刺，坐回转腰横抹，提膝独立架剑，落步收势 | 8.2 s | 一直在手 |
| `weaponidle_saber_spin` | 指间转刀：往上连转一圈半停成反握，再转回正握 | 3.6 s | 掌指间转 |
| `weaponidle_spirit_orbit` | 有灵·绕身一圈：离手浮起，右、前、左、后绕一圈，归手 | 5.8 s | 离手约 0.6–5.2 s |
| `weaponidle_spirit_hover` | 有灵·悬肩轻颤：竖着升到右肩外，颤两阵，第二阵朝人歪一歪，归手 | 5.2 s | 离手约 0.6–4.6 s |

把玩类其余段的设计在 `scripts/weaponidle_play.py`，离线先铺：剑、刀各两段，短兵、重兵、枪棍、弓各三段已写出粗解（15 帧），60 帧门禁在跑、弓三段还没排；软鞭、扇各三段等有模型再写。弓的「空拉试弦」改成「拨弦听声」：动作层换不了拉开的弓模型，弦动不了。

全部 `mask: full`、优先级 6、淡入 0.20 s、淡出 0.25 s、`hand: main`（左主手整段镜像）、`fpv: false`、不保持末帧；首末帧等于 `calm_hands_down` 首帧。

## 兵器怎么离手

不加道具骨，用索引现有的 `item_offset`、`item_rotation`：

1. 设计里直接给兵器在世界里的握心位置、刃尖朝向、刃口朝向（抛接是抛物线，绕身是圆轨道，悬肩是一点加轻颤）。
2. 解完全身以后，逐帧除掉手上挂点的位置和朝向，得到挂点局部的平移和旋转，30 Hz 一键。两键之间运行时走 smoothstep，30 Hz 的键在 60 Hz 的采样点上正好是中点，看不出停顿。
3. 转满整圈的在末键前 0.01 ms 换回零，淡出时不会倒转一圈。
4. 被打断时挂点随这一层淡出，兵器用 0.25 s 收回手里。

转刀和剑花的转面不跟着腕子翻：腕拧不到那么开，手指松着让它转，转面让到拳前 3.2 像素，刃才不从小臂里过。

## 检查

- 门禁 `scripts/analyze_animation.py`（粗臂、细臂），兵器轨道算在里面。
- 刃穿身：`handoff/i5-c4-c8-work/weapon-idle/work/film.py check`，拿乙组定稿的剑、刀实物长度沿刃取点，逐帧查有没有进身体方块。

## 触发

`server/WeaponIdle.java`，服务端判断，照常发给追踪者，旁人看得见。

- 主手兵器在物品标签 `kizuna_players_animation:weapon_idle/<sword|saber|dagger|heavy|pole|bow>` 里，站定 6 秒，随机播一段这一类的；播完重新数 6 秒，再多歇 0–6 秒，不连着播同一段。
- 有灵另看标签 `weapon_idle/spirit`。标签缺省是空的，由出兵器的附属（Forge 仓）填；认没认主由它在 `WeaponIdle.GATE` 里答。
- 挪动、换兵器、出手、挨打、使用物品、潜行、骑乘、下水、离地、开着界面，或别的优先级不低于 6 的全身、上身剪辑在播，立刻停。出手、挨打以后 10 秒内不播。
- 用到另一只手的段，那只手占着东西就不选；手伤、重伤、身体素质的快慢和玩家的开关，由各附属从 `WeaponIdle.GATE` 返回速率（0 不播）。**还没有人接。**
- 剪辑按 `weaponidle_<类>_` 前缀归类，新导入一段不用改代码；要用左手的在 `OFF_HAND` 里登记。

导入：`python3 <MotionBricks>/scripts/import_weaponidle_pa.py --pa <本仓> <段名…>`，只导正式版。再补 `clips-outside-action-catalog.txt`、`build.gradle` 的门禁名单、`humanoid-snapshot.txt`。

实拍：`KPA_WEAPONIDLE_FRAMES=<目录>` 跑客户端测试，`FamilyReviewRecording` 逐刻出正面、侧面的帧。乙组的折铁长剑、流云雁翎刀只放在 clientTest 资源里，不进正式包。

## 还没做

NPC 用（名宿、武师、镖师），抛接高度随力量、爆发变（现在只有整段快慢能变），练功的时间线钩子，`GATE` 的伤势、素质、认主、设置开关。

## 四只鞘拔、收（12-24 加急，排在把玩前面；还没导入）
- 设计：MotionBricks `scripts/sheath_actions.py`（八段加腰上系鞘、解鞘两段 `hip_sheath_don`、`hip_sheath_doff`），解算仍走 `author_weaponidle_pa.py --only <id>`。鞘的绑定数在 weapon-idle/work/sheath-bind.json，由 `scripts/sheath_bind.py` 写出。
- 看片和穿身：weapon-idle/work/`sheathfilm.py quick|check`；60 帧解算加门禁：`kz-bg -- ./sround.sh <id…>`，结果 `sheath1.log`、`gate-<id>.txt`。
- 剑在鞘里到手里的过渡全靠 `item_offset`、`item_rotation`；`equip`（拔）、`release`（收）是剑换手的一刻。索引里 mask full、upper_while_moving、priority 18（系解 14）、fpv false，导入时补。
- draw_ticks 填整段刻数（round(秒数×20)：27、31、26、29），stow_ticks 填 release 刻；改了时长要同步 opus-smith 那一节。
- 收剑的触发由 opus-bs3d-accessory 做（stow_animation、stow_ticks）；登记刻数在 orch-msgs/opus-smith.md、opus-anim-weaponidle.md 末节。
- 07:50：粗解看过，刃斜穿鞘壁已改成顺鞘滑（`railed`，检查工具报「戳穿鞘壁」「离手心」）；背上两只胳膊短，刃从鞘侧甩出，约两帧。腰上系解看过可以。
- 08:30：出鞘转法重写（`swung`，一条平滑曲线），换手前后轨迹定住；十段 60 帧门禁在排，结果 `sheath3.log`、`sheath2.log`。draw 长度：坠星 1.65 秒、荧惑 1.40 秒（33、28 刻），登记数要在过门禁后一次更正。
- 把玩 16 段：过 8 段（hide、heft、thumb、shoulder、knuckle、nails、rest、level；nails 过后又改过，要复跑）；没过 8 段：listen、swap 已改待跑，pole_spin、pole_lean、bow_pluck、bow_smooth 待跑，pole_orbit（转速 1207）、bow_spin（转速 2131）还没改。拔收交付后再排。
- 09:10：十段 60 帧粗版门禁全过；`sheathfinal.sh` 在跑正式版，全过自动出片到 mp4/sheath/（`sheathfinal.log`、`sheathfilms.log`）。定稿刻数：draw 29、33、32、31，stow 25、28、24、28（铁箍、坠星、荧惑、潮骨）。
- 下一步：复看八张图（sheath-quick.log）改姿势 → 过门禁 → 正式版（MODE=" "）→ 单条 mp4（双视角，常速两遍加慢放）和带字卡的总片 → 导入（bbmodel 组、索引、AnimationSetContractTest、clips-outside-action-catalog、build.gradle 门禁单、humanoid-snapshot）→ 和待机六段同一趟客户端作业。

### 鞘：正式版出来以后照做（09:20 写）
1. `sheathfinal.log` 要有 20 行 PASS；`mp4/sheath/` 抽帧看过再交。没过的改 `sheath_actions.py` 后单跑 `MODE=" " ./sround.sh <id>`。
2. 导入：`cd ~/Code/MotionBricks-Intergrate-Test && .venv/bin/python scripts/import_weaponidle_pa.py --pa ~/Code/wt-pa-weaponidle --group sheath <十个全名>`。
   分组、门禁单、AnimationSetContractTest、UpperWhileMovingTest、clips-outside-action-catalog 都已加好十个 id，**没导入前单测会红**。
3. `bash weapon-idle/work/jc2.sh`（改成跑 HumanoidSnapshotTest、AnimationSetContractTest、UpperWhileMovingTest、SwingWindowsContractTest）；快照照规矩更新，只许多行不许改行。
4. 提交客户端作业：`KPA_WEAPONIDLE_FRAMES=<handoff 下的目录> kzq submit … client ~/Code/wt-pa-weaponidle animation`，录像单已含待机六段和拔收八段。鞘和剑同框的实拍在 Forge 树拍（opus-smith）。
5. 交付：handoff/orch-msgs/opus-anim-weaponidle.md 写一节，inbox 一行，发 Orch。

**12-24 11:57**：上面第 1 到 3 步做完，离线片已交。作业 1224-115659-jn（客户端实拍，帧在 weapon-idle/ingame）、1224-115700-dt（WeaponIdleGameTest）。回来后：看帧，拼 mp4，删帧，交 Orch。其间接着修把玩 8 段（没过门禁的，见「把玩」一节），修好导入后整仓 test 只跑一次。

**12-24 12:18**：把玩 16 段粗版门禁全过，枪棍、弓六张姿势图看过。`weapon-idle/work/playfinal.sh` 在出正式版和 mp4（playfinal.log、playfilms.log，总片 mp4/weaponidle_把玩总片.mp4）。
下一步：等 1224-115659-jn、1224-115700-dt 都跑完再导入（别在作业用树时改树）：import_weaponidle_pa.py --pa <树> <16 个去前缀的段名>；build.gradle 门禁单、AnimationSetContractTest、clips-outside-action-catalog、WeaponIdle 的分类表、FamilyReviewRecording、快照都要加；跑 jc3.sh；再交整仓 test 一次和第二趟客户端实拍。
orch 11:59：鞘的三处毛病先不修，等实拍再定。

**12-24 12:31**：playfinal.sh 排队时被内存保护停掉，没开始算；已问 orch，放行了再跑（`playfinal.sh` 从头跑一次即可，后台起）。窗口已 kzq park。醒来先看是实拍结果还是 orch 放行：实拍 → 帧在 weapon-idle/ingame，拼 mp4 交 Orch；放行 → 跑 playfinal.sh。

## 12-24 12:36 把玩正式版已放行重起
- orch 12:34 放行；`work/playfinal.sh` 在后台跑（解算 → 自动写 inbox「1500 已放开」→ 出片 → 总片）。日志 playfinal.log、playfilms.log。
- 再被内存保护停：不自己重起，写 inbox 问 orch。
- 跑完：抽帧看片 → 等 1224-115659-jn、1224-115700-dt 都结束再导入 PA → jc3.sh → 整仓 test 一次。

## 12-24 主线 e7922d7 的新门禁 weapon_body（兵器不穿头和躯干）
- 挪基时（两个作业都结束后，stash -u → ff-only → pop）要在 WEAPON_PREFIXES 登记：weaponidle_heavy→mace，weaponidle_pole→staff，weaponidle_{sword,saber,spirit,dagger}→sword，四只鞘 *_sheath→sword；弓不登记。撞车文件：build.gradle、bbmodel_store.py、索引、AnimationSetContractTest、humanoid-snapshot。
- 量过：只有坠星拔、坠星收、荧惑收不过，都是剑不在手的时刻，误报。已问 orch 能不能让门禁只量在手时段；没点头前不改公用脚本。
- 把玩 16 段那次读的可能是粗版，正式版出齐后再量一遍。

## 12-24 14:02 本树已在 e7922d7 上，答 R2「可进」，之后不再改本树
- 真门禁 16 段全过，本机单测 37 条全过，反向用例全过。GameTest、整仓、实拍没跑到。
- 把玩 16 段不在本树：R2 合进主线后，从新 main 开新树再导入。
- 检查一律走 kz-bg，一次一个（analyze_animation.py 实测 1654 MB，本机单测 1174 MB）；全库检查归 opus-batcher。
