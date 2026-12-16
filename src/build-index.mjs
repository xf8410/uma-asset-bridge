#!/usr/bin/env node
// build-index.mjs — 把 75 份 vol-*.json 合并成一份统一的资源清单（name → hash → 卷）
//
// 输入：xf8410/uma-android-assets-01..15 的 assets-v1 Release 里的 vol-NNN.json（公开，无需 token）
// 输出（默认 data/）：
//   manifest.jsonl   377,077 行，每行 {"name","hash","size","sha256","volume","category"}
//   volumes.json     75 卷元数据（卷号/分类/仓库/tar/文件数/字节）
//   stats.json       汇总（entries/missing/bytes/categories）
//   voljson/vol-NNN.json  原始 vol json 备份（restore --verify 用）
//
// 用法：
//   node src/build-index.mjs [--out data] [--owner xf8410] [--concurrency 8]
import fs from 'node:fs';
import path from 'node:path';

const arg = (k, d) => { const i = process.argv.indexOf('--' + k); return i >= 0 ? process.argv[i + 1] : d; };
const owner = arg('owner', 'xf8410');
const outDir = arg('out', 'data');
const concurrency = Number(arg('concurrency', '8'));

fs.mkdirSync(path.join(outDir, 'voljson'), {recursive: true});

const VOLUMES = 75;
const repoOf = (v) => `uma-android-assets-${String(Math.floor((v - 1) / 5) + 1).padStart(2, '0')}`;
const volUrl = (v) =>
  `https://github.com/${owner}/${repoOf(v)}/releases/download/assets-v1/vol-${String(v).padStart(3, '0')}.json`;

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
async function fetchJson(url, tries = 4) {
  let err;
  for (let i = 0; i < tries; i++) {
    try {
      const r = await fetch(url, {headers: {'User-Agent': 'uma-asset-bridge'}});
      if (!r.ok) throw new Error(`HTTP ${r.status} ${url}`);
      return await r.json();
    } catch (e) { err = e; await sleep(700 * (i + 1)); }
  }
  throw err;
}

const results = new Array(VOLUMES);
let next = 0;
await Promise.all(Array.from({length: concurrency}, async () => {
  while (next < VOLUMES) {
    const v = ++next;
    const j = await fetchJson(volUrl(v));
    fs.writeFileSync(path.join(outDir, 'voljson', `vol-${String(v).padStart(3, '0')}.json`), JSON.stringify(j));
    results[v - 1] = j;
    console.error(`vol ${v}: ${j.category} files=${j.files} missing=${j.missing} bytes=${j.bytes}`);
  }
}));

const manifestPath = path.join(outDir, 'manifest.jsonl');
const out = fs.createWriteStream(manifestPath);
const volumes = [];
let entries = 0, missing = 0, bytes = 0;
const names = new Set();

for (const j of results) {
  const vv = String(j.volume).padStart(3, '0');
  volumes.push({
    volume: j.volume, category: j.category, repo: `${owner}/${repoOf(j.volume)}`,
    tar: `android-${vv}-${j.category}.tar`, files: j.files, missing: j.missing,
    count: j.count, bytes: j.bytes, generatedAt: j.generatedAt,
  });
  entries += j.files; missing += j.missing; bytes += j.bytes;
  for (const e of j.entries) {
    names.add(e.name);
    out.write(JSON.stringify({name: e.name, hash: e.hash, size: e.size, sha256: e.sha256, volume: j.volume, category: j.category}) + '\n');
  }
}
out.end();
await new Promise((r) => out.on('close', r));

const stats = {
  generatedAt: new Date().toISOString(), owner, volumes: volumes.length,
  categories: new Set(volumes.map((v) => v.category)).size,
  entries, missing, bytes, uniqueNames: names.size,
  gib: +(bytes / 1024 ** 3).toFixed(3),
};
fs.writeFileSync(path.join(outDir, 'volumes.json'), JSON.stringify(volumes, null, 1));
fs.writeFileSync(path.join(outDir, 'stats.json'), JSON.stringify(stats, null, 1));
console.log(`manifest.jsonl: ${entries} entries, ${stats.uniqueNames} unique names, ${stats.gib} GiB, missing=${missing}`);
if (entries !== stats.uniqueNames) console.error('WARNING: duplicate names detected (entries != uniqueNames)');