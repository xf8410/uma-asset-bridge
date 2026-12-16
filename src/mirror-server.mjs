#!/usr/bin/env node
// mirror-server.mjs — 本地 CDN 镜像：URL 形状和官方 CDN 一致，app 只改 base URL
//
//   GET /dl/resources/Android/assetbundles/<xx>/<hash>   → pool/bundles/<xx>/<hash>
//   GET /dl/resources/Generic/<xx>/<hash>               → 同上（sound/movie/font/master 在官方 CDN 走 Generic）
//   GET /api/locate?name=<逻辑名>                        → {name,hash,size,volume,category}
//   GET /healthz
//
// 资源池里没有的 hash：查 manifest 得到卷号 → 从 GitHub Release 按需下载该卷 tar（缓存在 pool/_tars）
// → 只解出这一个成员 → 返回（等价于「自建 CDN」，15 个 uma-android-assets-XX 仓库是它的分片）。
//
// 用法：node src/mirror-server.mjs [--data data] [--pool pool] [--port 8765] [--owner xf8410]
import fs from 'node:fs';
import path from 'node:path';
import http from 'node:http';
import {execFileSync} from 'node:child_process';

const arg = (k, d) => { const i = process.argv.indexOf('--' + k); return i >= 0 ? process.argv[i + 1] : d; };
const dataDir = arg('data', 'data');
const pool = arg('pool', 'pool');
const port = Number(arg('port', '8765'));
const owner = arg('owner', 'xf8410');

const byName = new Map();
const byHash = new Map();
for (const line of fs.readFileSync(path.join(dataDir, 'manifest.jsonl'), 'utf8').split('\n')) {
  if (!line) continue;
  const e = JSON.parse(line);
  byName.set(e.name, {hash: e.hash, size: e.size, volume: e.volume, category: e.category});
  byHash.set(e.hash, {volume: e.volume, category: e.category});
}
console.log(`index: ${byName.size} names, ${byHash.size} hashes`);
fs.mkdirSync(path.join(pool, 'bundles'), {recursive: true});
fs.mkdirSync(path.join(pool, '_tars'), {recursive: true});

const locks = new Map();
function ensureBundle(hash) {
  const xx = hash.slice(0, 2);
  const dst = path.join(pool, 'bundles', xx, hash);
  if (fs.existsSync(dst) && fs.statSync(dst).size > 0) return Promise.resolve(dst);
  if (locks.has(hash)) return locks.get(hash);
  const job = (async () => {
    const meta = byHash.get(hash);
    if (!meta) return null;
    const vv = String(meta.volume).padStart(3, '0');
    const repo = `uma-android-assets-${String(Math.floor((meta.volume - 1) / 5) + 1).padStart(2, '0')}`;
    const tarName = `android-${vv}-${meta.category}.tar`;
    const tarPath = path.join(pool, '_tars', tarName);
    if (!fs.existsSync(tarPath) || fs.statSync(tarPath).size === 0) {
      const url = `https://github.com/${owner}/${repo}/releases/download/assets-v1/${tarName}`;
      console.log('fetch tar', url);
      const r = await fetch(url, {headers: {'User-Agent': 'uma-asset-bridge'}});
      if (!r.ok) throw new Error('tar HTTP ' + r.status);
      fs.writeFileSync(tarPath, Buffer.from(await r.arrayBuffer()));
    }
    execFileSync('tar', ['-xf', tarPath, '-C', pool, `bundles/${xx}/${hash}`], {stdio: 'inherit'});
    return fs.existsSync(dst) ? dst : null;
  })().finally(() => locks.delete(hash));
  locks.set(hash, job);
  return job;
}

const MIME = 'application/octet-stream';
const server = http.createServer(async (req, res) => {
  try {
    const u = new URL(req.url, 'http://localhost');
    if (u.pathname === '/healthz') { res.writeHead(200); return res.end('ok'); }
    if (u.pathname === '/api/locate') {
      const name = u.searchParams.get('name') || '';
      const e = byName.get(name);
      res.writeHead(e ? 200 : 404, {'Content-Type': 'application/json'});
      return res.end(JSON.stringify(e ? {name, ...e} : {error: 'not found', name}));
    }
    if (u.pathname === '/api/stats') {
      res.writeHead(200, {'Content-Type': 'application/json'});
      return res.end(fs.readFileSync(path.join(dataDir, 'stats.json')));
    }
    const m = u.pathname.match(/^\/dl\/resources\/(?:Android\/assetbundles|Generic)\/([0-9A-Za-z]{2})\/([0-9A-Za-z]+)$/);
    if (m) {
      const hash = m[2];
      if (hash.slice(0, 2) !== m[1]) { res.writeHead(400); return res.end('bad prefix'); }
      const p = await ensureBundle(hash);
      if (!p) { res.writeHead(404); return res.end('not in manifest'); }
      const st = fs.statSync(p);
      const range = req.headers.range;
      if (range) {
        const mm = /^bytes=(\d*)-(\d*)$/.exec(range);
        let start = mm && mm[1] ? Number(mm[1]) : 0, end = mm && mm[2] ? Number(mm[2]) : st.size - 1;
        if (start > end || end >= st.size) { res.writeHead(416, {'Content-Range': `bytes */${st.size}`}); return res.end(); }
        res.writeHead(206, {'Content-Type': MIME, 'Content-Length': end - start + 1,
          'Content-Range': `bytes ${start}-${end}/${st.size}`, 'Accept-Ranges': 'bytes'});
        return fs.createReadStream(p, {start, end}).pipe(res);
      }
      res.writeHead(200, {'Content-Type': MIME, 'Content-Length': st.size, 'Accept-Ranges': 'bytes'});
      return fs.createReadStream(p).pipe(res);
    }
    res.writeHead(404, {'Content-Type': 'application/json'});
    res.end(JSON.stringify({error: 'no route', path: u.pathname}));
  } catch (e) {
    console.error(e);
    res.writeHead(500); res.end(String(e && e.message || e));
  }
});
server.listen(port, () => console.log(`mirror server on http://127.0.0.1:${port}  (pool=${pool})`));