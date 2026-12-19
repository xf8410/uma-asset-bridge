#!/usr/bin/env node
'use strict';
/** manifest_parse.js — 赛马娘 manifest 解析器（保留 key 字段） */
const fs = require('fs');
const crypto = require('crypto');
const B32 = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567';
function b32encode(buf){
  let bits=0,acc=0,out='';
  for(const b of buf){ acc=(acc<<8)|b; bits+=8; while(bits>=5){ bits-=5; out+=B32[(acc>>bits)&0x1f]; } }
  if(bits>0) out+=B32[(acc<<(5-bits))&0x1f];
  return out;
}
function readVlq(d,off){ let v=0,c=0; while(c<9){ const b=d[off]; off+=1; v|=(b&0x7f); if(!(b&0x80)) return [v,off]; v<<=7; c+=1; } return [v,off]; }
function readUnum(d,off,n){ let v=0n; for(let i=0;i<n;i++) v=(v<<8n)|BigInt(d[off+i]); return [v,off+n]; }
function readText(d,off){ const s=off; while(off<d.length&&d[off]!==0) off+=1; return [d.toString('utf8',s,off),off+1]; }
function header(d){
  let start=2;
  for(const c of [2,4,0,6]){
    if(c+6<=d.length){ const hs=(d[c]<<8)|d[c+1],rc=d[c+2]; if(hs<=512&&rc>0&&rc<250){ start=c; break; } }
  }
  let off=start;
  let r=readUnum(d,off,2); off=r[1];
  r=readVlq(d,off); const rows=r[0]; off=r[1];
  r=readVlq(d,off); off=r[1];
  r=readVlq(d,off); off=r[1];
  r=readVlq(d,off); const scount=r[0]; off=r[1];
  for(let i=0;i<scount;i++){ const t=d[off]; off+=1; if(t===33||t===49||t===65){ r=readVlq(d,off); off=r[1]; } }
  return [rows,off];
}
function b32sha1(cs,size,name){
  const h=crypto.createHash('sha1');
  const b1=Buffer.alloc(8); b1.writeBigUInt64BE(BigInt(cs));
  const b2=Buffer.alloc(8); b2.writeBigUInt64BE(BigInt(size));
  h.update(b1); h.update(b2); h.update(Buffer.from(name,'utf8'));
  return b32encode(h.digest());
}
/**
 * 解析完整 manifest
 * ★ rows 只是「首行数提示」，实际要读到文件末尾（分页）
 */
function parseFull(d){
  const hr=header(d); let off=hr[1];
  const out=[];
  let guard=0;
  while (off + 24 <= d.length && guard++ < 500000) {
    let r, startOff = off;
    try {
      r=readText(d,off); const name=r[0]; off=r[1];
      if (off <= startOff) break;
      r=readText(d,off); const deps=r[0]; off=r[1];
      r=readVlq(d,off); off=r[1];
      r=readVlq(d,off); const group=r[0]; off=r[1];
      r=readVlq(d,off); const size=r[0]; off=r[1];
      r=readUnum(d,off,8); const cs=r[0]; off=r[1];
      r=readUnum(d,off,8); const key=r[0]; off=r[1];
      if (off > d.length) break;
      out.push({name,deps,group,size,cs:String(cs),key:String(key),hash:b32sha1(cs,size,name)});
    } catch (e) { break; }
  }
  return out;
}
function parseSimple(d){
  const hr=header(d); let off=hr[1];
  const out=[];
  let guard=0;
  while (off + 16 <= d.length && guard++ < 500000) {
    let r, startOff = off;
    try {
      r=readText(d,off); const name=r[0]; off=r[1];
      if (off <= startOff) break;
      r=readVlq(d,off); const size=r[0]; off=r[1];
      r=readUnum(d,off,8); const cs=r[0]; off=r[1];
      if (off > d.length) break;
      out.push({name,size,cs:String(cs),hash:b32sha1(cs,size,name)});
    } catch (e) { break; }
  }
  return out;
}
function extractBlock(raw){
  if(!raw||raw.length===0) return {data:Buffer.alloc(0),note:"empty/null"};
  // LZ4 帧完整解码（多块 linked/independent + EndMark + 可选块校验跳过）。
  // 旧实现只截取首块压缩字节当明文 → 名称乱码、行数截断、hash 错位（2026-12-14 L075 修复）。
  if(!(raw.length>=4&&raw[0]===4&&raw[1]===0x22&&raw[2]===0x4d&&raw[3]===0x18)) return {data:raw,note:`原始 ${raw.length}B`};
  const flg=raw[4];
  const independent=!!(flg&0x20), hasChecksum=!!(flg&0x10), hasContentSize=!!(flg&0x08), hasDictID=!!(flg&0x01);
  let p=6, contentSize=-1;
  if(hasContentSize){ if(p+8>raw.length) return {data:raw,note:'LZ4帧头截断'}; contentSize=Number(raw.readBigUInt64LE(p)); p+=8; }
  if(hasDictID) p+=4;
  p+=1; // header checksum
  let dst=Buffer.alloc(contentSize>0&&contentSize<=256*1024*1024?contentSize:1024*1024), op=0, blocks=0;
  const grow=need=>{ if(op+need<=dst.length) return; let s=dst.length; while(s<op+need) s*=2; const nd=Buffer.alloc(s); dst.copy(nd,0,0,op); dst=nd; };
  while(p+4<=raw.length){
    const sz=raw.readUInt32LE(p); p+=4;
    if(sz===0) break; // EndMark
    const uncompressed=!!(sz&0x80000000), n=sz&0x7fffffff;
    if(n===0||p+n>raw.length) break;
    const blk=raw.subarray(p,p+n); p+=n; blocks++;
    if(uncompressed){ grow(n); blk.copy(dst,op); op+=n; }
    else {
      const blockStart=op; let ip=0;
      while(ip<blk.length){
        const t=blk[ip++];
        let lit=t>>>4;
        if(lit===15){ let x; do{ x=blk[ip++]; lit+=x; }while(x===255&&ip<blk.length); }
        if(lit>0){ if(ip+lit>blk.length) break; grow(lit); blk.copy(dst,op,ip,ip+lit); ip+=lit; op+=lit; }
        if(ip+1>=blk.length) break;
        const off=blk[ip]|(blk[ip+1]<<8); ip+=2;
        if(off===0||off>op) break;
        let ml=t&15;
        if(ml===15){ let x; do{ x=blk[ip++]; ml+=x; }while(x===255&&ip<blk.length); }
        ml+=4;
        let from=op-off;
        if(independent&&from<blockStart) break;
        grow(ml);
        for(let i=0;i<ml;i++) dst[op++]=dst[from++];
      }
    }
    if(hasChecksum) p+=4;
  }
  return {data:dst.subarray(0,op),note:`LZ4帧 blocks=${blocks} → ${op}B`};
}
module.exports={readVlq,readUnum,readText,header,parseFull,parseSimple,b32encode,b32sha1,extractBlock};

if(require.main===module){
  const f=process.argv[2];
  if(!f){ console.log('用法: node manifest_parse.js <manifest.bin> [--full] [--json out]'); process.exit(1); }
  const raw=fs.readFileSync(f);
  const {data,note}=extractBlock(raw);
  console.log(note);
  const wantFull=process.argv.includes('--full');
  let rows,fmt;
  if(wantFull){ try{ rows=parseFull(data); fmt='full'; }catch(e){ rows=parseSimple(data); fmt='simple(fb)'; } }
  else { try{ rows=parseSimple(data); fmt='simple'; }catch(e){ rows=parseFull(data); fmt='full(fb)'; } }
  console.log(`格式: ${fmt}  行数: ${rows.length}`);
  for(const r of rows.slice(0,15)){
    const k=r.key!==undefined?String(r.key):'-';
    console.log(`  ${(r.name||'').padEnd(12)} size=${String(r.size).padStart(11)} key=${k.padStart(20)} hash=${r.hash}`);
  }
  if(rows.length>15) console.log(`  ... 还有 ${rows.length-15} 行`);
  const wk=rows.filter(r=>r.key!==undefined&&r.key!=='0').length;
  console.log(`有 key: ${wk}/${rows.length}`);
  const jf=process.argv.indexOf('--json');
  if(jf>=0){ fs.writeFileSync(process.argv[jf+1], JSON.stringify(rows,null,1)); console.log(`JSON → ${process.argv[jf+1]}`); }
}
