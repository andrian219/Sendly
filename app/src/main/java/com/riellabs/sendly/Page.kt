package com.riellabs.sendly

/** Halaman penerima tanpa aplikasi: wajah Sendly sendiri, bahasa Indonesia. */
object Page {
    val html = """<!DOCTYPE html><html lang="id"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>Sendly</title>
<style>[hidden]{display:none!important}
*{box-sizing:border-box}body{margin:0;font:15px/1.4 -apple-system,system-ui,Roboto,sans-serif;color:#10231A;background:#F2F7F3}
.hero{background:#16A34A;color:#fff;padding:26px 20px 24px}
.hero b.l{display:block;font-size:24px;font-weight:800;letter-spacing:.5px}.hero p{margin:6px 0 0;font-size:16px}
main{padding:16px;max-width:560px;margin:0 auto;display:flex;flex-direction:column;gap:12px}
.btn{display:block;background:#16A34A;color:#fff;border-radius:18px;padding:16px;text-align:center;font-weight:700;font-size:16px;text-decoration:none;border:0;width:100%}
.list{background:#fff;border-radius:18px;padding:4px 14px}
.row{display:flex;align-items:center;gap:12px;padding:10px 0;border-bottom:1px solid #E2EEE5}.row:last-child{border-bottom:0}
.th{width:44px;height:44px;border-radius:10px;background:#D9F2E2;flex:none;object-fit:cover}
.nm{flex:1;min-width:0}.nm div{font-weight:600;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.nm small{color:#4A6355}
.row a{font-weight:700;color:#16A34A;text-decoration:none;padding:10px 4px}
.up{display:block;background:#fff;border:2px dashed #16A34A;border-radius:18px;padding:18px;text-align:center;cursor:pointer}
.up b{display:block;font-size:16px}.up small{color:#4A6355}
.bar{height:8px;border-radius:4px;background:#E2EEE5;margin-top:8px;overflow:hidden}.bar i{display:block;height:8px;background:#16A34A;width:0}
.app{background:#EAF7EF;border-radius:18px;padding:14px 16px;display:flex;align-items:center;gap:12px}
.app a{background:#16A34A;color:#fff;border-radius:999px;padding:10px 14px;font-weight:700;text-decoration:none;white-space:nowrap}
.grid{display:grid;grid-template-columns:repeat(3,1fr);gap:4px;border-radius:16px;overflow:hidden}.grid a{display:block;aspect-ratio:1;background:#D9F2E2}
.grid img{width:100%;height:100%;object-fit:cover;display:block}.who{display:flex;flex-wrap:wrap;gap:6px}.who span{background:#fff;border-radius:99px;padding:5px 11px;font-size:13px;font-weight:600}
.keep{margin:0;color:#4A6355;font-size:13px;text-align:center}.keep b{color:#10231A}
#st{color:#4A6355;text-align:center;min-height:20px}.foot{color:#14532D;text-align:center;font-weight:600;margin:8px 0 24px}
</style></head><body>
<div class="hero"><b class="l">Sendly</b><p id="hi">Menyambung…</p></div>
<main>
<a class="btn" id="all" href="/all.zip" hidden>Unduh semua</a>
<div class="list" id="list" hidden></div>
<p class="keep" id="keep" hidden>Peramban bilang file "tidak bisa diunduh dengan aman"? Ketuk <b>Tetap unduh</b>. File ini dari <span class="dev">HP</span> di sebelahmu, bukan internet.</p>
<div class="who" id="who" hidden></div><div class="grid" id="grid" hidden></div>
<label class="up" id="upl"><b id="upt">Kirim balik sesuatu</b><small>Pilih foto atau file dari perangkat ini</small>
<input id="u" type="file" multiple hidden><div class="bar" id="bar" hidden><i id="bi"></i></div></label>
<div id="st"></div>
<div class="app" id="app" hidden><div style="flex:1"><b>Menggunakan Android?</b> Unduh Sendly di sini tanpa internet. Pengiriman melalui aplikasi lebih cepat. <small>(Android 8 ke atas)</small></div><a href="/sendly.apk">Unduh aplikasi</a></div>
<div class="foot">Langsung dari <span class="dev">HP</span> di sebelahmu. Tanpa internet.</div>
</main>
<script>
const ${'$'}=id=>document.getElementById(id);
const esc=s=>s.replace(/[&<>"]/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]));
const sz=n=>n<0?'':n>=1073741824?(n/1073741824).toFixed(1)+' GB':n>=1048576?(n/1048576).toFixed(0)+' MB':Math.max(1,n/1024).toFixed(0)+' KB';
function setup(kind){   // the same page comes from a phone or from a computer (Sendly for PC): say which
  if(kind==='pc') document.querySelectorAll('.dev').forEach(e=>e.textContent='komputer');
  // Get app only where it installs (Android 10+). Chrome 110+ always says "Android 10" and hides the real version on http pages, so the box also says what it needs
  const m=/Android (\d+)/.exec(navigator.userAgent); if(!m) return;
  const a=${'$'}('app');
  if(+m[1]<8) a.innerHTML='<div style="flex:1"><b>HP-mu klasik!</b> Sendly butuh Android 8 ke atas, tapi tenang: halaman ini bisa semuanya.</div>';
  else if(kind==='pc') a.innerHTML='<div style="flex:1"><b>Menggunakan Android?</b> Unduh Sendly, gratis dan tanpa iklan. Pengiriman melalui aplikasi lebih cepat. <small>(Android 8 ke atas)</small></div><a href="/sendly.apk">Unduh aplikasi</a>';
  a.hidden=false;
}
let isParty=false;
function party(j){
  isParty=true; const a=j.album||[]; const n=a.length;
  ${'$'}('hi').innerHTML='<b>'+esc(j.party||'Kirim grup')+'</b> · Kirim grup<br>'+n+' foto telah terkumpul. Silakan tambahkan foto Anda dan unduh foto seluruh peserta. Tanpa kuota data.';
  ${'$'}('upt').textContent='Tambahkan foto saya'; ${'$'}('u').accept='image/*,video/*';
  if(n){ ${'$'}('all').hidden=false; ${'$'}('all').href='/album.zip'; ${'$'}('all').textContent='Unduh semua '+n+' ('+sz(a.reduce((s,p)=>s+Math.max(0,p.size),0))+')'; }
  const by={}; a.forEach(p=>by[p.from]=(by[p.from]||0)+1);
  ${'$'}('who').hidden=!n; ${'$'}('who').innerHTML=Object.keys(by).map(k=>'<span>'+esc(k)+' · '+by[k]+'</span>').join('');
  const g=${'$'}('grid'); g.hidden=!n;
  if(g.childElementCount!==n) g.innerHTML=a.slice().reverse().map(p=>'<a href="/a/'+p.id+'" download="'+esc(p.name)+'"><img loading="lazy" src="/at/'+p.id+'" alt="" onerror="this.remove()"></a>').join('');
}
function poll(){ fetch('/api/info').then(r=>r.json()).then(j=>{ if(j.mode==='party') party(j); }).catch(()=>{}); }
fetch('/api/info').then(r=>r.json()).then(j=>{
  setup(j.kind);
  if(j.mode==='party'){ party(j); setInterval(poll,4000); return; }
  const n=j.files.length, who=esc(j.name);
  if(j.mode==='catch'||!n){ ${'$'}('hi').innerHTML='Kirim file ke <b>'+who+'</b>. Dia ketuk ya, file masuk. Tanpa data.'; ${'$'}('upt').textContent='Kirim ke '+j.name; return; }
  const total=j.files.reduce((a,f)=>a+Math.max(0,f.size),0);
  ${'$'}('hi').innerHTML='<b>'+who+'</b> mengirim '+n+' file untukmu ('+sz(total)+'). Tanpa data, tinggal ketuk.';
  if(n>1){ ${'$'}('all').hidden=false; ${'$'}('all').textContent='Unduh semua ('+sz(total)+')'; }
  ${'$'}('list').hidden=false; ${'$'}('keep').hidden=false;
  ${'$'}('list').innerHTML=j.files.map((f,i)=>'<div class="row">'+(/^(image|video)\//.test(f.mime)?'<img class="th" src="/t/'+i+'" alt="" onerror="this.removeAttribute(\'src\')">':'<div class="th"></div>')+
    '<div class="nm"><div>'+esc(f.name)+'</div><small>'+sz(f.size)+'</small></div><a href="/f/'+i+'" download>Simpan</a></div>').join('');
}).catch(()=>{ setup(); ${'$'}('hi').textContent='Sambungan putus. Masih tersambung Wi-Fi pengirim?'; });
function guess(){const u=navigator.userAgent;return /iPhone/.test(u)?'iPhone':/iPad/.test(u)?'iPad':/Android/.test(u)?'HP Android':'laptop';}
${'$'}('u').onchange=async()=>{
  const fs=[...${'$'}('u').files]; if(!fs.length) return;
  const st=${'$'}('st');
  try{
    const r=await fetch('/api/offer',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({from:guess(),files:fs.map(f=>({name:f.name,size:f.size}))})});
    const {id}=await r.json(); st.textContent=isParty?'Menambahkan…':'Menunggu dia ketuk ya…';
    let s='wait'; while(s==='wait'){ await new Promise(k=>setTimeout(k,1000)); s=(await (await fetch('/api/offer/'+id)).json()).state; }
    if(s!=='yes'){ st.textContent=s==='no'?'Ditolak penerima.':'Tawarannya kedaluwarsa.'; return; }
    const total=fs.reduce((a,f)=>a+f.size,0); let sent=0; const t0=performance.now(); ${'$'}('bar').hidden=false;
    for(let i=0;i<fs.length;i++){
      await new Promise((ok,bad)=>{const x=new XMLHttpRequest();x.open('PUT','/up/'+id+'/'+i);
        x.upload.onprogress=e=>{const d=sent+e.loaded;${'$'}('bi').style.width=(100*d/total)+'%';const sec=(performance.now()-t0)/1000;st.textContent='Mengirim '+(i+1)+' dari '+fs.length+' · '+(d/1048576/sec).toFixed(1)+' MB/s';};
        x.onload=()=>x.status==200?ok():bad();x.onerror=bad;x.send(fs[i]);});
      sent+=fs[i].size;
    }
    st.textContent=isParty?('Berhasil, '+fs.length+' ditambahkan ke album!'):('Berhasil! '+fs.length+' file terkirim.'); if(isParty) poll();
  }catch(e){ st.textContent='Gagal terkirim. Dekatkan perangkatnya lalu coba lagi.'; }
  ${'$'}('u').value='';
};
</script></body></html>"""
}
