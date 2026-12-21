package noel;

import com.google.gson.Gson;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/**
 * Visual report of the test bench (/banc/rapport): measured win rates by tier with their uncertainty,
 * the simulation of simulations/RAPPORT.md, and a forecast curve whose parameters can be moved.
 *
 * Forecast model: a balance of power per scenario,
 *   R = (elf health x elf damage per second) / (player damage per second x player effective health),
 * both sides summed over the wave (Lanchester square law), the elf damage reduced by the armour,
 * Protection and shield of the profile. The win rate is P = 1 / (1 + exp(-(a + b ln R + c boss))),
 * a, b and c fitted on the fights of the bench. Sliders change R, then the curve: it is an estimate
 * to confirm by a campaign, all the more when the settings go far from what was played.
 */
final class Rapport {
    private Rapport(){}

    private static double armorFactor(double raw,int armor,int toughness){
        return 1-Math.clamp(Math.max(armor/5.0,armor-raw/(2+toughness/4.0)),0,20)/25.0;
    }
    /** Elf damage per second on a player of this profile, divided by the tier multiplier m. */
    private static double dps(Lutins plugin,Lutins.Role r,Banc.Profile p,int t,double m,double damageFactor){
        double raw=plugin.baseDamage(r)*m*damageFactor;
        double prot=p.protection()[t-1]*.04;
        double hit=r==Lutins.Role.GLACE?raw*(1-prot)
            :raw*armorFactor(raw,p.armor()[t-1],p.toughness()[t-1])*(1-prot)*(1-p.shield());
        return hit/(r.attack/20.0)/m;
    }
    private static Map<String,Object> model(Lutins plugin){
        var out=new LinkedHashMap<String,Object>();
        for(var p:Banc.PROFILES){
            var cells=new ArrayList<Map<String,Object>>();
            for(int t=1;t<=Progression.TIERS;t++){
                double m=1+.25*(t-1);
                // Expected composition of the tier: share of each role over the random roll.
                var share=new EnumMap<Lutins.Role,Double>(Lutins.Role.class);
                for(int i=0;i<1000;i++)share.merge(Lutins.Role.of(Progression.pick(t,(i+.5)/1000)),.001,Double::sum);
                double hp=0,dps=0;
                for(var e:share.entrySet()){
                    hp+=e.getValue()*plugin.baseHp(e.getKey());
                    dps+=e.getValue()*dps(plugin,e.getKey(),p,t,m,1);
                }
                double playerDps=p.weapon()[t-1]*p.accuracy()*1.06/(p.interval()/20.0);
                double playerEhp=20+18+6*p.potions()[t-1];
                for(int w=1;w<=Progression.WAVES;w++){
                    var prog=new Progression(Progression.LAST,Progression.LAST);
                    prog.select((t-1)*Progression.WAVES+w-1);
                    for(int n=1;n<=4;n++){
                        int count=Horde.total(prog.size(),n);
                        var cell=new LinkedHashMap<String,Object>();
                        cell.put("t",t);cell.put("w",w);cell.put("n",n);
                        cell.put("hordeHp",count*hp);cell.put("hordeDps",count*dps);
                        double bossHp=0,bossDps=0;
                        if(w==Progression.WAVES){
                            var boss=Lutins.Role.of(t==Progression.TIERS?"perenoel":"chef");
                            var f=Horde.boss(t,n);
                            bossHp=plugin.baseHp(boss)*f[0];
                            bossDps=dps(plugin,boss,p,t,m,f[1]);
                        }
                        cell.put("bossHp",bossHp);cell.put("bossDps",bossDps);
                        cell.put("playerDps",playerDps);cell.put("playerEhp",playerEhp);
                        cells.add(cell);
                    }
                }
            }
            out.put(p.id(),cells);
        }
        return out;
    }
    private static List<Map<String,Object>> rows(File dir){
        var rows=new ArrayList<Map<String,Object>>();
        var files=dir.listFiles((d,name)->name.startsWith("banc-") && name.endsWith(".csv"));
        if(files==null)return rows;
        Arrays.sort(files);
        for(var file:files){
            List<String> lines;
            try{lines=Files.readAllLines(file.toPath(),StandardCharsets.UTF_8);}catch(IOException e){continue;}
            if(lines.size()<2)continue;
            var head=Arrays.asList(lines.getFirst().split(";"));
            String stamp=file.getName().substring(5,Math.min(file.getName().length(),20));
            for(String line:lines.subList(1,lines.size())){
                String[] v=line.split(";");
                java.util.function.Function<String,String> get=k->{int i=head.indexOf(k);return i<0 || i>=v.length?null:v[i];};
                String outcome=get.apply("resultat");
                if(outcome==null || outcome.equals("interrompu"))continue;
                String horde=Objects.requireNonNullElse(get.apply("horde"),"jeu");
                String recul=get.apply("recul_boss");
                // Before 10:27 on 21/12/2026 the game gave the boss no knockback resistance, then 0.5.
                if(recul==null || recul.equals("jeu"))recul=stamp.compareTo("20261221-102700")<0?"0.0":"0.5";
                boolean parry="oui".equals(get.apply("parade"));
                var row=new LinkedHashMap<String,Object>();
                row.put("config","horde "+horde+" • recul du boss "+recul+(parry?" • parade":""));
                row.put("file",file.getName());
                row.put("profile",get.apply("profil"));
                row.put("n",Integer.parseInt(get.apply("joueurs")));
                row.put("t",Integer.parseInt(get.apply("tier")));
                row.put("w",Integer.parseInt(get.apply("vague")));
                row.put("win",outcome.equals("victoire"));
                row.put("s",Double.parseDouble(get.apply("duree_s")));
                row.put("dmg",Double.parseDouble(get.apply("degats_recus")));
                row.put("dead",Integer.parseInt(get.apply("morts_bots")));
                rows.add(row);
            }
        }
        return rows;
    }
    static byte[] json(Lutins plugin,File dir){
        var data=new LinkedHashMap<String,Object>();
        data.put("rows",rows(dir));
        data.put("model",model(plugin));
        data.put("sim",Map.of("waves",SIM_WAVES,"boss",SIM_BOSS));
        return new Gson().toJson(data).getBytes(StandardCharsets.UTF_8);
    }
    // simulations/RAPPORT.md, "groupes successifs", standard profile, 1 / 2 / 4 players.
    static final double[][] SIM_WAVES={{100,100,100},{86.3,96.2,99.1},{65,82.8,94.7},{70.3,91.3,97.2},{57.8,91,95}};
    static final double[][] SIM_BOSS={{37.5,81.3,95.3},{43.8,68.8,89.1},{37.5,54.7,56.3},{40.6,51.6,71.9},{42.2,67.2,70.3}};

    static byte[] page(){
        return PAGE.getBytes(StandardCharsets.UTF_8);
    }
    private static final String PAGE="""
<!DOCTYPE html><html lang="fr"><head><meta charset="utf-8"><title>Rapport du banc d'essai • La Nuit des Lutins</title>
<meta name="viewport" content="width=device-width,initial-scale=1">
<style>
.viz-root{color-scheme:dark;--surface-0:#141821;--surface-1:#1d2430;--line:#2c3544;--text-primary:#e8e6df;--text-secondary:#9fb3c8;
 --muted:#8e9aab;--series-1:#338ced;--series-2:#e76624;--series-3:#00a888;--accent:#ffc14b}
body{margin:0;background:var(--surface-0);color:var(--text-primary);font:15px/1.45 system-ui,sans-serif}
header{padding:14px 24px;background:var(--surface-1);border-bottom:1px solid var(--line);display:flex;gap:22px;align-items:baseline;flex-wrap:wrap}
h1{font-size:20px;margin:0;color:var(--accent)}h2{font-size:16px;margin:0 0 4px;color:var(--text-secondary);font-weight:600}
nav a{color:var(--text-secondary);text-decoration:none;margin-right:14px}nav a.on{color:var(--text-primary);border-bottom:2px solid var(--accent)}
main{padding:16px 24px;display:grid;gap:16px;grid-template-columns:minmax(0,1fr) 320px}
section{background:var(--surface-1);border:1px solid var(--line);border-radius:8px;padding:14px 16px}
.full{grid-column:1/-1}.muted{color:var(--muted);font-size:13px}
.filters{display:flex;gap:14px;flex-wrap:wrap;align-items:center}
select,button{background:var(--surface-0);color:var(--text-primary);border:1px solid var(--line);border-radius:6px;padding:5px 8px;font:inherit}
label.s{display:block;margin:12px 0 2px}label.s b{float:right;font-variant-numeric:tabular-nums}
input[type=range]{width:100%;accent-color:var(--accent)}
.legend{display:flex;gap:16px;flex-wrap:wrap;font-size:13px;color:var(--text-secondary);margin:6px 0}
.legend i{display:inline-block;width:18px;height:0;border-top:2px solid;vertical-align:middle;margin-right:6px}
.legend i.dash{border-top-style:dashed}.legend i.dot{width:8px;height:8px;border:0;border-radius:50%;background:currentColor}
svg text{fill:var(--text-secondary);font-size:12px}#time text,#dmgc text{font-size:10px}
.tip{position:fixed;pointer-events:none;background:#0d1117;border:1px solid var(--line);border-radius:6px;padding:7px 10px;font-size:13px;display:none;max-width:300px;z-index:5}
table{border-collapse:collapse;width:100%;font-variant-numeric:tabular-nums;font-size:14px}
th,td{padding:4px 8px;border-bottom:1px solid var(--line);text-align:right}th{color:var(--text-secondary);font-weight:600}
th:first-child,td:first-child{text-align:left}
.small{display:grid;grid-template-columns:1fr 1fr;gap:16px}
</style></head><body class="viz-root">
<header><h1>Banc d'essai</h1><nav><a href="/banc">Combat en direct</a><a class="on" href="/banc/rapport">Rapport</a></nav>
<span class="muted" id="count"></span></header>
<main>
<section>
 <div class="filters">
  <label>Configuration <select id="config"></select></label>
  <label>Profil <select id="profile"></select></label>
  <label>Combats <select id="kind"><option value="waves">Vagues 1 à 5</option><option value="boss">Vagues de boss</option></select></label>
 </div>
 <h2 style="margin-top:12px">Taux de victoire des joueurs par tier</h2>
 <div class="legend" id="legend"></div>
 <svg id="win" viewBox="0 0 760 360" style="width:100%;height:auto"></svg>
 <p class="muted">Points : taux mesuré sur le banc, avec son intervalle de confiance à 95 % (trait vertical, d'autant plus long que les combats sont peu nombreux).
 Trait plein : prévision du modèle avec les réglages à droite. Tirets : simulation du rapport (profil standard seulement).</p>
</section>
<section>
 <h2>Réglages de la prévision</h2>
 <p class="muted">Ils déplacent le trait plein, pas les points mesurés. Plus on s'éloigne des valeurs jouées, moins la prévision est sûre : une campagne sur le banc la confirme.</p>
 <label class="s">PV des lutins <b id="v-hp"></b></label><input type="range" id="hp" min="0.5" max="2" step="0.05" value="1">
 <label class="s">Dégâts des lutins <b id="v-dmg"></b></label><input type="range" id="dmg" min="0.5" max="2" step="0.05" value="1">
 <label class="s">Hausse par tier <b id="v-g"></b></label><input type="range" id="g" min="0" max="0.6" step="0.05" value="0.25">
 <label class="s">Taille des hordes <b id="v-share"></b></label><input type="range" id="share" min="0.5" max="2" step="0.05" value="1">
 <p><button id="reset">Revenir aux réglages actuels</button></p>
 <h2 style="margin-top:14px">Le modèle</h2>
 <p class="muted" id="fit"></p>
</section>
<section class="full small">
 <div><h2>Durée moyenne d'un combat</h2><svg id="time" viewBox="0 0 380 230" style="width:100%;height:auto"></svg></div>
 <div><h2>Dégâts reçus par joueur, en moyenne</h2><svg id="dmgc" viewBox="0 0 380 230" style="width:100%;height:auto"></svg></div>
</section>
<section class="full"><h2>Tableau des valeurs</h2><table><thead><tr><th>Tier</th><th>Joueurs</th><th>Combats</th><th>Victoires</th><th>Taux mesuré</th><th>Intervalle 95 %</th><th>Prévision</th><th>Simulation</th><th>Durée moy.</th><th>Dégâts reçus / joueur</th></tr></thead><tbody id="table"></tbody></table></section>
</main>
<div class="tip" id="tip"></div>
<script>
const TEAMS=[1,2,4],COLOR={1:'var(--series-1)',2:'var(--series-2)',4:'var(--series-3)'},NAME={1:'1 joueur',2:'2 joueurs',4:'4 joueurs'};
let D,fit;
const $=id=>document.getElementById(id);
const sig=x=>1/(1+Math.exp(-x));
function wilson(k,n){if(!n)return[0,0];const z=1.96,p=k/n,d=1+z*z/n,c=p+z*z/(2*n),r=z*Math.sqrt(p*(1-p)/n+z*z/(4*n*n));return[(c-r)/d,(c+r)/d];}
function cell(profile,t,w,n){return D.model[profile].find(c=>c.t===t&&c.w===w&&c.n===n);}
function lnR(c,s){const m=1+s.g*(c.t-1);const hp=(s.share*c.hordeHp+c.bossHp)*m*s.hp,dps=(s.share*c.hordeDps+c.bossDps)*m*s.dmg;
 return Math.log(Math.max(1e-9,hp*dps)/(c.n*c.playerDps*c.n*c.playerEhp));}
const BASE={hp:1,dmg:1,g:.25,share:1};
function settings(){return{hp:+$('hp').value,dmg:+$('dmg').value,g:+$('g').value,share:+$('share').value};}
function selected(){const cf=$('config').value,pr=$('profile').value;return D.rows.filter(r=>(cf==='*'||r.config===cf)&&r.profile===pr);}
// Logistic regression P(win)=sig(a+b lnR+c boss), Newton steps with a small ridge.
function fitModel(rows,profile){
 const X=rows.map(r=>[1,lnR(cell(profile,r.t,r.w,r.n),BASE),r.w===6?1:0]),y=rows.map(r=>r.win?1:0);
 let w=[0,0,0];
 for(let it=0;it<50;it++){
  const g=[0,0,0],H=[[.01,0,0],[0,.01,0],[0,0,.01]];
  for(let i=0;i<X.length;i++){const p=sig(X[i][0]*w[0]+X[i][1]*w[1]+X[i][2]*w[2]);for(let a=0;a<3;a++){g[a]+=(y[i]-p)*X[i][a];for(let b=0;b<3;b++)H[a][b]+=p*(1-p)*X[i][a]*X[i][b];}}
  for(let a=0;a<3;a++)g[a]-=.01*w[a];
  const s=solve(H,g);w=w.map((v,i)=>v+s[i]);if(Math.hypot(...s)<1e-6)break;
 }
 let ll=0,ll0=0;const mean=y.reduce((a,b)=>a+b,0)/Math.max(1,y.length);
 for(let i=0;i<X.length;i++){const p=Math.min(1-1e-9,Math.max(1e-9,sig(X[i][0]*w[0]+X[i][1]*w[1]+X[i][2]*w[2])));ll+=y[i]?Math.log(p):Math.log(1-p);ll0+=y[i]?Math.log(Math.max(mean,1e-9)):Math.log(Math.max(1-mean,1e-9));}
 return{w,n:X.length,r2:ll0?1-ll/ll0:0};
}
function solve(A,b){const M=A.map((r,i)=>[...r,b[i]]),n=b.length;
 for(let i=0;i<n;i++){let p=i;for(let k=i+1;k<n;k++)if(Math.abs(M[k][i])>Math.abs(M[p][i]))p=k;[M[i],M[p]]=[M[p],M[i]];
  for(let k=0;k<n;k++)if(k!==i){const f=M[k][i]/M[i][i];for(let j=i;j<=n;j++)M[k][j]-=f*M[i][j];}}
 return M.map((r,i)=>r[n]/r[i]);}
function predict(profile,t,n,kind,s){const waves=kind==='boss'?[6]:[1,2,3,4,5];
 return waves.reduce((a,w)=>a+sig(fit.w[0]+fit.w[1]*lnR(cell(profile,t,w,n),s)+fit.w[2]*(w===6?1:0)),0)/waves.length;}
function stats(rows,kind){const out={};
 for(const r of rows){if((kind==='boss')!==(r.w===6))continue;const k=r.t+'|'+r.n;const o=out[k]??={n:0,k:0,s:0,dmg:0};o.n++;o.k+=r.win?1:0;o.s+=r.s;o.dmg+=r.dmg/r.n;}
 return out;}
const svgEl=(tag,attrs)=>{const e=document.createElementNS('http://www.w3.org/2000/svg',tag);for(const k in attrs)e.setAttribute(k,attrs[k]);return e;};
function axes(svg,W,H,L,B,ymax,yfmt,ylab){
 svg.innerHTML='';const T=14,R=W-16;
 const x=t=>L+(t-1)*(R-L)/4,y=v=>H-B-(v/ymax)*(H-B-T);
 for(let i=0;i<=4;i++){const v=ymax*i/4;svg.append(svgEl('line',{x1:L,x2:R,y1:y(v),y2:y(v),stroke:'#2c3544','stroke-width':1}));
  const tx=svgEl('text',{x:L-8,y:y(v)+4,'text-anchor':'end'});tx.textContent=yfmt(v);svg.append(tx);}
 for(let t=1;t<=5;t++){const tx=svgEl('text',{x:x(t),y:H-B+18,'text-anchor':'middle'});tx.textContent='Tier '+t;svg.append(tx);}
 if(ylab){const tx=svgEl('text',{x:L,y:10});tx.textContent=ylab;svg.append(tx);}
 return{x,y};}
function path(points,attrs){return svgEl('path',{d:points.map((p,i)=>(i?'L':'M')+p[0].toFixed(1)+' '+p[1].toFixed(1)).join(' '),fill:'none',...attrs});}
const tip=$('tip');
function hover(el,html){el.addEventListener('mousemove',e=>{tip.innerHTML=html;tip.style.display='block';tip.style.left=(e.clientX+14)+'px';tip.style.top=(e.clientY+14)+'px';});
 el.addEventListener('mouseleave',()=>tip.style.display='none');}
const pct=v=>Math.round(v*100)+' %';
function draw(){
 const profile=$('profile').value,kind=$('kind').value,s=settings(),rows=selected();
 for(const k of ['hp','dmg','share'])$('v-'+k).textContent='×'+s[k].toFixed(2);
 $('v-g').textContent='+'+Math.round(s.g*100)+' % par tier';
 fit=fitModel(rows,profile);
 const st=stats(rows,kind);
 const moved=JSON.stringify(s)!==JSON.stringify(BASE);
 const showSim=profile==='standard';
 $('legend').innerHTML=TEAMS.map(n=>'<span style="color:'+COLOR[n]+'"><i class="dot"></i></span><span>'+NAME[n]+'</span>').join(' ')
  +' <span><i style="border-color:var(--text-secondary)"></i>prévision</span>'+(showSim?' <span><i class="dash" style="border-color:var(--text-secondary)"></i>simulation</span>':'')
  +(moved?' <span><i class="dash" style="border-color:#4a5566"></i>prévision aux réglages actuels</span>':'');
 const svg=$('win'),{x,y}=axes(svg,760,360,52,28,1,v=>pct(v));
 TEAMS.forEach((n,ti)=>{
  if(showSim){const sim=D.sim[kind==='boss'?'boss':'waves'];svg.append(path([1,2,3,4,5].map(t=>[x(t),y(sim[t-1][ti]/100)]),{stroke:COLOR[n],'stroke-width':1.5,'stroke-dasharray':'5 4',opacity:.55}));}
  if(moved)svg.append(path([1,2,3,4,5].map(t=>[x(t),y(predict(profile,t,n,kind,BASE))]),{stroke:'#4a5566','stroke-width':1.5,'stroke-dasharray':'2 3'}));
  const line=[1,2,3,4,5].map(t=>[x(t),y(predict(profile,t,n,kind,s))]);
  svg.append(path(line,{stroke:COLOR[n],'stroke-width':2}));
  const end=svgEl('text',{x:line[4][0]+6,y:line[4][1]+4});end.textContent=n;end.style.fill='var(--text-primary)';svg.append(end);
 });
 TEAMS.forEach((n,ti)=>{for(let t=1;t<=5;t++){const o=st[t+'|'+n];if(!o)continue;
  const off=(ti-1)*7,cx=x(t)+off,[lo,hi]=wilson(o.k,o.n);
  svg.append(svgEl('line',{x1:cx,x2:cx,y1:y(lo),y2:y(hi),stroke:COLOR[n],'stroke-width':2,opacity:.6}));
  const dot=svgEl('circle',{cx,cy:y(o.k/o.n),r:5,fill:COLOR[n],stroke:'#1d2430','stroke-width':2});svg.append(dot);
  const hit=svgEl('rect',{x:cx-9,y:y(hi)-6,width:18,height:Math.max(14,y(lo)-y(hi)+12),fill:'transparent'});svg.append(hit);
  const sim=D.sim[kind==='boss'?'boss':'waves'][t-1][ti];
  hover(hit,'<b>Tier '+t+' • '+NAME[n]+'</b><br>'+o.k+' victoires sur '+o.n+' combats ('+pct(o.k/o.n)+')<br>Intervalle 95 % : '+pct(lo)+' à '+pct(hi)
   +'<br>Prévision : '+pct(predict(profile,t,n,kind,s))+(showSim?'<br>Simulation : '+sim+' %':''));}});
 small($('time'),st,o=>o.s/o.n,v=>Math.round(v)+' s',90);
 small($('dmgc'),st,o=>o.dmg/o.n,v=>Math.round(v)+' PV',null);
 const [a,b,c]=fit.w;
 $('fit').innerHTML='Calé sur '+fit.n+' combats. Victoire = 1 / (1 + e<sup>−('+a.toFixed(2)+' '+(b<0?'−':'+')+' '+Math.abs(b).toFixed(2)+' ln R '+(c<0?'−':'+')+' '+Math.abs(c).toFixed(2)+' boss)</sup>), '
  +'où R est le rapport de force : PV × dégâts par seconde des lutins de la vague, divisé par dégâts par seconde × résistance des joueurs (armure, Protection, bouclier, potions). '
  +'Le modèle explique '+Math.round(fit.r2*100)+' % de l\\'incertitude des résultats (pseudo-R² de McFadden). '
  +(fit.n<60?'<b>Peu de combats pour cette sélection : prévision fragile.</b> ':'')
  +'Le recul du boss, la parade et la variante de horde se choisissent dans « Configuration », parmi les valeurs déjà jouées.';
 $('table').innerHTML=[1,2,3,4,5].flatMap(t=>TEAMS.map((n,ti)=>{const o=st[t+'|'+n];const [lo,hi]=o?wilson(o.k,o.n):[0,0];
  return '<tr><td>T'+t+'</td><td>'+n+'</td><td>'+(o?o.n:0)+'</td><td>'+(o?o.k:'—')+'</td><td>'+(o?pct(o.k/o.n):'—')+'</td><td>'+(o?pct(lo)+' – '+pct(hi):'—')
  +'</td><td>'+pct(predict(profile,t,n,kind,s))+'</td><td>'+(showSim?D.sim[kind==='boss'?'boss':'waves'][t-1][ti]+' %':'—')+'</td><td>'+(o?Math.round(o.s/o.n)+' s':'—')+'</td><td>'+(o?Math.round(o.dmg/o.n)+' PV':'—')+'</td></tr>';})).join('');
 $('count').textContent=rows.length+' combats dans la sélection • '+D.rows.length+' au total';
}
function small(svg,st,f,fmt,fixed){
 let max=fixed??0;if(!fixed){for(const k in st)max=Math.max(max,f(st[k]));max=Math.max(10,Math.ceil(max/10)*10);}
 const {x,y}=axes(svg,380,230,44,26,max,fmt);
 TEAMS.forEach((n,ti)=>{const pts=[];for(let t=1;t<=5;t++){const o=st[t+'|'+n];if(o)pts.push([x(t),y(f(o)),t,o]);}
  if(pts.length>1)svg.append(path(pts,{stroke:COLOR[n],'stroke-width':2}));
  for(const [cx,cy,t,o] of pts){svg.append(svgEl('circle',{cx,cy,r:4,fill:COLOR[n],stroke:'#1d2430','stroke-width':2}));
   const hit=svgEl('circle',{cx,cy,r:10,fill:'transparent'});svg.append(hit);hover(hit,'<b>Tier '+t+' • '+NAME[n]+'</b><br>'+fmt(f(o))+' ('+o.n+' combats)');}
  if(pts.length){const l=pts.at(-1),tx=svgEl('text',{x:l[0]+6,y:l[1]+4});tx.textContent=n;tx.style.fill='var(--text-primary)';svg.append(tx);}});
}
async function start(){
 D=await (await fetch('/banc/rapport.json',{cache:'no-store'})).json();
 const configs=[...new Set(D.rows.map(r=>r.config))];
 const count=c=>D.rows.filter(r=>r.config===c).length;
 configs.sort((a,b)=>count(b)-count(a));
 $('config').innerHTML=configs.map(c=>'<option value="'+c+'">'+c+' ('+count(c)+' combats)</option>').join('')+'<option value="*">Toutes les données</option>';
 const profiles=[...new Set(D.rows.map(r=>r.profile))];
 $('profile').innerHTML=(profiles.length?profiles:['standard']).map(p=>'<option>'+p+'</option>').join('');
 for(const id of ['config','profile','kind','hp','dmg','g','share'])$(id).addEventListener('input',draw);
 $('reset').onclick=()=>{$('hp').value=1;$('dmg').value=1;$('g').value=.25;$('share').value=1;draw();};
 draw();
}
start();
</script></body></html>
""";
}
