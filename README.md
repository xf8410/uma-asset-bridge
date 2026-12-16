# uma-asset-bridge

把 `xf8410/uma-android-assets-01..15` 的 75 卷 Android 全量归档（41 类 / **377,077 条 / 59.889 GiB**）拼成自研客户端能直接吃的资源层，并给出「本地 CDN 镜像 → 加载挂载 → GM 后台」的最小可运行实现。

> 只做资源侧；不改官方客户端、不注入。
> **客户端方向：原生 Android（Kotlin + GLES），UI 跟随玩家手机的实际方向/宽高比自动适配（横屏、竖屏、刘海/挖孔、折叠屏都是同一套布局规则动态算，不是写死两套 UI），复用官方资源复原类似原版的 UI。不是网页版、不用 WebView/HTML 画 UI、不用 Unity。**
> 本仓目前**不含任何游戏 UI 代码**：`mirror-server.mjs` / `gm-server.mjs` 是本地开发用的 HTTP 服务（Node），不参与游戏画面；HTML 最多用于 GM 管理面板。

## 它解决什么

| 问题 | 本仓答案 |
|---|---|
| 75 卷 tar 怎么拼回一套资源？ | `src/build-index.mjs`（75 份 vol json → `manifest.jsonl`）+ `src/restore.mjs`（下载/解包/校验/逻辑名视图） |
| 怎么从 CDN 换成自己的仓库？ | `src/mirror-server.mjs`：URL 形状与官方 CDN 一致，池里没有就按 manifest 查卷号 → 从 GitHub Release 拉卷 → 解出这个 hash |
| 资源怎么「自己加载到自己需要的地方」？ | `docs/03-loading.md`：name→hash→bundle→对象→挂载点（slot） |
| 后台 GM 权限怎么做？ | `src/gm-server.mjs` 原型 + `docs/04-gm-backend.md`（对齐 uma-ps 的 `/api/runs/{id}/gm`） |

## 快速开始（Node ≥ 22，零依赖）

```bash
# 1) 拉 75 份 vol json → data/manifest.jsonl（377,077 行） + data/volumes.json + data/stats.json
node src/build-index.mjs --out data

# 2) 解卷到本地池（hash 寻址：pool/bundles/<xx>/<hash>）
node src/restore.mjs --volumes 44 --pool pool --verify   # 单卷 + sha256 校验
node src/restore.mjs --all --pool pool                    # 全量（约 60 GiB 磁盘）
node src/restore.mjs --volumes 45 --pool pool --logical pool/logical  # 逻辑名目录（硬链接）

# 3) 本地 CDN 镜像（app 把 assetBaseUrl 指过来即可）
node src/mirror-server.mjs --pool pool --port 8765
#   GET /dl/resources/Android/assetbundles/<xx>/<hash>
#   GET /dl/resources/Generic/<xx>/<hash>
#   GET /api/locate?name=master.mdb.lz4

# 4) GM 后台原型
GM_TOKEN=your-token node src/gm-server.mjs --port 8787 --uma-ps http://127.0.0.1:8000
```

已实测（本机）：`build-index` → 377,077 行 / 377,077 unique / 59.889 GiB / missing 0；
`restore --volumes 44 --verify` → 1/1 sha256 通过；`mirror-server` 直出 044（15.5MB）+ 按需拉 042 卷解出 shader（9MB）均 200；
`gm-server` 无 token 401、带 token 的 GM 写操作记审计。

## 目录

```
docs/01-assemble.md   75 卷怎么拼：hash 池 / 逻辑名视图 / 校验 / 成本
docs/02-cdn-bridge.md CDN 桥：URL 同构、按需拉卷、部署方式、和原 CDN 的差异
docs/03-loading.md    「资源自己加载到自己需要的地方」：manifest→hash→bundle→对象→slot
docs/04-gm-backend.md GM 后台：权限模型、接口、与 uma-ps GM 的对接
docs/05-ui-spec.md   竖屏 UI 布局规格（照台服截图，14 槽位基准 1080×2258）+ 官方 UI 素材名
docs/ui/             主页槽位标注图
src/build-index.mjs   75 vol json → manifest.jsonl/volumes.json/stats.json
src/restore.mjs       下载卷 tar、解包、sha256 校验、可选逻辑名目录
src/mirror-server.mjs 本地 CDN（同 URL 形状，按需拉卷）
src/gm-server.mjs     最小 GM 后台（鉴权 + 资源查询 + 转发 uma-ps GM + 审计）
samples/              manifest 样例
```

## 数据来源

- 归档仓：`xf8410/uma-android-assets-01..15`，每仓一个 Release `assets-v1`，5 卷/仓：`android-NNN-<cat>.tar` + `vol-NNN.json`。
- 每卷 tar 内：`bundles/<hash 前2位>/<hash>`（CDN 原始字节）+ `vol-index.json`（= 同名 vol json）。
- 每份 vol json：`entries[{name, hash, size, cs, sha256}]`，`name` 是官方逻辑资源名（如 `bg/bg_0001_00120`、`sound/s/...awb`、`movie/m/announce/...usm`）。
- 汇总：75 卷 / 39 个有卷分类（清单 41 类里 `campaign`、`all` 为空）/ 377,077 条 / 64,305,201,979 B（59.889 GiB）/ missing 0。

## 边界

- 官方 CDN 锁日区（本地直连 403），下载只能走 GitHub Actions；本仓只做「已归档数据」的搬运与组装，不再抓 CDN。
- 归档里**没有** category manifest 本身（只有资源 + 逻辑名 + 大小 + sha256）；需要 AB 解密 key（RawAsset.key）时，要另取 official manifest（`prd-storage-*/dl/resources/Manifest/...`，同样要 Actions）。
- `cs` 不是解密 key；`cs` 是 manifest 的 checksum 字段，别混淆。

## Android 客户端（可下载）

Release `app-v0.1`：`uma-bridge-v0.1.apk`（debug 签名，3.7 MB）——`app/` 源码由 `.github/workflows/android-apk.yml` 构建。

- 原生 Android（Kotlin 自绘，**无 Unity、无 WebView、非网页版**），minSdk 24 / targetSdk 34。
- 竖屏 / 横屏 / 任意宽高比自适应（edge-to-edge + `WindowInsets` 安全区，无黑边；旋转不重启 Activity）。
- 内置官方字体 `font/dynamic01.otf`（来自日服归档 vol 043，sha256 `bc8581…3782`）。
- v0.2 起接入**官方资源**：`lobby_bg.png`（官方大厅背景）+ 4 张官方 ASTC 图集（`tx_uTex_fl_home_header00_0_C` / `tx_uTex_fl_footer_btn00_0_C` / `tx_uTex_fl_home_ribbon_specialshop_btn00_0_C` / `tx_uTex_fl_home_jukebox_btn_nice00_0_C`，GLES3 `glCompressedTexImage2D` 直读）+ `display_list.json`（1080×1920 设计坐标的 87 个官方 quad：顶栏、缎带、点歌、底部 5 键）。
- v0.1 的自绘占位 UI 已删除。
- 安装：APK 传到手机 → 允许「安装未知来源应用」→ 打开 `Uma Bridge`。
