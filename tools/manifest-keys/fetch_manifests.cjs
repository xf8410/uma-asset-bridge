const fs=require('fs'), https=require('https');
const M=require('./manifest_parse.js'), L=require('./lz4frame.js');
const BASE='https://prd-storage-app-umamusume.akamaized.net/dl/resources/Manifest';
const DIR=__dirname+'/manifests'; fs.mkdirSync(DIR,{recursive:true});
function get(url){return new Promise(res=>{const req=https.get(url,{headers:{'User-Agent':'UnityPlayer/2022.3.62f3'}},r=>{if(r.statusCode!==200){r.resume();return res(null)}const cs=[];r.on('data',c=>cs.push(c));r.on('end',()=>res(Buffer.concat(cs)))});req.on('error',()=>res(null));req.setTimeout(60000,()=>{req.destroy();res(null)})})}
(async()=>{
  const rootHash=process.argv[2]||'ZQFWDCIVBSFX3CQRW6QLC2SY7BCYN6N5';
  const rootRaw=await get(`${BASE}/${rootHash.slice(0,2)}/${rootHash}`);
  if(!rootRaw){console.log('ROOT FAIL');process.exit(1)}
  console.log('root raw',rootRaw.length,'magic',rootRaw.subarray(0,4).toString('hex'));
  let rootBlk; try{rootBlk=M.extractBlock(rootRaw).data}catch(e){rootBlk=L.decodeFrame(rootRaw).data}
  const platRows=M.parseSimple(rootBlk);
  console.log('platforms:',platRows.map(r=>r.name+':'+r.hash.slice(0,6)).join(' '));
  const android=platRows.find(r=>r.name==='Android')||platRows[0];
  const platRaw=await get(`${BASE}/${android.hash.slice(0,2)}/${android.hash}`);
  const platDec=L.decodeFrame(platRaw);
  const cats=M.parseSimple(platDec.data);
  console.log('categories',cats.length);
  let total=0; const map={};
  for(const c of cats){
    const p=`${DIR}/${c.name}.bin`; let raw;
    if(fs.existsSync(p)) raw=fs.readFileSync(p); else {raw=await get(`${BASE}/${c.hash.slice(0,2)}/${c.hash}`); if(!raw){console.log('x',c.name);continue} fs.writeFileSync(p,raw)}
    let dec; try{dec=L.decodeFrame(raw).data}catch(e){try{dec=M.extractBlock(raw).data}catch(e2){console.log('x',c.name,'lz4');continue}}
    let rows; try{rows=M.parseFull(dec)}catch(e){try{rows=M.parseSimple(dec)}catch(e2){console.log('x',c.name,'parse');continue}}
    for(const r of rows){map[r.hash]={name:r.name,key:String(r.key),size:r.size,category:c.name}; total++}
    console.log('ok',c.name.padEnd(20),rows.length);
  }
  fs.writeFileSync(`${DIR}/hash_key_map.json`,JSON.stringify(map));
  console.log('total',total,'saved');
})();
