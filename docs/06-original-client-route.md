# 06 · 原版客户端路线：不改客户端，只改 URL / 资源落位（调研）

> 结论：**可行，而且比自研 Kotlin+GLES 客户端更接近“游戏内实机”。**
> 原版 APK 自带完整 prefab、图集、动画、字体、master 与全部玩法逻辑；重写客户端等于把这些重做一遍，手工拼 UI 永远追不上“字辈/层级/版式”。
> 正确做法是保留原版 APK，只做三件事：**① 加载器 hook（资源/接口重定向） ② 私服 API ③ 官方 CDN 字节按 hash 落位**。

## 1. 手里已有的原版客户端证据

- `dl/apk688/main.apk`（151,166,206 B，4,868 个条目，解压 479,848,434 B）
  - `AndroidManifest.xml`：包名 `jp.co.cygames.umamusume`，`versionName=2.33.5`，Activity `jp.co.cygames.umamusume_activity.UmamusumeActivity`
  - `assets/bin/Data/`：`globalgamemanagers`（93 MB）、`sharedassets*.assets`、`level0`、`Managed/Resources/*.dll-resources.dat`、`PreinResource`（标题 USM 动画/标题语音/BGM）
  - `classes*.dex` 保留，但 `assets/bin/Data/Managed/Metadata/global-metadata.dat` 不在包内，C# 字符串与域名不在明文里（被裁剪/加密），所以静态扫字符串扫不到 CDN/API 域名，必须靠运行时 dump 或 hook 符号。
- `dl/apk688/cfg/cfg.apk`（86,775,890 B，arm64 split）
  - `lib/arm64-v8a/libil2cpp.so` 243,506,672 B、`libunity.so` 18,998,216 B、`libmain.so` 6,728 B、`libnative.so` 2,617,096 B、CriWare 系列 so
  - 说明：原版就是 Unity 2022 il2cpp；**原版 UI = prefab + 官方 bundle，客户端里没有“要重画的 UI”**。

## 2. 官方接口与资源 URL 形状

- API host：
  - 日服 `https://api.games.umamusume.jp`
  - 国际服 `https://api.games.umamusume.com`
  - 来源：UmamusumePS 的 Hachimi 重定向插件注释（`plugin/hachimi_redirect/src/lib.rs`）。
- 资源 CDN：`https://prd-storage-game-umamusume.akamaized.net`（本仓 `docs/02-cdn-bridge.md` 已核对）
  - `<base>/dl/resources/Android/assetbundles/<hash前2>/<hash>`
  - `<base>/dl/resources/Generic/<hash前2>/<hash>`
- 资源寻址：逻辑名 → hash → 本地 bundle 文件；原版客户端自己解析 UnityFS、按 prefab 层级/动画/字体渲染，这正是自研端“拼不出来”的部分。

## 3. Android 上“不改逻辑，只改资源/接口”的现存方案

### 3.1 umamusume-localify-android（Kimjio，Zygisk；无 root 变体 Carrotless/UmaPatcher）

源码里已有现成 hook：

1. `Cyan.LocalFile.PathResolver.GetLocalPath(int kind, string hname)`
   - 从 `replaceAssetsPath` 目录扫描文件名 = 资源 hash 的文件，并建立 `hash → 本地路径` 映射；
   - 命中后返回本地文件路径，原版 `AssetBundle.LoadFromFile` 直接加载本地 bundle；
   - 同时 hook 了 `AssetBundle.LoadFromFile`、`AssetBundleRequest.GetResult`、CriMana `Player.SetFile`（USM 影片）做同名替换。
2. 配置 `replaceAssetsPath` 默认相对 `/sdcard/Android/data/jp.co.cygames.umamusume/`；
   - 也就是：**把 CDN 下下来的 `<hash>` 文件放进这个目录，原版客户端就会从本地取，不再回 CDN**。
   - 已有 75 卷归档（377,077 条、59.889 GiB、missing=0）正好可以按 hash 落进来。
3. 无 root 路线：`Carrotless` README 说明用 `libmain.so` 代理库（把原 `libmain.so` 改名 `libmain_orig.so`，替换代理 so），UmaPatcher 可自动改 APK/签名安装；后来由 Hachimi 的 Android 版继续维护。

### 3.2 Hachimi（Android 支持，Zygisk 或 UmaPatcher 非 root）

- 支持 Android 与 Windows；有 Hachimi 菜单、配置、资源替换能力。
- 但 **`load_libraries` 原生插件加载只在 `src/windows/main.rs` 实现**，Android 侧没有这条加载逻辑；所以 UmamusumePS 的 `hachimi_redirect.dll` 目前只能 Windows 用，Android 要私服重定向得把 hook 做进 Hachimi/localify 的 Android so 或重编 arm64 插件运行时。

### 3.3 私服 API 重定向（UmamusumePS / hachimi_redirect 的现成经验）

`BIOSHZRD/UmamusumePS` 的 Hachimi 插件（Rust）已经证明：

- 所有 API 请求都经过 `Cute.Http.WWWRequest.Post(string url, byte[], Dictionary)`；
- 把 `https://api.games.umamusume.{com,jp}/...` 改成 `<private server>/...` 即可，**资源下载（akamaized）不走这个函数**；
- 但原版强制 HTTPS（`insecureHttpOption=0`，禁明文 http），且 UnityTLS 有默认 CA 校验证书；插件在 Windows 上 hook `CertVerifyCertificateChainPolicy` 放行自己的服务器；Android 上要对应 hook UnityTLS/BoringSSL 的校验返回值；
- 日服请求还有 X25519 加封（JP seal），插件里也处理了；**直接用原版账号连官方服则不需要动这些**；
- 已有现成私服：`BIOSHZRD/UmamusumePS`（Global/JP，14 个剧本，msgpack + AES-CBC 协议）、`Zyronx1206/UmaServer-DMM`（DMM JP/Steam）；自己重写协议成本高，不建议从零写。

## 4. 两条可落地的 Android 路线

### 路线 A（最省事，验证“原版 UI”）：原版 APK + localify/Hachimi 本地资源替换 + 官方日服账号/网络

1. 原版 APK 2.33.5（main + cfg split）安装；用 UmaPatcher 或 Carrotless 注入 localify/Hachimi。
2. 将 75 卷归档按 `pool/bundles/<xx>/<hash>` 里的 `<hash>` 文件平铺/软链到 `/sdcard/Android/data/jp.co.cygames.umamusume/replace_assets/`，`config.json` 写 `"replaceAssetsPath"`。
3. 游戏仍走官方 API 取得当前 manifest；下载的官方 bundle 命中本地 hash 就直接加载；UI/训练/剧本 15 全是客户端原生渲染。
4. 限制：需要日区网络/账号；官方资源版本若大于归档快照（10008100 等）会缺新 hash，缺的会回退 CDN；377k 文件放 FAT 外部存储启动扫描慢，建议先只放剧本 15 相关 hash。

### 路线 B（完整私服）：原版 APK + API 重定向 + 自建/现成私服 + 本地 CDN

1. Android 端：把 `hachimi_redirect` 的逻辑移植进 Hachimi/localify 的 arm64 代码（URL hook + Android UnityTLS 放行 + JP seal）。
2. 服务端：先跑现成 `UmamusumePS`（JP 支持已写到 14 剧本）或 `UmaServer-DMM`；若坚持用本仓 `uma-ps`，需要新增官方客户端 msgpack/AES 协议适配层（当前 `uma-ps` 是“Python+网页客户端”，不兼容官方客户端协议）。
3. 资源：`mirror-server.mjs` URL 形状已与官方同构，直接把 `prd-storage-game-umamusume.akamaized.net` 改为镜像 base 即可；或者继续用 localify `replaceAssetsPath` 全本地落位，连镜像流量都省。
4. 风险：游戏版本升级会导致 hook 符号/偏移变化；私服协议要实现登录/育成/抽卡/赛事等全套；仅个人研究。

## 5. 建议

- **停止在自研 Kotlin 客户端里继续手拼官方 UI**（v0.38 的版式修正只作为外观参考，不是游戏内实机）。
- 先用路线 A 在 Android 真机跑通“原版 APK 加载本仓官方 hash 资源”，确认原版 UI 和剧本 15 画面；这一步只需要 `replaceAssetsPath` + 一部分 bundle，验证最快。
- 若要做免登录/可改数据的私服，再按路线 B 把 UmamusumePS 的重定向插件移植到 Android Hachimi，并复用镜像/归档；`uma-ps` 保留作为规则/数据服务，不承担原版 UI 渲染。