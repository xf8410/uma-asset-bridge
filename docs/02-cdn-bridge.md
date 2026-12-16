# 02 · CDN 桥：让资源从「官方 CDN」换到「你的仓库」

## 官方 CDN 的 URL 形状（桥要同构的原因）

官方 Android 客户端只认两种路径（host 锁日区，本地直连 403）：

```
<base>/dl/resources/Android/assetbundles/<hash前2位>/<hash>    ← assetbundle（chara/bg/home/uianimation/…）
<base>/dl/resources/Generic/<hash前2位>/<hash>                 ← sound/movie/font/master 等不打包的原始文件
```

- `<hash>` 就是 vol json 里的 `hash`（32 位大写），`bundles/<xx>/<hash>` 的字节就是这份响应体。
- 所以「建立仓库桥梁」= **换 base URL，保持路径与字节完全一致**，客户端不用改任何资源定位逻辑。

## 桥的三层

```
app 请求 (同官方 URL 形状)
   │
   ▼
mirror-server.mjs  ← 路由同构：/dl/resources/(Android/assetbundles|Generic)/<xx>/<hash>
   │  hash 在 pool/bundles/<xx>/<hash> ?  → 直接流式返回（支持 Range）
   │  不在 → byHash 查 manifest.jsonl 得 {volume, category}
   │        → repo = uma-android-assets-((v-1)/5+1)  → Release assets-v1/android-NNN-cat.tar
   │        → 下载 tar 到 pool/_tars/（缓存）→ tar -xf 只解这一个成员 → 返回
   ▼
GitHub Release（xf8410/uma-android-assets-01..15）
```

实测：池里已有的 `Generic/3E/3EQS…`（master 044，15.6 MB）200 直出；
池里没有的 `Android/assetbundles/EF/EF65…`（shader 042，9 MB）6.4 s 内完成「查卷→拉 tar→解出→返回」200。

## 接口

| 方法 & 路径 | 说明 |
|---|---|
| `GET /dl/resources/Android/assetbundles/<xx>/<hash>` | 与官方同构；hash 前缀不等于 `<xx>` 时 400 |
| `GET /dl/resources/Generic/<xx>/<hash>` | 同上（sound/movie/font/master 走这个） |
| `GET /api/locate?name=<逻辑名>` | 逻辑名 → `{name,hash,size,volume,category}`；例 `master.mdb.lz4` → hash `3EQS…`、vol 44 |
| `GET /api/stats` | 汇总统计（`data/stats.json`） |
| `GET /healthz` | `ok` |

- 支持 `Range: bytes=a-b`（206），大文件可断点续传。
- 无鉴权：只读、只暴露公开归档里的字节，内网/本机用即可；放公网请套一层反代限速。

## 三种部署姿势

| 场景 | 做法 |
|---|---|
| 开发机/内网测试（最简） | `node src/mirror-server.mjs --pool pool --port 8765`，app 的 `assetBaseUrl=http://<局域网IP>:8765` |
| 手机端离线自用 | 把 tar 直接放手机存储，起一个同逻辑的本地 HTTP（或把池放进 app 私有目录）；按需解卷见 `restore.mjs` |
| 公网自建 CDN | 把 `pool/bundles/**` 铺到对象存储（R2/S3/OSS），桶策略 `公开读`；对象 key 就写 `Android/assetbundles/<xx>/<hash>` 或 `Generic/<xx>/<hash>`，URL 前缀即 base。或直接反代 `mirror-server` |

> 不建议把 60 GiB 直接放进 Cloudflare Pages / GitHub Pages（单文件与体积限制）。
> 对象存储 + 按需回源（上面 mirror 逻辑）更适合。

## 与原 CDN 的差异 / 注意

- **没有 category manifest 本体**：官方 `Manifest/...` 还带 AB 解密 key。归档只有「资源 + 逻辑名 + size + sha256」。要完整复刻官方 `AssetBundleManifest`（依赖关系、AB key）需另取官方 manifest，同样只能走 GitHub Actions。
- **没有版本/热更语义**：CDN 上同 hash 不同版本目录；本桥只有 `assets-v1` 这一套快照。要更新就重打卷。
- **首包延迟**：按需拉卷时首次要下整卷 tar（最大 1.5 GiB）。持久保留 `pool/_tars` 或预先 `restore --all` 可消除。
- 目前 tar 解包用系统 `tar`（`execFileSync`），本地/linux 可用；Android 端可换纯 JS tar 解析或预解包。
- 下载 tar 一次进内存（`arrayBuffer`）；1.5 GiB 卷内存吃紧时改成流式写盘（`Readable.fromWeb(r.body).pipe(fs.createWriteStream(...))`）。

## app 侧要改的只有一处

```kotlin
// 之前：官方 host（锁日区）
const val ASSET_BASE = "https://prd-storage-game-umamusume.akamaized.net"
// 之后：你的桥
const val ASSET_BASE = "http://192.168.x.x:8765"
```

## 和「下载」的关系（为什么不再走 Actions 抓 CDN）

CDN 锁日区（本地一律 403），抓取只能由 GitHub Actions 的日区 runner 完成，这一步已在 `uma-offline` 的 `ci/android/archive.mjs` 收尾（75/75 卷）。
本仓的桥 **只消费已归档的 Release**：不重抓、不重下已完成卷，相当于「归档是源，桥是分发」。