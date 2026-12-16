#!/usr/bin/env node
'use strict';
/** lz4frame.js — LZ4 帧解码（支持 linked blocks） */
const fs = require('fs');

function decodeFrame(raw) {
  if (!(raw.length >= 4 && raw[0] === 4 && raw[1] === 0x22 && raw[2] === 0x4d && raw[3] === 0x18)) {
    return { data: raw, linked: false, blocks: 0, note: '非 LZ4 帧' };
  }
  const flg = raw[4];
  const bd = raw[5];
  const linked = !(flg & 0x20);          // bit5=0 → linked blocks
  const hasChecksum = !!(flg & 0x10);    // block checksum
  const hasContentSize = !!(flg & 0x08);
  const hasDictID = !!(flg & 0x01);
  const hasContentChecksum = !!(flg & 0x04);
  let p = 6;
  let contentSize = -1;
  if (hasContentSize) { contentSize = Number(raw.readBigUInt64LE(p)); p += 8; }
  if (hasDictID) p += 4;
  p += 1;                                 // header checksum

  // 预分配：尽量用 contentSize，否则动态增长
  let dst = Buffer.alloc(contentSize > 0 ? contentSize : 64 * 1024 * 1024);
  let op = 0;
  let blockCount = 0;

  while (p + 4 <= raw.length) {
    const sz = raw.readUInt32LE(p); p += 4;
    const last = !!(sz & 0x80000000);
    const n = sz & 0x7fffffff;
    if (n === 0) { if (last) break; else continue; }
    if (p + n > raw.length) break;
    const blk = raw.subarray(p, p + n); p += n;
    blockCount++;

    // 解这一块
    let ip = 0;
    const blockStart = op;              // linked 模式下 match 可以回溯到前面块
    while (ip < blk.length) {
      const t = blk[ip++];
      let lit = t >>> 4;
      if (lit === 15) { let x; do { x = blk[ip++]; lit += x; } while (x === 255 && ip < blk.length); }
      if (lit > 0) {
        if (ip + lit > blk.length) break;
        if (op + lit > dst.length) {
          const nd = Buffer.alloc(dst.length * 2); dst.copy(nd, 0, 0, op); dst = nd;
        }
        blk.copy(dst, op, ip, ip + lit); ip += lit; op += lit;
      }
      if (ip + 1 >= blk.length) break;
      const off = blk[ip] | (blk[ip + 1] << 8); ip += 2;
      if (off === 0 || off > op) break;
      let ml = t & 15;
      if (ml === 15) { let x; do { x = blk[ip++]; ml += x; } while (x === 255 && ip < blk.length); }
      ml += 4;
      if (op + ml > dst.length) {
        const nd = Buffer.alloc(dst.length * 2); dst.copy(nd, 0, 0, op); dst = nd;
      }
      let from = op - off;
      for (let i = 0; i < ml; i++) dst[op++] = dst[from++];
    }

    if (hasChecksum) p += 4;
    if (last) break;
  }
  return { data: dst.subarray(0, op), linked, blocks: blockCount, note: `LZ4帧 linked=${linked} blocks=${blockCount} → ${op}B` };
}

module.exports = { decodeFrame };

if (require.main === module) {
  const f = process.argv[2];
  if (!f) { console.log('用法: node lz4frame.js <file> [out]'); process.exit(1); }
  const raw = fs.readFileSync(f);
  const r = decodeFrame(raw);
  console.log(r.note);
  if (process.argv[3]) { fs.writeFileSync(process.argv[3], r.data); console.log(`→ ${process.argv[3]}`); }
}
