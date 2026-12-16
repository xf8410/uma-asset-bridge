# 01 · 怎么拼：75 卷 → 一套可用资源

## 归档的数据形状

```
xf8410/uma-android-assets-01 … -15        （每仓 5 卷，一个 Release assets-v1）
  ├─ android-001-story.tar                 tar 内：bundles/<xx>/<hash> + vol-index.json
  ├─ vol-001.json                          {repo, volume, category, start, count, files, missing,
  │                                          bytes, generatedAt, entries:[{name,hash,size,cs,sha256}], missingRows:[]}
  …
  └─ android-075-movie.tar / vol-075.json
```

- `bundles/<xx>/<hash>`：CDN 原始字节，文件名就是 CDN 的 hash（`xx` = hash 前两位）。
  大小写敏感；`hash` 32 位大写字母数字（不是 hex）。
- `name`：官方逻辑资源名，含目录结构（`bg/bg_0001_00120`、`sound/s/snd_sfx_...acb`、`uianimation/flash/...`、`home/camera/home_camera_layout10001`…）。
- 卷与卷之间**无重复**：377,077 条 name 全局唯一（已核对）。按分类/名字排序后按 ~1.45 GiB 切卷。

## 三条拼法，按用途选

### A. hash 池 + manifest（推荐，自研引擎用这个）

```
pool/bundles/<xx>/<hash>        ← tar 原样解出来就是它
data/manifest.jsonl             ← 377,077 行，name→hash 的唯一真源
```

```bash
node src/build-index.mjs --out data          # 只下 vol json（~80 MB）→ manifest.jsonl
node src/restore.mjs --all --pool pool       # 下 75 卷 tar（60.269 GiB）解到池里
```

manifest 每行：`{"name","hash","size","sha256","volume","category"}`。
客户端只需 `name → hash → pool/bundles/<xx>/<hash>`，不需要真的按逻辑名存文件。

### B. 逻辑名目录（给只认路径的旧工具/脚本）

```bash
node src/restore.mjs --volumes 45 --pool pool --logical pool/logical
# → pool/logical/sound/s/snd_sfx_...acb  （硬链接，不额外占空间）
```

`name` 原样当相对路径（`bg/bg_0001_00120`）。含空格/特殊字符的名字注意转义；不建议当唯一存储，hash 池才是真源。

### C. 完全不落盘：按需取（给手机/小存储设备）

`mirror-server` 查 manifest → 得卷号 → 拉该卷 tar（缓存）→ 只解出这个 hash → 返回。见 `02-cdn-bridge.md`。
代价：第一次请求某卷会下载整卷（≤1.45 GiB），之后同卷命中缓存。

## 校验

```bash
node src/restore.mjs --volumes 44 --pool pool --verify
# vol 44: verify 1/1 ok, bad=0
```

- `--verify` 对每个 entry 检查 `size` 与 `sha256`（vol json 的 `sha256` 是下载后本地算的，逐文件）。
- 汇总级核对：`data/stats.json` 的 `entries=377077 / uniqueNames=377077 / missing=0 / bytes=64305201979`。
- tar 层核对（之前做过的 verify）：每卷 tar `bundles/**` 普通文件条目 == vol json 的 `files`；`vol-index.json` 与 Release 的 vol json 字节一致。

## 成本与坑

| 项 | 值 |
|---|---|
| 75 卷 tar 合计 | 64,712,816,640 B = 60.269 GiB（含 tar 头/补齐/index；内容 59.889 GiB） |
| 最大卷 tar | vol 001 story 1,616,558,080 B = 1.506 GiB |
| 文件数最多的一卷 | vol 001 story 57,549 个文件（小文件多，解包慢些） |
| 最小卷 | vol 033 challengematch 1 条 / vol 042 shader 1 条 / vol 043 font 1 条 / vol 044 master 1 条 |

- **不要重新压缩 tar**：tar 里就是原始字节，解开即用。
- **磁盘**：全量池 ≈ 62 GiB（+60 GiB 的 tar 缓存，若保留）；可以先按卷删 tar（`pool/_tars`）。
- **解锁到错误位置**：`tar -xf tar -C pool` 会把 `bundles/` 铺在 pool 根下，别解到别的目录。
- **不要把 87 MB 的 manifest.jsonl 提交进 git**（`data/` 已在 `.gitignore`；用脚本生成）。