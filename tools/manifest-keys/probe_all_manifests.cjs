// Re-parse ALL 41 category manifests with the full LZ4-frame decoder and report rows.
// Fixes the 2026-12-16 fetch run where 4 categories returned 0 rows (all/campaign/shader/font/master etc).
const fs=require('fs'), https=require('https');
const M=require('./uma_manifest_parse.js');
const BASE='https://prd-storage-app-umamusume.akamaized.net/dl/resources/Manifest';
function get(url){return new Promise(res=>{const req=https.get(url,{headers:{'User-Agent':'UnityPlayer/2022.3.62f3'}},r=>{if(r.statusCode!==200){r.resume();return res(null)}const cs=[];r.on('data',c=>cs.push(c));r.on('end',()=>res(Buffer.concat(cs)))});req.on('error',()=>res(null));req.setTimeout(120000,()=>{req.destroy();res(null)})})}
(async()=>{
  const rootHash='ZQFWDCIVBSFX3CQRW6QLC2SY7BCYN6N5';
  const rootRaw=await get(`${BASE}/${rootHash.slice(0,2)}/${rootHash}`);
  const rootBlk=M.extractBlock(rootRaw); console.log('root raw',rootRaw.length,'->',rootBlk.data.length,rootBlk.note);
  const plats=M.parseSimple(rootBlk.data); console.log('platforms', plats.map(r=>r.name).join(','));
  const android=plats.find(r=>r.name==='Android');
  const platRaw=await get(`${BASE}/${android.hash.slice(0,2)}/${android.hash}`);
  const platBlk=M.extractBlock(platRaw); console.log('plat raw',platRaw.length,'->',platBlk.data.length,platBlk.note);
  const cats=M.parseSimple(platBlk.data); console.log('categories', cats.length);
  const out={}; let total=0; const zero=[];
  for(const c of cats){
    const raw=await get(`${BASE}/${c.hash.slice(0,2)}/${c.hash}`);
    if(!raw){ console.log('FAILFETCH', c.name); continue; }
    const blk=M.extractBlock(raw); const dec=blk.data;
    let rf=[]; try{rf=M.parseFull(dec)}catch(e){console.log('parseFullErr',c.name,e.message)}
    let rs=[]; if(rf.length===0){ try{rs=M.parseSimple(dec)}catch(e){} }
    const rows = rf.length ? rf : rs;
    const fmt = rf.length ? 'full' : (rs.length ? 'simple' : 'none');
    console.log('CATROWS', JSON.stringify({cat:c.name, raw:raw.length, dec:dec.length, fmt, n:rows.length}));
    if(rows.length===0){ zero.push({cat:c.name,raw:raw.length,dec:dec.length,note:blk.note,hex:dec.subarray(0,200).toString('hex'),asc:JSON.stringify(dec.subarray(0,200).toString('latin1'))}); console.log('ZERO', JSON.stringify(zero[zero.length-1])); }
    for(const r of rows){ out[r.hash]={name:r.name,key:String(r.key),size:r.size,category:c.name,deps:r.deps,group:r.group,cs:String(r.cs)}; total++; }
  }
  fs.mkdirSync('/tmp/mprobe',{recursive:true});
  fs.writeFileSync('/tmp/mprobe/all_manifest_rows.json', JSON.stringify(out));
  console.log('TOTAL rows', total, 'unique hashes', Object.keys(out).length, 'zero categories', zero.length);
  fs.writeFileSync('/tmp/mprobe/zero.json', JSON.stringify(zero));
})();
