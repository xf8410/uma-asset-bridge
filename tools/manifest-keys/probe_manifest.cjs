// Diagnose shader/font/master category manifests: size, header, parseSimple vs parseFull.
const fs=require('fs'), https=require('https');
const M=require('./manifest_parse.js'), L=require('./lz4frame.js');
const BASE='https://prd-storage-app-umamusume.akamaized.net/dl/resources/Manifest';
function get(url){return new Promise(res=>{const req=https.get(url,{headers:{'User-Agent':'UnityPlayer/2022.3.62f3'}},r=>{if(r.statusCode!==200){r.resume();return res(null)}const cs=[];r.on('data',c=>cs.push(c));r.on('end',()=>res(Buffer.concat(cs)))});req.on('error',()=>res(null));req.setTimeout(60000,()=>{req.destroy();res(null)})})}
(async()=>{
  const rootHash='ZQFWDCIVBSFX3CQRW6QLC2SY7BCYN6N5';
  const rootRaw=await get(`${BASE}/${rootHash.slice(0,2)}/${rootHash}`);
  let rootBlk; try{rootBlk=M.extractBlock(rootRaw).data}catch(e){rootBlk=L.decodeFrame(rootRaw).data}
  console.log('root', rootRaw.length, rootRaw.subarray(0,8).toString('hex'), 'blk', rootBlk.length);
  const platRows=M.parseSimple(rootBlk);
  console.log('platforms', platRows.map(r=>r.name).join(','));
  const android=platRows.find(r=>r.name==='Android');
  const platRaw=await get(`${BASE}/${android.hash.slice(0,2)}/${android.hash}`);
  let platDec; try{platDec=M.extractBlock(platRaw).data}catch(e){platDec=L.decodeFrame(platRaw).data}
  console.log('plat', platRaw.length, platRaw.subarray(0,8).toString('hex'), 'dec', platDec.length);
  const cats=M.parseSimple(platDec.data);
  console.log('categories', cats.length);
  for(const c of cats) console.log('CAT', c.name, c.hash, c.size);
  for(const nm of ['shader','font','master']){
    const c=cats.find(x=>x.name===nm); if(!c){console.log('no cat',nm);continue;}
    const raw=await get(`${BASE}/${c.hash.slice(0,2)}/${c.hash}`);
    console.log('=== '+nm, 'hash',c.hash,'manifestSize',c.size,'rawLen',raw?raw.length:null);
    if(!raw) continue;
    console.log('rawhex', raw.subarray(0,64).toString('hex'));
    let dec=raw; try{ const d=L.decodeFrame(raw); dec=d.data; console.log('lz4frame note',d.note,'->',dec.length);}catch(e){console.log('lz4frame err',e.message)}
    console.log('dechex', dec.subarray(0,128).toString('hex'));
    console.log('decascii', JSON.stringify(dec.subarray(0,300).toString('latin1')));
    let rs=[]; try{ rs=M.parseSimple(dec); console.log('parseSimple rows', rs.length); for(const r of rs.slice(0,5)) console.log(' S', JSON.stringify(r)); }catch(e){console.log('parseSimple err',e.message)}
    let rf=[]; try{ rf=M.parseFull(dec); console.log('parseFull rows', rf.length); for(const r of rf.slice(0,5)) console.log(' F', JSON.stringify(r)); }catch(e){console.log('parseFull err',e.message)}
    fs.writeFileSync(`/tmp/${nm}.manifest.bin`, raw);
  }
})();
