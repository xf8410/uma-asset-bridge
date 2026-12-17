# 07 · 安卓本地私服怎么搞（原版 APK 路线）

> 目标：不重写 UI/逻辑，手机上的原版赛马娘客户端照常运行，数据/接口/资源由本地接管。

## 0. 先分清三件事

| 层 | 做法 | 现状 |
|---|---|---|
| 客户端 | 原版 `jp.co.cygames.umamusume` 2.33.5（main + cfg split）+ Hachimi Edge 注入 + 插件 | 已有可装包 |
| 接口 | A. 响应替换（`DecompressResponse` 后换 body）或 B. API URL 重定向到本地服务端 | A 已有；B 需移植 |
| 资源 | 官方 CDN / 本地 `mirror-server.mjs` 同构镜像 / hash 文件落位 | 已有 75 卷归档 + 镜像 |

## 1. 手头已经有的包（不用从零打）

- Release：`xf8410/uma-il2cpp-dump` `inject-v3.32.0-2`
- APK：`uma-host-left-hachimi-r3.apk`（258,536,785 B）
  - 包名/版本：`jp.co.cygames.umamusume` / 2.33.5（719）
  - 官方 `libmain.so` 改名为 `libmain_orig.so`，位置上放 Hachimi Edge v0.34.3 的 `libmain.so` 加载器
  - 内置插件 `libhachimi_ura-3.32.0-inject.so`（14,065,032 B，aarch64）
  - 侧栏 Activity `jp.co.cygames.umamusume_activity.UmaHostActivityEx`（`classes4.dex`）
  - `AndroidManifest.xml` 只改启动类 + 删 `requiredSplitTypes`/`splitTypes`；其余官方文件逐个原样拷贝
- 直链：`https://github.com/xf8410/uma-il2cpp-dump/releases/download/inject-v3.32.0-2/uma-host-left-hachimi-r3.apk`

### 安装

```bash
# 先备份游戏外部数据（签名不同要卸载重装，会清 app 私有目录）
adb pull /sdcard/Android/data/jp.co.cygames.umamusume/files ./files.bak
adb uninstall jp.co.cygames.umamusume
adb install -r uma-host-left-hachimi-r3.apk
adb shell am start -n jp.co.cygames.umamusume/jp.co.cygames.umamusume_activity.UmaHostActivityEx
```

首次启动需要日区网络（官方 API 是 Akamai 日区锁），让客户端完成 `/tool/start` 之类初始化；否则插件拿不到任何返回体可替换。

## 2. 本地桥（插件内进程，端口 18765）

启动后：

```bash
adb forward tcp:18765 tcp:18765
curl -s http://127.0.0.1:18765/api/inject/status
# {"ok":true,"enabled":false,"rules_count":0,"pending":[]}
```

响应替换规则目录：

```
/sdcard/Android/data/jp.co.cygames.umamusume/files/uma_so/inject/
    tool__start.json                → /tool/start
    load__index.json                → /load/index
    home__index.json                → /home/index
    single_mode__load__index.json   → /single_mode/load/index
```

接口：
- `GET /api/inject/seed`：把本次抓到的官方响应按端点落成规则文件
- `GET /api/inject/toggle?on=1`：打开替换
- `GET /api/inject/status`：看开关、规则数、`pending` 缺口
- `POST /api/inject/rule?path=/tool/start`：手工灌一条 JSON
- `GET /api/inject/reload`：热载规则

匹配规则：剥 host/query/fragment/尾斜杠/`/umamusume/<版本>` 后等值匹配；只换解压后的 body，`sid`、`result_code`、`data_headers` 必须自带且正确。

## 3. 真正做到“本地私服”的缺口

当前 `resp_inject` 的 hook 点是 `Gallop.HttpHelper.DecompressResponse(byte[])`，它只能替换「官方已经返回的响应」。要完全离线/自定数据，需要二选一：

### 方案 A：请求层注入（改动最小，仍走同进程）

在插件里改 hook 到 `Cute.Http.WWWRequest.Post` / `Gallop.HttpHelper.Send` 之前，把本地生成的响应直接交给 C# 回调，不经过网络；或把 `DecompressResponse` 的输入从本地服务端喂进去。这一步要先从内存 dump 确认 `WWWRequest.Post` 的准确签名/回调方式；Hachimi 的 `Interceptor` 已能拿到方法地址。

### 方案 B：API 重定向 + 本地服务端（真私服）

1. 服务端：手机 Termux 里跑 Python/Node，或同一 Wi-Fi 的电脑上跑；可参考 `BIOSHZRD/UmamusumePS`（JP/Global，14 剧本，msgpack + AES-CBC）或 `Zyronx1206/UmaServer-DMM`。本仓 `uma-ps` 目前是网页客户端协议，接原版客户端需写协议适配层。
2. 重定向：`hachimi_redirect` 插件已实现 `Cute.Http.WWWRequest.Post` URL 改写、JP X25519 seal；但当前 release 是 Windows DLL，且 TLS 放行用的是 Windows `crypt32!CertVerifyCertificateChainPolicy`。Android 要用 `xf8410/hachimi-edge-mod` 的 Android 插件加载器（`libhachimi_*.so`）重编 arm64 版本，并把 TLS 校验收口换成 Android/UnityTLS 侧。
3. 本地 HTTPS：原版 `insecureHttpOption=0` 拒绝明文 http，所以本地服务端仍要起 TLS，并让客户端只对你的本地 host 放行证书。

## 4. 资源（CDN）怎么落位

- 现成镜像：`node src/mirror-server.mjs --pool pool --port 8765`，URL 形状与官方一致：
  - `/dl/resources/Android/assetbundles/<xx>/<hash>`
  - `/dl/resources/Generic/<xx>/<hash>`
- 75 卷归档（377,077 条，59.889 GiB，missing=0）已按 hash 存好；手机端可用 Termux + Node 起镜像，或放同一 Wi-Fi 的电脑。
- 重定向 CDN 的两种做法：
  1. 在插件里 hook `Cyan.Downloader`/资源下载 URL，把 `prd-storage-game-umamusume.akamaized.net` 的 base 改成 `http://<本地IP>:8765`（请求路径保持同构）。
  2. 用 `umamusume-localify-android` 的 `PathResolver.GetLocalPath` + `replaceAssetsPath`：把资源 bundle 以 `<hash>` 文件名放进目录，客户端本地命中就不走 CDN；这个 hook 不在当前 Hachimi Edge 包里，需要另打含 localify 的包。

## 5. 最短验证顺序

1. 装 `uma-host-left-hachimi-r3.apk`，确认 `18765` 桥和 Hachimi 插件活着。
2. 日区网络下先进游戏，调用 `/api/inject/seed` 落 `/tool/start`、`/load/index`、`/home/index`，`toggle?on=1` 验证官方 UI 能由本地 JSON 走起来。
3. 用 `uma-ps` 的计算结果生成 `/single_mode/*` 的响应 JSON（训练、事件、比赛），补一条测一条；`pending` 清零即覆盖主流程。
4. 然后做方案 A（请求层注入）或方案 B（API 重定向 + 本地服务端），把“需要日区网络”这一依赖去掉；资源按第 4 节接本地镜像或落位。
5. 2.33.5 一升级，重点检查 hook 符号、`PathResolver`/下载器和 `APP-VER/RES-VER` 头。