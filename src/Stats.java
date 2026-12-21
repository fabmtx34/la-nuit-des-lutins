package noel;

import java.nio.charset.StandardCharsets;

/** Page « Stats par lutin » du banc (/banc/stats) : graphiques construits à partir de combats/lutins.csv. */
final class Stats {
    private Stats(){}
    static byte[] page(String rolesJson){
        return PAGE.replace("__ROLES__",rolesJson).getBytes(StandardCharsets.UTF_8);
    }
    private static final String PAGE="""
<!doctype html>
<html lang="fr">
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Stats par lutin • Banc d’essai • La Nuit des Lutins</title>
<style>

.viz-root{color-scheme:dark;--bg:#0f131a;--surface-0:#141821;--surface-1:#1d2430;--surface-2:#252e3d;--line:#2c3544;--text-primary:#e8e6df;--text-secondary:#9fb3c8;--muted:#8e9aab;
 --series-1:#338ced;--series-2:#e76624;--series-3:#00a888;--series-4:#d28e05;--accent:#ffc14b;--good:#0aac23;--bad:#e76624}
*{box-sizing:border-box}
body{margin:0;background:var(--bg);color:var(--text-primary);font:15px/1.45 system-ui,Segoe UI,sans-serif}
.wrap{max-width:1240px;margin:0 auto;padding:0 22px 60px}
header.top{display:flex;align-items:center;gap:16px;padding:20px 0 12px;flex-wrap:wrap}
header.top h1{font-size:22px;margin:0;color:var(--accent);letter-spacing:.2px}
header.top p{margin:0;color:var(--muted)}
.badge{margin-left:auto;background:#3a2f12;color:var(--accent);border:1px solid #6b5518;border-radius:999px;padding:4px 12px;font-size:12px;font-weight:600}
.filters{position:sticky;top:0;z-index:5;background:rgba(15,19,26,.92);backdrop-filter:blur(8px);padding:10px 0 12px;display:flex;gap:22px;flex-wrap:wrap;align-items:center;border-bottom:1px solid var(--line);margin-bottom:18px}
.group{display:flex;align-items:center;gap:8px}
.group>label{color:var(--muted);font-size:12px;text-transform:uppercase;letter-spacing:.8px}
.seg{display:inline-flex;background:var(--surface-1);border:1px solid var(--line);border-radius:10px;padding:3px;gap:2px}
.seg button{background:none;border:0;color:var(--text-secondary);padding:6px 13px;border-radius:7px;font:inherit;font-size:14px;cursor:pointer}
.seg button:hover{color:var(--text-primary)}
.seg button.on{background:var(--series-1);color:#fff;font-weight:600}
.grid{display:grid;grid-template-columns:repeat(12,1fr);gap:16px}
.card{background:var(--surface-1);border:1px solid var(--line);border-radius:14px;padding:18px 20px}
.card h2{margin:0;font-size:16px;color:var(--text-primary)}
.card .sub{margin:2px 0 14px;color:var(--muted);font-size:13px}
.card .head{display:flex;align-items:flex-start;gap:12px;flex-wrap:wrap;justify-content:space-between}
.kpi{grid-column:span 3}
.kpi .v{font-size:30px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;font-weight:700;line-height:1.1;margin-top:6px}
.kpi .l{color:var(--muted);font-size:13px}
.kpi .d{font-size:13px;margin-top:6px;color:var(--text-secondary)}
.kpi .d b{color:var(--good)}
.c7{grid-column:span 7}.c5{grid-column:span 5}.c12{grid-column:span 12}.c6{grid-column:span 6}
@media(max-width:1000px){.kpi{grid-column:span 6}.c7,.c5,.c6{grid-column:span 12}}
.row{display:grid;grid-template-columns:118px 1fr 74px;align-items:center;gap:10px;padding:5px 6px;border-radius:8px;cursor:pointer}
.row:hover{background:var(--surface-2)}
.row.sel{background:#1f3350;outline:1px solid #2f5185}
.row .n{font-size:14px;white-space:nowrap}
.row .val{text-align:right;font-variant-numeric:tabular-nums;font-size:14px}
.track{height:20px;background:var(--surface-0);border-radius:5px;position:relative;overflow:hidden;display:flex;gap:2px}
.bar{height:100%;background:var(--series-1);border-radius:0 5px 5px 0;transition:width .35s}
.bar.pass{background:var(--series-2);border-radius:0}
.bar.para{background:var(--series-3);border-radius:0 5px 5px 0}
.row.dim .bar{opacity:.55}
.hint{color:var(--muted);font-size:12px;margin-top:10px}
.legend{display:flex;gap:16px;color:var(--text-secondary);font-size:13px;margin-bottom:8px;flex-wrap:wrap}
.legend i{display:inline-block;width:10px;height:10px;border-radius:3px;margin-right:6px;vertical-align:baseline}
svg text{fill:var(--text-secondary);font-size:12px}
.heat{display:grid;gap:3px;margin-top:6px}
.heat div{border-radius:6px;padding:9px 0;text-align:center;font-size:13px;font-variant-numeric:tabular-nums;cursor:default}
.heat .h{background:none;color:var(--muted);font-size:12px;padding:4px 0}
.chips{display:flex;gap:6px;flex-wrap:wrap}
.chip{background:var(--surface-0);border:1px solid var(--line);border-radius:999px;padding:3px 11px;font-size:13px;color:var(--text-secondary);cursor:pointer}
.chip.on{color:#fff;font-weight:600}
.link{background:none;border:0;color:var(--series-1);cursor:pointer;font:inherit;font-size:13px;padding:0}
table.t{width:100%;border-collapse:collapse;font-size:13px;margin-top:10px}
table.t th,table.t td{padding:6px 8px;text-align:right;border-bottom:1px solid var(--line)}
table.t th:first-child,table.t td:first-child{text-align:left}
#tip{position:fixed;display:none;pointer-events:none;background:#0b0e13;border:1px solid var(--line);border-radius:10px;padding:9px 12px;font-size:13px;z-index:20;box-shadow:0 8px 24px rgba(0,0,0,.45);max-width:260px}
#tip b{color:var(--accent)}

select{background:var(--surface-1);color:var(--text-primary);border:1px solid var(--line);border-radius:10px;padding:8px 12px;font:inherit;font-size:14px}
nav{display:flex;gap:14px}nav a{color:var(--text-secondary);text-decoration:none}nav a.on{color:var(--text-primary);border-bottom:2px solid var(--accent)}
.badge{margin-left:auto}
</style>
<body class="viz-root">
<div class="wrap">
 <header class="top"><h1>Banc d’essai</h1><nav><a href="/banc">Combat en direct</a><a href="/banc/rapport">Rapport</a><a href="/banc/prevision">Prévision et réglages</a><a class="on" href="/banc/stats">Stats par lutin</a></nav><span class="badge" id="source">Combats réels</span></header>
 <div class="filters">
  <div class="group"><label>Serveur</label><div class="seg" data-f="srv" id="srvseg"></div></div>
  <div class="group"><label>Tier</label><div class="seg" data-f="tier"><button class="on" data-v="0">Tous</button><button data-v="1">1</button><button data-v="2">2</button><button data-v="3">3</button><button data-v="4">4</button><button data-v="5">5</button></div></div>
  <div class="group"><label>Joueurs</label><div class="seg" data-f="pl"><button class="on" data-v="0">Tous</button><button data-v="1">1</button><button data-v="2">2</button><button data-v="4">4</button></div></div>
  <div class="group"><label>Vagues</label><div class="seg" data-f="wv"><button class="on" data-v="0">1 à 5</button><button data-v="6">Boss</button></div></div>
  <div class="group"><label>Profil</label><select id="prof"><option value="">Tous les profils</option></select></div>
 </div>

 <div id="vide" class="card" style="display:none"><h2>Aucune mesure pour l’instant</h2><p class="sub" id="videtxt"></p></div>
 <div class="grid" id="grille">
  <div class="card kpi"><div class="l">Vagues analysées</div><div class="v" id="k1">—</div><div class="d" id="k1d"></div></div>
  <div class="card kpi"><div class="l">DPS total des lutins</div><div class="v" id="k2">—</div><div class="d" id="k2d"></div></div>
  <div class="card kpi"><div class="l">Dégâts évités par les joueurs</div><div class="v" id="k3">—</div><div class="d" id="k3d"></div></div>
  <div class="card kpi"><div class="l">Lutin le plus dangereux</div><div class="v" id="k4">—</div><div class="d" id="k4d"></div></div>

  <div class="card c7">
   <div class="head"><div><h2>Qui fait mal ?</h2><p class="sub">Dégâts infligés aux joueurs, après armure. Clique un lutin pour le suivre dans les graphiques du bas.</p></div>
    <div class="seg" data-f="m1"><button class="on" data-v="dps">DPS</button><button data-v="deg">Dégâts / vague</button><button data-v="part">Part du total</button></div></div>
   <div id="b1"></div>
   <div class="hint">DPS = dégâts du lutin ÷ temps passé vivant. <button class="link" id="tb">Voir en tableau</button></div>
   <div id="tbl"></div>
  </div>

  <div class="card c5">
   <h2>Qui encaisse ?</h2><p class="sub">Dégâts reçus de la part des joueurs, en proportion de ses PV, et temps de survie.</p>
   <div id="b2"></div>
   <div class="hint">100 % = le lutin meurt. Au-delà, les joueurs ont frappé plus que nécessaire.</div>
  </div>

  <div class="card c12">
   <div class="head"><div><h2>Ce qui est évité : armure et bouclier</h2><p class="sub">Sur 100 de dégâts bruts qu’un lutin devrait faire, combien arrivent vraiment aux joueurs.</p></div>
    <div class="legend"><span><i style="background:var(--series-2)"></i>Subi par le joueur</span><span><i style="background:var(--series-3)"></i>Évité (armure + bouclier)</span></div></div>
   <div id="b3"></div>
  </div>

  <div class="card c7">
   <div class="head"><div><h2>Comment ça évolue de tier en tier</h2><p class="sub" id="evsub"></p></div>
    <div class="seg" data-f="m2"><button class="on" data-v="dps">DPS</button><button data-v="recu">Dégâts reçus / PV</button><button data-v="para">% évité</button></div></div>
   <div class="chips" id="chips" style="margin-bottom:6px"></div>
   <svg id="ev" viewBox="0 0 640 330" width="100%"></svg>
  </div>

  <div class="card c5">
   <h2 id="hmt">Carte tier × vague</h2><p class="sub" id="hms"></p>
   <div id="heat" class="heat"></div>
   <div class="hint">Plus la case est claire, plus la valeur est élevée. Passe la souris pour le détail.</div>
  </div>
 </div>
</div>
<div id="tip"></div>
<div id="tip"></div>
<script>

const ROLES=__ROLES__;
const NOM=Object.fromEntries(ROLES.map(r=>[r.id,r.nom]));
const COL=['var(--series-1)','var(--series-2)','var(--series-3)','var(--series-4)'];
const F={srv:'ici',tier:0,pl:0,wv:0,prof:'',m1:'dps',m2:'dps'};let SEL=[],ROWS=[],TB=false;
const $=id=>document.getElementById(id);
const fmt=(v,d=1)=>v.toLocaleString('fr-FR',{minimumFractionDigits:d,maximumFractionDigits:d});
const tip=$('tip');
function hover(el,html){el.onmousemove=e=>{tip.innerHTML=html;tip.style.display='block';tip.style.left=Math.min(innerWidth-270,e.clientX+14)+'px';tip.style.top=(e.clientY+14)+'px'};el.onmouseleave=()=>tip.style.display='none'}
function pick(id){const i=SEL.indexOf(id);if(i>=0){if(SEL.length>1)SEL.splice(i,1)}else{if(SEL.length>=4)SEL.shift();SEL.push(id)}render()}
function parse(text){const L=text.split(String.fromCharCode(10)),H=L[0].split(';'),ix=k=>H.indexOf(k);
 if(ix('lutin')<0)return[];
 return L.slice(1).filter(l=>l.indexOf(';')>0).map(l=>{const c=l.split(';'),n=k=>+c[ix(k)];
  return{t:c[ix('instant')],pl:n('joueurs'),tier:n('tier'),w:n('vague'),id:c[ix('lutin')],prof:(c[ix('profil')]||'').trim()||'sans profil',emp:ix('empreinte')>=0?c[ix('empreinte')]:'',sp:n('apparus'),dead:n('morts'),hits:n('coups'),raw:n('degats_bruts'),fin:n('degats_finaux'),blk:n('coups_bloques'),life:n('temps_vie_s'),hitT:n('coups_recus'),tk:n('degats_recus'),hp:n('pv_total')}})}
function agg(rs){const o={raw:0,fin:0,life:0,sp:0,tk:0,hp:0,hits:0,blk:0,dead:0,n:rs.length};
 for(const r of rs){o.raw+=r.raw;o.fin+=r.fin;o.life+=r.life;o.sp+=r.sp;o.tk+=r.tk;o.hp+=r.hp;o.hits+=r.hits;o.blk+=r.blk;o.dead+=r.dead}
 o.dps=o.life>0?o.fin/o.life:0;o.deg=o.n?o.fin/o.n:0;o.vie=o.sp?o.life/o.sp:0;o.recu=o.hp>0?o.tk/o.hp:0;o.par=o.raw>0?Math.max(0,1-o.fin/o.raw):0;return o}
function filt(extra){return ROWS.filter(r=>(!F.tier||r.tier===+F.tier)&&(!F.pl||r.pl===+F.pl)&&(F.wv==6?r.w===6:r.w!==6)&&(!F.prof||r.prof===F.prof)&&(!extra||extra(r)))}
const MF={dps:o=>o.dps,recu:o=>o.recu*100,para:o=>o.par*100},MU={dps:' /s',recu:' %',para:' %'};
function rows(host,list,valf,labf,barsf,rowTip){const el=$(host);el.innerHTML='';
 const max=Math.max(...list.map(valf),1e-9);
 for(const r of list){const d=document.createElement('div');d.className='row'+(SEL.includes(r.id)?' sel':'');d.onclick=()=>pick(r.id);
  d.innerHTML='<div class="n">'+r.nom+'</div><div class="track">'+barsf(r,max)+'</div><div class="val">'+labf(r)+'</div>';hover(d,rowTip(r));el.append(d)}}
function render(){
 const rs=filt();
 $('vide').style.display=ROWS.length?'none':'';$('grille').style.display=ROWS.length?'':'none';
 if(!ROWS.length)return;
 const ids=[...new Set(rs.map(r=>r.id))];
 const A=ids.map(id=>({id,nom:NOM[id]||id,a:agg(rs.filter(r=>r.id===id))}));
 if(!SEL.length||SEL.some(i=>!NOM[i]))SEL=[...A].sort((a,b)=>b.a.dps-a.a.dps).slice(0,3).map(r=>r.id);
 const waves=new Set(rs.map(r=>r.t)).size,tot=A.reduce((s,r)=>s+r.a.dps,0),all=agg(rs);
 const top=[...A].sort((a,b)=>b.a.dps-a.a.dps)[0];
 $('k1').textContent=waves;$('k1d').textContent=ROWS.length?'sur '+new Set(ROWS.map(r=>r.t)).size+' enregistrées au total':'';
 $('k2').textContent=fmt(tot,0)+' /s';$('k2d').textContent='si tous les types frappaient en même temps';
 $('k3').textContent=fmt(all.par*100,0)+' %';$('k3d').textContent=all.hits?fmt(all.blk/all.hits*100,0)+' % des coups bloqués au bouclier':'';
 $('k4').textContent=top?top.nom:'—';$('k4').style.fontSize=top&&top.nom.length>12?'20px':'30px';$('k4d').textContent=top?fmt(top.a.dps)+' dégâts par seconde en moyenne':'';
 const mv=r=>F.m1==='dps'?r.a.dps:F.m1==='deg'?r.a.deg:(tot>0?r.a.dps/tot*100:0);
 const L=[...A].sort((a,b)=>mv(b)-mv(a));
 rows('b1',L,mv,r=>fmt(mv(r),F.m1==='part'?0:1)+(F.m1==='part'?' %':F.m1==='dps'?' /s':''),
  (r,max)=>'<div class="bar" style="width:'+(mv(r)/max*100)+'%;background:'+(SEL.includes(r.id)?'var(--series-1)':'#2a5f9e')+'"></div>',
  r=>'<b>'+r.nom+'</b><br>DPS : '+fmt(r.a.dps)+'<br>Dégâts par vague : '+fmt(r.a.deg,0)+'<br>Temps en vie : '+fmt(r.a.vie,0)+' s<br>Apparus : '+r.a.sp+' • Morts : '+r.a.dead);
 const E=[...A].sort((a,b)=>b.a.recu-a.a.recu);
 rows('b2',E,r=>r.a.recu*100,r=>fmt(r.a.recu*100,0)+' %',
  r=>'<div class="bar" style="width:'+Math.min(100,r.a.recu*100/190*100)+'%;background:'+(r.a.recu>1.15?'var(--series-4)':'var(--series-3)')+'"></div>',
  r=>'<b>'+r.nom+'</b><br>Reçoit '+fmt(r.a.recu*100,0)+' % de ses PV<br>Survit '+fmt(r.a.vie,0)+' s en moyenne<br>Coups reçus : '+fmt(r.a.n?rs.filter(x=>x.id===r.id).reduce((s,x)=>s+x.hitT,0):0,0));
 const Q=[...A].sort((a,b)=>b.a.par-a.a.par);
 rows('b3',Q,r=>r.a.par*100,r=>fmt(r.a.par*100,0)+' % évité',
  r=>'<div class="bar pass" style="width:'+((1-r.a.par)*100)+'%;border-radius:5px 0 0 5px"></div><div class="bar para" style="width:'+(r.a.par*100)+'%"></div>',
  r=>'<b>'+r.nom+'</b><br>Subi : '+fmt((1-r.a.par)*100,0)+' %<br>Évité : '+fmt(r.a.par*100,0)+' %<br><span style="color:var(--muted)">Coups bloqués au bouclier : '+r.a.blk+' sur '+r.a.hits+'</span>');
 // évolution
 $('chips').innerHTML='';A.forEach(r=>{const b=document.createElement('button');b.className='chip'+(SEL.includes(r.id)?' on':'');
  if(SEL.includes(r.id))b.style.background=COL[SEL.indexOf(r.id)];b.textContent=r.nom;b.onclick=()=>pick(r.id);$('chips').append(b)});
 $('evsub').textContent=({dps:'Dégâts par seconde',recu:'Dégâts reçus en % des PV',para:'Part de dégâts évités'})[F.m2]+' • suivis : '+SEL.map(i=>NOM[i]||i).join(', ');
 const svg=$('ev');svg.innerHTML='';const W0=640,H0=330,l=44,rt=110,tp=14,bt=30;
 const plRows=ROWS.filter(r=>(!F.pl||r.pl===+F.pl)&&(F.wv==6?r.w===6:r.w!==6)&&(!F.prof||r.prof===F.prof));
 const ser=SEL.map((id,si)=>({id,si,v:[1,2,3,4,5].map(t=>{const g=plRows.filter(r=>r.id===id&&r.tier===t);return g.length?MF[F.m2](agg(g)):null})}));
 const ymax=Math.max(...ser.flatMap(s=>s.v.filter(v=>v!==null)),1e-9)*1.15;
 const x=t=>l+(t-1)*(W0-l-rt)/4,y=v=>H0-bt-(v/ymax)*(H0-bt-tp);
 const ns=(tag,a)=>{const e=document.createElementNS('http://www.w3.org/2000/svg',tag);for(const k in a)e.setAttribute(k,a[k]);return e};
 for(let i=0;i<=4;i++){const v=ymax*i/4;svg.append(ns('line',{x1:l,x2:W0-rt,y1:y(v),y2:y(v),stroke:'#2c3544'}));const tx=ns('text',{x:l-8,y:y(v)+4,'text-anchor':'end'});tx.textContent=fmt(v,F.m2==='dps'?1:0);svg.append(tx)}
 for(let t=1;t<=5;t++){const tx=ns('text',{x:x(t),y:H0-8,'text-anchor':'middle'});tx.textContent='Tier '+t;svg.append(tx)}
 ser.forEach(s=>{const c=COL[s.si];let d='',pen=false;s.v.forEach((v,i)=>{if(v===null){pen=false;return}d+=(pen?'L':'M')+x(i+1)+' '+y(v)+' ';pen=true});
  svg.append(ns('path',{d,fill:'none',stroke:c,'stroke-width':2.5,'stroke-linejoin':'round'}));
  s.v.forEach((v,i)=>{if(v===null)return;svg.append(ns('circle',{cx:x(i+1),cy:y(v),r:4.5,fill:c,stroke:'#1d2430','stroke-width':2}));
   const hit=ns('circle',{cx:x(i+1),cy:y(v),r:12,fill:'transparent'});svg.append(hit);hover(hit,'<b>'+(NOM[s.id]||s.id)+' • Tier '+(i+1)+'</b><br>'+fmt(v,F.m2==='dps'?2:0)+MU[F.m2])});
  const last=s.v.map((v,i)=>[v,i]).filter(a=>a[0]!==null).pop();if(last){const tx=ns('text',{x:x(last[1]+1)+12,y:y(last[0])+4});tx.textContent=NOM[s.id]||s.id;tx.style.fill='var(--text-primary)';svg.append(tx)}});
 // carte
 const foc=SEL[SEL.length-1];$('hmt').textContent='Carte tier × vague • '+(NOM[foc]||foc);
 $('hms').textContent=({dps:'DPS',recu:'Dégâts reçus (% des PV)',para:'% évité'})[F.m2]+' • dernier lutin choisi';
 const cols=[1,2,3,4,5,6],fr=ROWS.filter(r=>r.id===foc&&(!F.pl||r.pl===+F.pl)&&(!F.prof||r.prof===F.prof));
 const hv=(t,w)=>{const g=fr.filter(r=>r.tier===t&&r.w===w);return g.length?MF[F.m2](agg(g)):null};
 const vals=[];for(let t=1;t<=5;t++)for(const w of cols){const v=hv(t,w);if(v!==null)vals.push(v)}
 const mx=Math.max(...vals,1e-9),mn=Math.min(...vals,mx);
 const h=$('heat');h.style.gridTemplateColumns='46px repeat(6,1fr)';h.innerHTML='<div class="h"></div>'+cols.map(w=>'<div class="h">'+(w==6?'Boss':'V'+w)+'</div>').join('');
 for(let t=1;t<=5;t++){h.insertAdjacentHTML('beforeend','<div class="h" style="text-align:left;padding-top:10px">T'+t+'</div>');
  for(const w of cols){const v=hv(t,w),d=document.createElement('div');
   if(v===null){d.style.background='var(--surface-0)';d.style.color='#4b576a';d.textContent='–'}
   else{const a=.12+.88*(v-mn)/(mx-mn||1);d.style.background='rgba(51,140,237,'+a.toFixed(2)+')';d.style.color=a>.6?'#fff':'#cfe0f5';d.textContent=fmt(v,F.m2==='dps'?1:0);
    hover(d,'<b>Tier '+t+' • '+(w==6?'Boss':'Vague '+w)+'</b><br>'+(NOM[foc]||foc)+' : '+fmt(v,2)+MU[F.m2])}h.append(d)}}
 if(TB){$('tbl').innerHTML='<table class="t"><tr><th>Lutin</th><th>DPS</th><th>Dégâts / vague</th><th>Temps en vie</th><th>PV reçus</th><th>Évité</th><th>Apparus</th></tr>'+[...A].sort((a,b)=>b.a.dps-a.a.dps).map(r=>'<tr><td>'+r.nom+'</td><td>'+fmt(r.a.dps)+'</td><td>'+fmt(r.a.deg,0)+'</td><td>'+fmt(r.a.vie,0)+' s</td><td>'+fmt(r.a.recu*100,0)+' %</td><td>'+fmt(r.a.par*100,0)+' %</td><td>'+r.a.sp+'</td></tr>').join('')+'</table>'}else $('tbl').innerHTML='';
}
async function charger(){ROWS=[];let msg='Joue quelques vagues : chaque vague terminée ajoute une mesure par type de lutin.';
 try{const r=await fetch(F.srv==='autre'?'/lutins.csv?cible=autre':'/banc/lutins.csv',{cache:'no-store'});
  if(r.ok)ROWS=parse(await r.text());else if(F.srv==='autre')msg='Ce serveur ne répond pas : connecte-toi à lui avec la barre de la page « Prévision et réglages », puis reviens ici.';}catch(e){}
 $('videtxt').textContent=msg;
 const profs=[...new Set(ROWS.map(r=>r.prof))],sel=$('prof');sel.innerHTML='<option value="">Tous les profils</option>'+profs.map(p=>'<option>'+p+'</option>').join('');
 if(!profs.includes(F.prof))F.prof='';sel.value=F.prof;render()}
$('prof').onchange=e=>{F.prof=e.target.value;render()};
$('tb').onclick=()=>{TB=!TB;$('tb').textContent=TB?'Masquer le tableau':'Voir en tableau';render()};
document.querySelectorAll('.seg').forEach(s=>{if(s.id==='srvseg')return;s.onclick=e=>{const b=e.target.closest('button');if(!b)return;s.querySelectorAll('button').forEach(x=>x.classList.remove('on'));b.classList.add('on');F[s.dataset.f]=b.dataset.v;render()}});
(async()=>{let c=null;try{const r=await fetch('/cibles.json');if(r.ok)c=(await r.json()).cibles}catch(e){}
 const seg=$('srvseg');
 if(c&&c.length>1){c.forEach((t,i)=>{const b=document.createElement('button');b.textContent=t.nom;b.dataset.v=t.id;if(i===0)b.className='on';seg.append(b)});
  seg.onclick=e=>{const b=e.target.closest('button');if(!b)return;seg.querySelectorAll('button').forEach(x=>x.classList.remove('on'));b.classList.add('on');F.srv=b.dataset.v;SEL=[];charger()}}
 else $('srvseg').parentElement.style.display='none';
 charger()})();

</script>
</html>
""";
}
