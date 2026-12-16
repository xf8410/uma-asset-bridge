#!/usr/bin/env node
// restore.mjs — 把归档卷下载/解包到本地资源池（hash 池：pool/bundles/<xx>/<hash>）
//
// 用法：
//   node src/restore.mjs --volumes 44,45 --pool pool [--verify]
//   node src/restore.mjs --all --pool pool
//   node src/restore.mjs --volumes 45 --pool pool --logical pool/logical   # 按逻辑名硬链接一份目录树
//
// 前置：先跑过 node src/build-index.mjs（需要 data/volumes.json + data/voljson/vol-NNN.json）
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import {execFileSync} from 'node:child_process';

const arg = (k, d) => { const i = process.argv.indexOf('--' + k); return i >= 0 ? process.argv[i + 1] : d; };
const flag = (k) => process.argv.includes('--' + k);
const dataDir = arg('data', 'data');
const pool = arg('pool', 'pool');
const logical = arg('logical', '');
const owner = arg('owner', 'xf8410');
const verify = flag('verify') || flag('all');

const volumesMeta = JSON.parse(fs.readFileSync(path.join(dataDir, 'volumes.json'), 'utf8'));
let want;
if (flag('all')) want = volumesMeta.map((v) => v.volume);
else {
  const s = arg('volumes', '');
  if (!s) { console.error('usage: node src/restore.mjs --volumes 44,45 --pool pool | --all --pool pool'); process.exit(1); }
  want = s.split(',').map(Number).filter(Boolean);
}

const tarDir = path.join(pool, '_tars');
fs.mkdirSync(tarDir, {recursive: true});
fs.mkdirSync(path.join(pool, 'bundles'), {recursive: true});

const sha256 = (p) => crypto.createHash('sha256').update(fs.readFileSync(p)).digest('hex');

for (const v of want) {
  const meta = volumesMeta.find((x) => x.volume === v);
  if (!meta) throw new Error('unknown volume ' + v);
  const vv = String(v).padStart(3, '0');
  const tarPath = path.join(tarDir, meta.tar);
  if (!fs.existsSync(tarPath) || fs.statSync(tarPath).size === 0) {
    const url = `https://github.com/${owner}/${meta.repo.split('/')[1]}/releases/download/assets-v1/${meta.tar}`;
    console.error(`download vol ${v} <- ${url}`);
    const r = await fetch(url, {headers: {'User-Agent': 'uma-asset-bridge'}});
    if (!r.ok) throw new Error(`download ${meta.tar} -> HTTP ${r.status}`);
    const buf = Buffer.from(await r.arrayBuffer());
    fs.writeFileSync(tarPath, buf);
  }
  execFileSync('tar', ['-xf', tarPath, '-C', pool], {stdio: 'inherit'});
  console.error(`extracted vol ${v} (${meta.category}) -> ${pool}/bundles`);

  if (verify) {
    const j = JSON.parse(fs.readFileSync(path.join(dataDir, 'voljson', `vol-${vv}.json`), 'utf8'));
    let ok = 0, bad = 0;
    for (const e of j.entries) {
      const p = path.join(pool, 'bundles', e.hash.slice(0, 2), e.hash);
      let good = fs.existsSync(p) && fs.statSync(p).size === Number(e.size);
      if (good && e.sha256) good = sha256(p) === e.sha256;
      if (good) ok++; else { bad++; console.error('  BAD', e.name, e.hash); }
    }
    console.log(`vol ${v}: verify ${ok}/${j.entries.length} ok, bad=${bad}`);
    if (bad) process.exitCode = 1;
  }
  if (logical) {
    const j = JSON.parse(fs.readFileSync(path.join(dataDir, 'voljson', `vol-${vv}.json`), 'utf8'));
    let n = 0;
    for (const e of j.entries) {
      const src = path.join(pool, 'bundles', e.hash.slice(0, 2), e.hash);
      const rel = e.name.replace(/^\/+/, '').replace(/\.\./g, '_');
      const dst = path.join(logical, rel);
      fs.mkdirSync(path.dirname(dst), {recursive: true});
      if (fs.existsSync(dst)) fs.rmSync(dst);
      try { fs.linkSync(src, dst); } catch { fs.copyFileSync(src, dst); }
      n++;
    }
    console.log(`vol ${v}: logical view ${n} files -> ${logical}`);
  }
}
console.log('done:', want.length, 'volume(s)');