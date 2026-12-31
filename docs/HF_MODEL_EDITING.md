# HF / HF设备 模型直接编辑索引

所有路径都相对 `fabric/src/main/resources/assets/skyfield/`（下面也给绝对路径，可直接点开）。
在 Blockbench 里打开 Java Block/Item Model JSON，工作后保存覆盖原文件即可。游戏构建时直接读取这些正式资源。

## 天线模型（models/block/mount/）\n\n> A-IV-070 现为**独立落地**倒 V：直接右键地面放置，不再安装到支架（`GroundHfAntennaRenderer` 绘制，blockstate 为 `a_iv_070.json`）。
- A-DP-070：`E:\spj\AIWorkspace\skyfield-radio\fabric\src\main\resources\assets\skyfield\models\block\mount\antenna_hf_dp_070.json`
- A-IV-070：`E:\spj\AIWorkspace\skyfield-radio\fabric\src\main\resources\assets\skyfield\models\block\mount\antenna_hf_iv_070.json`
- A-FD-3B：`E:\spj\AIWorkspace\skyfield-radio\fabric\src\main\resources\assets\skyfield\models\block\mount\antenna_hf_fd_3b.json`
- A-EF-100：`E:\spj\AIWorkspace\skyfield-radio\fabric\src\main\resources\assets\skyfield\models\block\mount\antenna_hf_ef_100.json`
- A-LV-070：`E:\spj\AIWorkspace\skyfield-radio\fabric\src\main\resources\assets\skyfield\models\block\mount\antenna_hf_lv_070.json`
- A-GP-070：`E:\spj\AIWorkspace\skyfield-radio\fabric\src\main\resources\assets\skyfield\models\block\mount\antenna_hf_gp_070.json`

这些模型当前使用的纹理键：
- `#w` -> `textures/block/antenna_hf_dipole.png`（银色线材）
- `#d` -> `textures/block/gpa_d_standard.png`（深色绝缘件/桅杆）
- `#g` -> `textures/block/gpa_g_standard.png`（金属夹具/馈电盒）
- 旧款八木使用 `#1`/`#3`（金属/深色件）

## 设备模型（models/block/）
- AT-100 天调：`E:\spj\AIWorkspace\skyfield-radio\fabric\src\main\resources\assets\skyfield\models\block\at_100.json`
  - 纹理 `#hf` -> `textures/block/hf_radio_panel.png`
- BC-7030 CW 信标：`E:\spj\AIWorkspace\skyfield-radio\fabric\src\main\resources\assets\skyfield\models\block\cw_beacon.json`
  - 纹理 `#b` -> `textures/block/cw_beacon_panel.png`
- 1m 格构塔节：`E:\spj\AIWorkspace\skyfield-radio\fabric\src\main\resources\assets\skyfield\models\block\tower_section.json`
  - 纹理 `#t` -> `textures/block/tower_steel.png`
- 塔基地锚：`E:\spj\AIWorkspace\skyfield-radio\fabric\src\main\resources\assets\skyfield\models\block\tower_anchor.json`
  - 纹理 `#t` -> `textures/block/tower_steel.png`
- F4-150：`E:\spj\AIWorkspace\skyfield-radio\fabric\src\main\resources\assets\skyfield\models\block\f4_150.json`
- F4-112：`E:\spj\AIWorkspace\skyfield-radio\fabric\src\main\resources\assets\skyfield\models\block\f4_112.json`
  - 两者纹理 `#hf` -> `textures/block/hf_radio_panel.png`

## 贴图文件（textures/block/）
- `E:\spj\AIWorkspace\skyfield-radio\fabric\src\main\resources\assets\skyfield\textures\block\antenna_hf_dipole.png`
- `E:\spj\AIWorkspace\skyfield-radio\fabric\src\main\resources\assets\skyfield\textures\block\antenna_yagi.png`
- `E:\spj\AIWorkspace\skyfield-radio\fabric\src\main\resources\assets\skyfield\textures\block\hf_radio_panel.png`
- `E:\spj\AIWorkspace\skyfield-radio\fabric\src\main\resources\assets\skyfield\textures\block\cw_beacon_panel.png`
- `E:\spj\AIWorkspace\skyfield-radio\fabric\src\main\resources\assets\skyfield\textures\block\tower_steel.png`

## 物品模型 / 放置关联（一般不需要改，除非改文件名或换模型来源）
- 天线物品：`items/a_dp_070.json`, `items/a_iv_070.json`, `items/a_fd_3b.json`, `items/a_ef_100.json`, `items/a_lv_070.json`, `items/a_gp_070.json`
- 设备物品：`items/at_100.json`, `items/cw_beacon.json`, `items/tower_section.json`, `items/tower_anchor.json`, `items/tower_section_2m.json`, `items/tower_section_5m.json`
- 支架 blockstates（`blockstates/tripod_127.json`, `tripod_196`, `antenna_mount_1m`, `antenna_mount_2m`, `remote_mount_1m`, `remote_mount_2m`, `small_antenna_base`）里 `model_index=9..14` 映射到六款 HF 天线模型。
- 落地设备 blockstates：`blockstates/a_lv_070.json`, `a_ef_100.json`, `a_iv_070.json`（指向空模型，实际由 `GroundHfAntennaRenderer` 绘制）；`a_gp_070.json` 指向真正的静态底座模型 `block/a_gp_070.json`，振子/地网由 BER 叠加。

## ⚠️ BER 缩放与坐标原点\n**所有挂架天线和落地天线模型必须以安装座 (0,0,0) 为原点（x/z 居中，y=0 在座面/地面）**；BER 会平移到支架/方块中心，不要再使用 x=8,z=8 的方块中心坐标。DP 用户版已按此规则。
六个天线不是 1:1 方块：游戏渲染时还会按下面缩放（模型坐标单位是 1/16 m）。保留现在的坐标结构就不用改：
- A-DP-070：X 16.16 / Y 1.0 / Z 1.5
- A-IV-070（独立落地）：X/Y/Z 统一 16.16（局部坐标≈米；导线顶点 6.50 m、单臂 10.0 m、36°、末端约 0.62 m；JSON 角度就是世界角度）
- A-FD-3B：X/Y/Z 统一 16.38（局部≈米；恢复原始 40m 水平、20m +20°、10m +40°，左右镜像；40m 臂 9.53、20m 臂 4.90、10m 臂 2.44 局部单位；40m/20m 臂上有 28.5 MHz 并联 RLC 陷波器，距馈点 2.35 m / 1.78 m）
- A-EF-100：X 33.15 / Y 16.0 / Z 16.0（x 为压缩坐标 0..9.75，对应 20.2 m；y/z 直接以米为单位：6 m 支撑桅、顶部 49:1 unun、6 m 高长线、2 m 北向 counterpoise）
- A-LV-070：X 3.3 / Y 2.5 / Z 3.3
- A-GP-070：16 / 16 / 16
缩放代码在：
- `fabric/src/main/java/skyfield/fabric/client/AntennaMountRenderer.java`
- `fabric/src/main/java/skyfield/fabric/client/GroundHfAntennaRenderer.java`

如果模型整体尺寸改了，告诉我新尺寸/新轴向，我同步改 BER scale。
AT-100、BC-7030、塔节、地锚是正常 1:1 方块模型（16 单位 = 1 m）。

## A-GP-070 / A-EF-100 当前结构
- A-GP-070 静态模型 `block/a_gp_070.json` 只含地面底座、2 m 支撑桅和馈电 hub；`mount/antenna_hf_gp_070.json` 由 BER 绘制 2 m 馈点以上的 10.4 m 垂直振子（下段约 36 mm、上段 24 mm）和 4 根 10.5 m 全尺寸地网（下倾 9.5°，末端离地约 0.27 m）。
- A-EF-100 的 BER 模型含 6 m 细支撑桅、顶部 49:1 unun、6 m 高 20.2 m 长线和 2 m 北向 counterpoise；碰撞箱同步到真实高度。

## A-GP-185 完整模型
- `blockstates/agp_185.json` 使用 `agp_185_base` / `agp_185_middle` / `agp_185_top` / `agp_185_topcap` 四个真实方块格。
- 底座+桅杆在 lower/middle 两格内延伸到 2 m；upper 格内是馈电 hub、5 根 0.6375 m、下倾 45° 的地网和 1.2879 m 的 5/8λ 振子，振子继续伸入 top 格。
- 5 根地网方位为 36°/108°/180°/252°/324°（互隔 72°，与原始模型一致）；模型使用 Minecraft 26.2 的“先 X、再 Y、再 Z”Euler element rotation。贴图 `gpa_t_standard`/`gpa_g_standard`/`gpa_d_standard` 已补齐。

## 倒 V / FD 最新修正
- A-IV-070 已整体抬高约 0.54 m，并把单臂从 10.1 m 微调到 10.0 m，使 12 mm 线径在 7.05 MHz 直接 50Ω 匹配（SWR 1.19）。
- A-FD-3B 恢复原始 20°/40° 扇型；28.5 MHz 陷波器让 40/20 m 支路在 10 m 波段近似开路，10 m 段重新变宽。陷波器元件值：L=0.4 µH、C≈77.97 pF、Q=100、Rshunt≈7163 Ω；NEC 直接用并联 RLC（LD type 1）建模。

## 八木 boom/桅杆与高度方向图
- 三款八木的 NEC 模型现在包括 1.5 m 金属 boom（等效半径 15 mm，位于振子平面下方 30 mm）、2 m 金属支撑桅（半径 25 mm）和独立立柱到地；UHF 竖直振子以 40 mm 绝缘支架偏置，避免与 boom 短路。
- 所有装架天线（三款八木、DP、FD、WHIP）方向图改为随支架/塔高变化的 NEC 网格（1–30 m，15 个高度），每个高度用平均地面重算；装架方向图为 1° 仰角 × 5° 方位（181 行），固定目录方向图仍为 5° 仰角。水平八木在理想平坦地面上的 0° 仰角是数学零点，该行用 +1° 行补零，以避免近水平链路出现虚假死区；其余采样为原始 NEC 值。`AntennaSupport` 扫描塔节/地锚得到离地高度。
- EFHW 49:1 unun 使用 0.06–0.25 dB 实测插损表（MyAntennas MEF-530-3K 测量值），并计入 50Ω 侧等效串联损耗；不再是理想变压器。
- 链路极化：`AntennaEndpoint.polarizationAt` 标记 H/V；VHF/UHF 与 HF 地波链路在正交极化时加 20 dB 交叉极化隔离，HF 天波（存在法拉第旋转）仍用总增益。

## Blockbench 保存注意
- 导入 `textures` 时直接选上面的 PNG；保持 JSON 的纹理 key（`#2` / `#y` / `#hf` / `#b` / `#t`）与 `skyfield:block/...` 资源路径不变。
- 如果 BB 自动把 texture 路径重写成别的名字，请改回 `skyfield:block/...` 或告诉我。
- 保留 `"parent": "minecraft:block/block"` 与 `"format_version": "26.3"`。
- 改完直接覆盖原路径；不要另存到 Downloads 后忘记覆盖。






## 安装规则
- 仅可装支架：WHIP、三款八木、A-DP-070、A-FD-3B。
- 只能落地（不可装支架）：A-IV-070、A-GP-070、A-LV-070、A-EF-100；旧存档里误装到支架的会自动弹出返还。
