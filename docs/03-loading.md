# 03 · 「资源怎么自己加载到自己需要的地方」

> **目标平台：原生 Android（Kotlin + GLES/GLSurfaceView）。**
> **屏幕适配：一套布局规则 + 运行时按玩家手机实际方向与宽高比自动适配（横屏/竖屏/刘海挖孔/折叠屏/平板），不是写死两套 UI。**
> **不是网页版、不是 WebView、不用 HTML/CSS 画 UI、不用 Unity。**
> UI 是「复用官方资源」复原：`atlas/*_tex` 图集、`uianimation/flash/*` 与 `uieffect/*` 官方 UI 动效、`font/dynamic01.otf` 字体、`home/*_layout` 布局、`master.mdb` 文案。
> HTML 只可能用来做 GM 后台的管理面板（不参与游戏画面）。

先说结论：**拼得起来 ≠ 会自动出现在正确位置。** 归档能给你「名字→字节」的全部材料，但「哪个字节该贴在屏幕哪个像素、哪个角色站在哪个相机里」这件事，不在归档里，而在资源**自身的 layout/timeline/master 数据**里。自研客户端要做的就是：读这些数据 → 算位置 → 画。

## 1. 三层身份，先别混

```
逻辑名 name（"home/camera/home_camera_layout10001"）
   │  manifest.jsonl 查表（mirror-server /api/locate）
   ▼
hash（"<32位大写>") ──→ /dl/resources/Android/assetbundles/<xx>/<hash>
   ▼
bundle 字节流（UnityFS 容器）→ 解压出若干对象（Texture2D / TextAsset / Mesh / AnimationClip / GameObject…）
   ▼
对象（用 pathID + 资源名标识），被引用它的东西放到 scene/slot 上
```

- `name` 是逻辑资源名（含目录意义），`hash` 是物理文件。
- **bundle 内部**才是「对象」：解析 UnityFS 后每个对象有 classID + pathID；bundle 文件里的名字列表才决定「这个 bundle 里有什么」。
- 「加载到自己需要的地方」= 引擎里的 **Resolver（name→bytes）+ Loader（bytes→对象）+ Binder（对象→场景节点/UI 槽位）** 三件事，不要指望一个万能自动加载器。

## 2. 以大厅（home）为例：材料都在，缺的是拼装

manifest 里 `home` 分类有 **3,687 条**，典型的是：

| 逻辑名 | 作用（要读到值才知道尺寸/位置） |
|---|---|
| `home/camera/home_camera_layout10001` | 大厅相机布局（机位/视场/偏移） |
| `home/character/home_character_layout10001` | 角色站位布局（角色在舞台上的位置/朝向） |
| `home/data/00000/01/ast_dot_hometimeline_00000_01_1114003` 等 | 大厅 timeline 剧本（动作/镜头/切换） |
| `3d/env/set/set20048/main/pfb_env_set20048_main000_000_lobby` | 大厅场景 prefab（模型/材质/灯光引用） |
| `sourceresources/3d/env/set/set20048/main/materials/mtl_env_set20048_main000_000_lobby00` | 场景材质 |
| `uianimation/flash/singlemode/...`（1167 条）、`uianimation/uieffect/...` | UI 动效（Flash 风 timeline） |
| `atlas/.../*_tex`、`bg/...`、`chara/chr0000/...` | 图集/背景/角色贴图 |
| `font/dynamic01.otf` | 动态字体 |
| `master.mdb.lz4` | 主数据库（lz4 frame 解压 → SQLite，644 表；text_data 99,637 行，文案在这里） |

所以「大厅画面/UI 位置没解决」不是资源缺，是 **还没读 `home_camera_layout10001` / `home_character_layout10001` / `ast_*hometimeline*` 的值**，以及还没把 prefab 里的引用挂到场景节点上。

## 3. 怎么让「自己加载到自己需要的地方」——一条可落地的路线

### 第 1 步：Resolver（现在就有）
```bash
curl "http://127.0.0.1:8765/api/locate?name=home/camera/home_camera_layout10001"
# → {name, hash, size, volume, category}
curl -o cam.bin "http://127.0.0.1:8765/dl/resources/Android/assetbundles/<xx>/<hash>"
```

### 第 2 步：Loader（要写的自研层）
- 识别容器：读文件头 `UnityFS\0`（bundle）→ 解压 block（LZ4/LZMA，官方包多为 LZ4 LZ4HC）→ 得到 SerializedFile 列表。
- 读 SerializedFile：需要 type tree / classID 表（Unity 版本相关）。**这是自研最大的坑**；先只读你需要的 4–5 种类型：`Texture2D`、`TextAsset`、`Mesh`、`AnimationClip`、`GameObject/Transform/MonoBehaviour`。
- 解出来的 `TextAsset`（通常是 JSON/二进制配置）就是「位置」的来源。
- 纹理格式注意：`Texture2D` 可能是 ASTC/ETC2/RGBA32，Android GLES 3.x 能直接吃 ASTC（纹理压缩），别自己转成 PNG 再加载（又慢又占内存）。

### 第 3 步：Binder（把对象贴到「位置」）
在自研引擎里维护一张很朴素的**挂载表**（代码常量或 JSON）：

```
slot                 ← 数据源
camera               ← home_camera_layout10001 解出的机位参数
character_slots[]    ← home_character_layout10001 里的 transform 数组
scene_root           ← pfb_env_set20048_main000_000_lobby（场景 prefab）
bg_layer             ← bg/... 对应贴图
ui_text[]            ← master.mdb → text_data（表 id + 列）
font                 ← font/dynamic01.otf
```

「自己加载到自己需要的地方」= 启动时按这张表 `resolve(name) → load → bind(slot)`；不是让引擎猜。
挂载表要**逐屏、逐条**从资源里读出来：layout 文件里一般是「槽位 id → 坐标/缩放/旋转」的数组，按 id 填进 UI 树即可。

### 第 4 步：先做「一张能看的画面」
1. 取 `home_camera_layout10001` + `home_character_layout10001` + 一个 `bg` 贴图，在原生 GLSurfaceView 里按「参考画布 + 自适应规则」画出背景 + 角色占位（先用纯色块，位置对了再换真模型/贴图；纹理直接走 `glCompressedTexImage2D` 吃官方 ASTC/ETC2，不转 PNG、不转网页）。
2. 位置对了，再叠 UI：`font/dynamic01.otf` 渲染 `text_data` 的标题文案 + `atlas/*_tex` 的按钮。
3. 最后才接 `uianimation/flash/*` 动效与 timeline（`ast_*`）——它们本质上是「时间 → 属性」的关键帧表。

## 3.5 自适应（横屏/竖屏自动适配，而不是两套 UI）

原则：**所有坐标都归一化到参考画布，再乘上当前视口自适应系数**；方向由系统 Rotation / `Configuration` 变化驱动，切向重新 layout 一次即可。

- 参考画布：竖屏基准 1080×1920（9:16），横屏基准 1920×1080（16:9）。方向切换 = 基准互换 + 重算，不重写布局。
- 锚点 + 百分比：每个 UI 槽位记 `anchor`（9 宫格锚点）+ `归一化矩形`（相对参考画布的 x/y/w/h，0–1），而不是绝对像素。渲染时 `rect = anchorMap(viewport) + normalized * scale`。
- 视口缩放：`scale = min(vw/refW, vh/refH)`（cover）或按轴分别缩放（stretch），按元素类型选：背景/场景用 cover 铺满，UI 容器用锚点贴边（顶栏贴顶、底部导航贴底、侧栏贴左右）。
- 安全区：`WindowInsets` 的 status bar / nav bar / cutout 作为 padding 加进锚点偏移，挖孔屏不挡按钮。
- 极端比例：20:9 / 21:9 长屏 → 上下/左右留白由背景延伸或纯色填充；4:3 平板 → 等比缩放居中 + 额外空间给背景；折叠屏展开 → 按当帧宽高比重新 layout。
- 字体与最小触控：字号按 `scale` 缩放但设最小可读值；触控热区 ≥ 48dp（按 density，不是像素）。
- 原版专属：如果某界面官方只做单方向（或竖屏有专门的资源），才在该界面上加「方向特例」，其余一律走同一套自适应规则。

测试矩阵（同一套布局跑一遍）：1080×1920（9:16）、1080×2400（20:9）、1920×1080、2400×1080、4:3 平板、带挖孔的 2400×1080，以及旋转过程中的重新 layout。

## 4. 各分类建议的加载目标（按优先级）

| 阶段 | 分类（manifest category） | 目标 |
|---|---|---|
| P0 能跑 | `master` `font` `bg` `atlas` | 解 master.mdb、渲染文字和一张背景 |
| P1 大厅 | `home` `chara` `3d` `env` `shader` | 相机/站位/场景/角色骨架 |
| P2 玩法 | `uianimation` `supportcard` `race` `story` `_3d_cutt` | UI 动效、卡面、育成剧情 |
| P3 音画 | `sound` `movie` | AWB/HCA → WAV（uma-offline 有 `tools/hcadec.js`，已实测解出 2.45s WAV）；USM → mpeg |

## 5. 需要接受的工程现实

- 自研引擎是**大工程**：bundle 解析 + 场景绑定 + Flash/timeline 运行时要吃几个月，不是「写几行加载器」。
- 所以建议 **只重写 app 壳与 UI 层，底层格式解析库能复用就复用**（UnityFS 解析器、texture 解码、HCA 解码都有现成开源实现；不要为了「全自研」重复造轮子）。
- 先出一屏（大厅）再扩，每扩一屏就把该屏的挂载表固化进代码，省得回头再猜。

## 6. 自适应布局（跟随玩家手机，不写死横竖屏分辨率）

原则：**一份布局定义 + 屏幕方向/宽高比实时算**，不是做两套固定 1920×1080 / 1080×1920 的 UI。

- **视口 = 实际 Surface 尺寸**（含挖孔/手势条的安全区 `WindowInsets`）。`glViewport` 用真实像素；坐标用「逻辑单位」= 以屏幕短边或基准宽归一化后换算，DPI 无关。
- **锚点（anchor）而非绝对坐标**：
  - 顶栏：贴 top + safe-area top；底部导航：贴 bottom + safe-area bottom；中间内容区随剩余高度伸缩。
  - 水平方向：左/中/右三列锚点 + 百分比/边距；竖屏时把横排元素换成上下叠放（同一套槽位表带 `portrait` / `landscape` 两个排布变体，但尺寸都是算出来的）。
- **美术图**：背景/主视觉用 **cover（等比铺满 + 居中裁切）**，像 1080×2378（≈20:9）竖屏主视觉满屏、两侧/上下按需裁；立绘/icon 用 contain 或按锚点缩放；九宫格（9-slice）给按钮/对话框，拉伸不糊。
- **方向切换**：跟随系统传感器 / 用户旋转（`SensorManager` + `configChanges`），方向一变只重排布局，不重启 Activity、不重新拉资源。
- **需要过的屏幕矩阵**：
  | 宽高比 | 代表 | 备注 |
  |---|---|---|
  | 20:9 | 1080×2378 / 1080×2400（用户手机） | 竖屏主视觉满屏，顶部有挖孔/状态栏黑边 |
  | 19.5:9 | 1080×2340 / 1170×2532 | 主流 iPhone/Android 长屏 |
  | 16:9 | 1080×1920 / 1280×720 | 老设备，横屏经典比例 |
  | 4:3 / 3:2 | 平板 / 折叠展开 | 内容区居中，左右留边 |
- 验证：不靠目测——同一份布局定义在 5 种比例下算出的各槽位矩形写进单测（golden），越界/重叠即失败。
