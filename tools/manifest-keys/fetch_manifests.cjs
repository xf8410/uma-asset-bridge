const fs=require('fs'), https=require('https');
// 2026-12-19: use uma_manifest_parse.js (full LZ4-frame decoder).
// The old lz4frame.js decodeFrame mis-decoded small "uncompressed block" manifests
// (shader 61B -> 11B), which silently produced 0 rows for shader/font/master (377,074 vs 377,077).
const U=require('./uma_manifest_parse.js');
const BASE='https://prd-storage-app-umamusume.akamaized.net/dl/resources/Manifest';
const DIR=__dirname+'/manifests'; fs.mkdirSync(DIR,{recursive:true});
function get(url){return new Promise(res=>{const req=https.get(url,{headers:{'User-Agent':'UnityPlayer/2022.3.62f3'}},r=>{if(r.statusCode!==200){r.resume();return res(null)}const cs=[];r.on('data',c=>cs.push(c));r.on('end',()=>res(Buffer.concat(cs)))});req.on('error',()=>res(null));req.setTimeout(60000,()=>{req.destroy();res(null)})})}
(async()=>{
  const rootHash=process.argv[2]||'ZQFWDCIVBSFX3CQRW6QLC2SY7BCYN6N5';
  const rootRaw=await get(`${BASE}/${rootHash.slice(0,2)}/${rootHash}`);
  if(!rootRaw){console.log('ROOT FAIL');process.exit(1)}
  const rootBlk=U.extractBlock(rootRaw); console.log('root raw',rootRaw.length,'->',rootBlk.data.length,rootBlk.note);
  const platRows=U.parseSimple(rootBlk.data);
  console.log('platforms:',platRows.map(r=>r.name+':'+r.hash.slice(0,6)).join(' '));
  const android=platRows.find(r=>r.name==='Android')||platRows[0];
  const platRaw=await get(`${BASE}/${android.hash.slice(0,2)}/${android.hash}`);
  const platBlk=U.extractBlock(platRaw); console.log('plat raw',platRaw.length,'->',platBlk.data.length,platBlk.note);
  const cats=U.parseSimple(platBlk.data);
  console.log('categories',cats.length);
  let total=0; const map={};
  for(const c of cats){
    const p=`${DIR}/${c.name}.bin`; let raw;
    if(fs.existsSync(p)) raw=fs.readFileSync(p); else {raw=await get(`${BASE}/${c.hash.slice(0,2)}/${c.hash}`); if(!raw){console.log('x',c.name);continue} fs.writeFileSync(p,raw)}
    let dec; try{dec=U.extractBlock(raw).data}catch(e){console.log('x',c.name,'decode');continue}
    let rows=U.parseFull(dec);
    if(rows.length===0){ try{rows=U.parseSimple(dec)}catch(e){} }
    if(rows.length===0){console.log('x',c.name,'0 rows dec='+dec.length+' hex='+dec.subarray(0,32).toString('hex'));continue}
    for(const r of rows){map[r.hash]={name:r.name,key:String(r.key),size:r.size,category:c.name,deps:r.deps,group:r.group,cs:String(r.cs)}; total++}
    console.log('ok',c.name.padEnd(20),rows.length);
  }
  fs.writeFileSync(`${DIR}/hash_key_map.json`,JSON.stringify(map));
  console.log('total',total,'saved');
})();
