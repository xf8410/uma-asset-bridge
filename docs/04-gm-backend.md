# 04 · GM 后台：权限模型与接口

定位：**自研客户端的后台**，分两层——
1. **资源侧 GM**（本仓 `gm-server.mjs` 直接实现）：看资源统计、按逻辑名查资源、查审计。
2. **玩法侧 GM**（转发给 `uma-ps`）：育成中的胡萝卜、金币、属性、支援卡等级…官方私服那边已有 `POST /api/runs/{id}/gm`。

## 权限模型（最小可用）

- `Authorization: Bearer <token>`。
- `GM_TOKEN` → 角色 `gm`；`ADMIN_TOKEN`（可选，不设则不启用）→ 角色 `admin`。
- 无 token 或 token 不符 → `401`。
- 每次写操作（`POST /api/gm/runs/:id`）无论转发成功与否都落一条审计：`data/audit.jsonl`（`ts/role/run/op/key/value/dryRun?/status?`）。

> 这是原型：单 token、无会话、无 IP 白名单。上线前至少要做：token 从环境变量读（默认 `dev-gm-token` 只能本机）、HTTPS 反代、按角色限制可用 key。

## 接口

| 方法 & 路径 | 鉴权 | 说明 |
|---|---|---|
| `GET /api/health` | 无 | `{ok, umaPs: bool}` |
| `GET /api/assets/stats` | 无 | `data/stats.json`（75 卷 / 377,077 条 / 59.889 GiB…） |
| `GET /api/assets/lookup?name=…` | 无 | 逻辑名 → `{hash,size,volume,category}` |
| `GET /api/gm/whoami` | Bearer | `{role:"gm"|"admin"}` |
| `POST /api/gm/runs/:id` | Bearer | body `{"op":"add"|"set","key":"…","value":…}`；无 `--uma-ps` 时 dry-run 并记审计 |
| `GET /api/gm/audit?limit=20` | Bearer | 最近 N 条审计（≤200） |

允许的 `key`（与 uma-ps GM 对齐）：
`carrots, coins, skill_pt, fans, speed, stamina, power, guts, wiz, vital, motivation, friendship, card_level, limit_break, skin`。
非法 `op/key` → `400` 并回 `allowedKeys`。

## 启动

```bash
# 仅资源侧 + dry-run
GM_TOKEN=your-secret node src/gm-server.mjs --port 8787

# 接上 uma-ps（真正写进存档）
GM_TOKEN=your-secret ADMIN_TOKEN=your-admin node src/gm-server.mjs --port 8787 --uma-ps http://127.0.0.1:8000
```

实测（本机）：无 token 401；带 token `POST /api/gm/runs/r1 {"op":"add","key":"carrots","value":1000}` → `200 {"ok":true,"dryRun":true,…}`；`/api/gm/audit` 读到该条记录。

## 转发到 uma-ps 的契约

```
POST {UMA_PS_BASE}/api/runs/{id}/gm
body: {"op":"add"|"set","key":"<上面 15 个之一>","value":<number|string>}
→ 原状态码透传；响应体截前 500 字符回显（upstream）
```

字段清单出处：`uma-ps/docs/GM后台.md`。uma-ps 是 Python FastAPI，若它以后加了新 key，要同步改 `GM_KEYS`（`src/gm-server.mjs` 第 31 行）。

## 管理面板（可选，后面做）

- 纯静态 HTML + fetch 调上面接口即可（放 `gm-server` 的 `/admin` 路径，或单独 Pages）。
- 这正是 HTML 唯一合适的用途：**GM 后台的网页控制台**；游戏画面仍然是原生 Android GLES。

## 后面可以加的

- 资源侧 GM：`POST /api/gm/assets/warm`（预热某卷）、`/reload-manifest`。
- 玩法侧：读存档（`/api/gm/runs/:id` 查询）、批量操作、操作原因字段 `reason`。
- 账号：多 GM 账号 + 角色分级（viewer / gm / admin）。