#!/usr/bin/env node
// gm-server.mjs — 最小「后台 + GM 权限」原型（零依赖 node:http）
//
// 定位：资源侧 GM（查资源、看统计、看审计）+ 玩法侧 GM 的转发口。
// 真正的育成玩法 GM 在 uma-ps：POST {UMA_PS_BASE}/api/runs/{id}/gm  {"op":"add"|"set","key":"...","value":...}
// 本服务校验 token 后原样转发，并把每次写操作记到 data/audit.jsonl（可审计）。
//
// 用法：
//   GM_TOKEN=secret node src/gm-server.mjs [--port 8787] [--data data] [--uma-ps http://127.0.0.1:8000]
//
// 鉴权：Authorization: Bearer <GM_TOKEN>（gm 权限）或 <ADMIN_TOKEN>（admin）
// 接口：
//   GET  /api/health
//   GET  /api/assets/stats
//   GET  /api/assets/lookup?name=bg/bg_0001_00120
//   GET  /api/gm/whoami
//   POST /api/gm/runs/:id       {"op":"add","key":"carrots","value":1000}
//   GET  /api/gm/audit?limit=20
import fs from 'node:fs';
import path from 'node:path';
import http from 'node:http';

const arg = (k, d) => { const i = process.argv.indexOf('--' + k); return i >= 0 ? process.argv[i + 1] : d; };
const port = Number(arg('port', process.env.PORT || 8787));
const dataDir = arg('data', 'data');
const umaPs = arg('uma-ps', process.env.UMA_PS_BASE || '');
const GM_TOKEN = process.env.GM_TOKEN || 'dev-gm-token';
const ADMIN_TOKEN = process.env.ADMIN_TOKEN || '';

// uma-ps GM 支持的字段（见 uma-ps/docs/GM后台.md）
const GM_KEYS = new Set(['carrots', 'coins', 'skill_pt', 'fans', 'speed', 'stamina', 'power', 'guts', 'wiz',
  'vital', 'motivation', 'friendship', 'card_level', 'limit_break', 'skin']);

let byName = new Map();
try {
  for (const line of fs.readFileSync(path.join(dataDir, 'manifest.jsonl'), 'utf8').split('\n')) {
    if (!line) continue;
    const e = JSON.parse(line);
    byName.set(e.name, {hash: e.hash, size: e.size, volume: e.volume, category: e.category});
  }
} catch { /* manifest 还没生成：lookup 会返回 404，其它接口照常 */ }

function roleOf(req) {
  const h = req.headers.authorization || '';
  const t = h.startsWith('Bearer ') ? h.slice(7) : '';
  if (!t) return null;
  if (ADMIN_TOKEN && t === ADMIN_TOKEN) return 'admin';
  if (t === GM_TOKEN) return 'gm';
  return null;
}
const send = (res, code, obj) => {
  res.writeHead(code, {'Content-Type': 'application/json; charset=utf-8'});
  res.end(JSON.stringify(obj));
};
const readBody = (req) => new Promise((resolve) => {
  const c = []; req.on('data', (d) => c.push(d)); req.on('end', () => {
    try { resolve(JSON.parse(Buffer.concat(c).toString() || '{}')); } catch { resolve(null); }
  });
});
function audit(rec) {
  try { fs.appendFileSync(path.join(dataDir, 'audit.jsonl'), JSON.stringify(rec) + '\n'); } catch {}
}

const server = http.createServer(async (req, res) => {
  try {
    const u = new URL(req.url, 'http://localhost');
    if (u.pathname === '/api/health') return send(res, 200, {ok: true, umaPs: !!umaPs});

    if (u.pathname === '/api/assets/stats') {
      try { return send(res, 200, JSON.parse(fs.readFileSync(path.join(dataDir, 'stats.json'), 'utf8'))); }
      catch { return send(res, 404, {error: 'run build-index first'}); }
    }
    if (u.pathname === '/api/assets/lookup') {
      const name = u.searchParams.get('name') || '';
      const e = byName.get(name);
      return send(res, e ? 200 : 404, e ? {name, ...e} : {error: 'not found', name});
    }
    if (u.pathname === '/api/gm/whoami') {
      const role = roleOf(req);
      return role ? send(res, 200, {role}) : send(res, 401, {error: 'unauthorized'});
    }
    if (u.pathname === '/api/gm/audit') {
      if (!roleOf(req)) return send(res, 401, {error: 'unauthorized'});
      const limit = Math.min(200, Number(u.searchParams.get('limit') || 20));
      try {
        const lines = fs.readFileSync(path.join(dataDir, 'audit.jsonl'), 'utf8').trim().split('\n').filter(Boolean).slice(-limit);
        return send(res, 200, {records: lines.map((l) => JSON.parse(l))});
      } catch { return send(res, 200, {records: []}); }
    }
    const m = u.pathname.match(/^\/api\/gm\/runs\/([A-Za-z0-9_-]+)$/);
    if (m && req.method === 'POST') {
      const role = roleOf(req);
      if (!role) return send(res, 401, {error: 'unauthorized'});
      const body = await readBody(req);
      if (!body || !GM_KEYS.has(body.key) || !['add', 'set'].includes(body.op)) {
        return send(res, 400, {error: 'bad op/key', allowedKeys: [...GM_KEYS]});
      }
      const rec = {ts: new Date().toISOString(), role, run: m[1], op: body.op, key: body.key, value: body.value};
      if (!umaPs) {
        rec.dryRun = true; audit(rec);
        return send(res, 200, {ok: true, dryRun: true, record: rec, hint: 'set --uma-ps to forward to uma-ps'});
      }
      const r = await fetch(`${umaPs.replace(/\/$/, '')}/api/runs/${encodeURIComponent(m[1])}/gm`, {
        method: 'POST', headers: {'Content-Type': 'application/json'},
        body: JSON.stringify({op: body.op, key: body.key, value: body.value}),
      });
      rec.status = r.status; audit(rec);
      const txt = await r.text();
      return send(res, r.status, {ok: r.ok, upstream: txt.slice(0, 500), record: rec});
    }
    send(res, 404, {error: 'no route', path: u.pathname});
  } catch (e) {
    console.error(e); send(res, 500, {error: String(e && e.message || e)});
  }
});
server.listen(port, () => console.log(`gm-server on http://127.0.0.1:${port} (GM_TOKEN ${GM_TOKEN === 'dev-gm-token' ? '默认 dev-gm-token' : '已设置'})`));