# 山狼十三段（四足骨架）

全部是 `rig: quadruped`、`mask: full`、`hand: none`、`paws: true`，骨架用 `models/quadruped/mountain_wolf.bbmodel`（`rig_model`）。
几何由野兽附属 `Kizuna-Meridian-Wild-Beasts-Addon` 登记成 `geometry.beast.mountain_wolf`，PA 这里只放骨架和剪辑。
作者脚本：`handoff/i5-c4-c8-work/wild-beasts/wolf/`（循环 `clips.py`，一次性 `shots.py`，收进来用 `import_pa.py`），门禁：`scripts/analyze_quadruped.py`。

| ID | 动作 | 时长 | 窗口 | 要点 |
| --- | --- | --- | --- | --- |
| mountain_wolf_idle | 站·张望 | 循环 | — | 四脚站定，头慢慢左右看，耳朵单侧转动 |
| mountain_wolf_sniff | 站·嗅地 | 循环 | — | 低头贴地嗅，鼻子一下一下点 |
| mountain_wolf_walk | 走 | 循环 | 步速 0.9 格每秒 | 四拍，脚依次落地 |
| mountain_wolf_trot | 小跑 | 循环 | 步速 2.5 格每秒，两段短腾空 | 对角腿成对 |
| mountain_wolf_run | 奔 | 循环 | 步速 5 格每秒，两段腾空 | 腰背一弓一展，后脚越过前脚 |
| mountain_wolf_stalk | 低伏逼近 | 循环 | 步速 0.6 格每秒 | 肩胛耸起、肚皮贴低，头压到背线以下，盯着前方 |
| mountain_wolf_pounce | 扑咬 | 1.5 s | 失衡 0.38–0.47，爆发 0.45–0.53，腾空 0.46–0.84，打击 0.62–0.86 | 蹲低后坐，后腿一蹬窜出；前爪往前探、嘴张开，着地同时合嘴，咬住往回带 |
| mountain_wolf_rend | 撕扯 | 1.7 s | 打击 0.40–1.12 | 咬住后沉胯往回拽，头左右猛甩四下，一下比一下大，最后往右上扯开 |
| mountain_wolf_howl | 嚎 | 3.5 s | — | 低头吸气，颈一节节仰到鼻子朝天，耳贴平，喉头颤着长嚎 |
| mountain_wolf_land | 扑空落地收势 | 1.0 s | 腾空 0–0.10 | 前爪先到，后腿甩到右边刹住，压低拧头找人，站起抖耳 |
| mountain_wolf_hurt_l | 左边挨打 | 0.6 s | 爆发 0.02–0.10 | 身子往右一让，头拧回左边龇牙，左前脚点一下 |
| mountain_wolf_hurt_r | 右边挨打 | 0.72 s | 爆发 0.02–0.10 | 右后腿软下去，屁股往左甩，头埋低再甩开，夹尾 |
| mountain_wolf_death | 倒毙 | 1.8 s，停在末帧 | 倒地 0.52–1.20 | 前腿先软跪下，身子往左歪倒，上面两条腿弹一下，头最后搁地 |

左右挨打是两套不同的反应，不是镜像。

## 门禁里为它加的几项（旧条目不写就不受影响）

- `ground_speed_px_s`：走跑循环写原速时地面后退的速度，脚打不打滑按后退的地面量，重心按一整圈里的落脚面量。只给循环。
- `paws`：爪足的踝背屈上限 52°；不写按蹄，35°。
- `rig_model`：用 `models/quadruped/` 下哪一份骨架，不写是劫掠兽。
- `fall_window`：倒地。只给停在末帧的剪辑，至多 0.8 s。开始倒之前照常查支撑；躺稳以后查胸或胯贴地、重心在贴地面里；全程任何方块不穿地。
- `lying_window`：从头就躺着（`[0, 结束]`），卧喘、从地上爬起来这类用。循环剪辑写满整段；不和 `fall_window` 同写，不给停在末帧的剪辑。窗口里按躺稳以后查（贴地、重心、不穿地），翻身那一下可以用 `unbalanced_windows` 豁免重心；出了窗口照常查蹄子。
