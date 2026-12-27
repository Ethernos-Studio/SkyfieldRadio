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

这些模型通常使用纹理键：
- `#2` -> `textures/block/antenna_hf_dipole.png`（银色线材）
- `#y` -> `textures/block/antenna_yagi.png`（馈电盒、绝缘子、金属夹具）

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
- 落地设备 blockstates：`blockstates/a_gp_070.json`, `a_lv_070.json`, `a_ef_100.json`（指向空模型，实际由 `GroundHfAntennaRenderer` 绘制）。

## ⚠️ BER 缩放与坐标原点\n**所有挂架天线和落地天线模型必须以安装座 (0,0,0) 为原点（x/z 居中，y=0 在座面/地面）**；BER 会平移到支架/方块中心，不要再使用 x=8,z=8 的方块中心坐标。DP 用户版已按此规则。
六个天线不是 1:1 方块：游戏渲染时还会按下面缩放（模型坐标单位是 1/16 m）。保留现在的坐标结构就不用改：
- A-DP-070：X 16.16 / Y 1.0 / Z 1.5
- A-IV-070（独立落地）：X/Y/Z 统一 16.16（局部坐标≈米；顶点 y=5.9 → 世界约 6.5 m；JSON 角度就是世界角度 36°）
- A-FD-3B：X/Y/Z 统一 16.38（局部≈米；40m 水平、20m +20°、10m +40°，JSON 角度就是世界角度）
- A-EF-100：X 33.15 / Y 1.0 / Z 1.5
- A-LV-070：X 3.3 / Y 2.5 / Z 3.3
- A-GP-070：16 / 16 / 16
缩放代码在：
- `fabric/src/main/java/skyfield/fabric/client/AntennaMountRenderer.java`
- `fabric/src/main/java/skyfield/fabric/client/GroundHfAntennaRenderer.java`

如果模型整体尺寸改了，告诉我新尺寸/新轴向，我同步改 BER scale。
AT-100、BC-7030、塔节、地锚是正常 1:1 方块模型（16 单位 = 1 m）。

## Blockbench 保存注意
- 导入 `textures` 时直接选上面的 PNG；保持 JSON 的纹理 key（`#2` / `#y` / `#hf` / `#b` / `#t`）与 `skyfield:block/...` 资源路径不变。
- 如果 BB 自动把 texture 路径重写成别的名字，请改回 `skyfield:block/...` 或告诉我。
- 保留 `"parent": "minecraft:block/block"` 与 `"format_version": "26.3"`。
- 改完直接覆盖原路径；不要另存到 Downloads 后忘记覆盖。






## 安装规则
- 仅可装支架：WHIP、三款八木、A-DP-070、A-FD-3B。
- 只能落地（不可装支架）：A-IV-070、A-GP-070、A-LV-070、A-EF-100；旧存档里误装到支架的会自动弹出返还。


