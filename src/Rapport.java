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
 * both sides summed over the wave (Lanchester square law), each elf hit reduced by the Minecraft armour
 * formula (armour, toughness, Protection, shield of the profile), so that a big hit pierces more. The win rate is P = 1 / (1 + exp(-(a + b ln R + c boss))),
 * a, b and c fitted on the fights of the bench. Sliders change R, then the curve: it is an estimate
 * to confirm by a campaign, all the more when the settings go far from what was played.
 */
final class Rapport {
    private Rapport(){}

    /** Ingredients of the forecast: the browser computes the balance of power, armour included, for any multiplier. */
    private static Map<String,Object> model(Lutins plugin){
        var out=new LinkedHashMap<String,Object>();
        var profiles=new LinkedHashMap<String,Object>();
        for(var p:Banc.PROFILES){
            var m=new LinkedHashMap<String,Object>();
            m.put("armor",p.armor());m.put("toughness",p.toughness());
            m.put("protection",Arrays.stream(p.protection()).mapToDouble(v->v*.04).toArray());
            m.put("shield",p.shield());m.put("weapon",p.weapon());m.put("accuracy",p.accuracy());
            m.put("interval",p.interval());m.put("potions",p.potions());
            profiles.put(p.id(),m);
        }
        out.put("profiles",profiles);
        var roles=new LinkedHashMap<String,Object>();
        for(var r:Lutins.Role.values())
            roles.put(r.id,Map.of("hp",plugin.baseHp(r),"dmg",plugin.baseDamage(r),"attack",plugin.attackTicks(r),"magic",r==Lutins.Role.GLACE,"boss",r.boss()));
        out.put("roles",roles);
        // Expected composition of each tier: share of each role over the random roll.
        var mix=new ArrayList<Map<String,Double>>();
        for(int t=1;t<=Progression.TIERS;t++){
            var share=new LinkedHashMap<String,Double>();
            for(int i=0;i<1000;i++)share.merge(Lutins.Role.of(Progression.pick(t,(i+.5)/1000)).id,.001,Double::sum);
            mix.add(share);
        }
        out.put("mix",mix);
        var counts=new LinkedHashMap<String,Integer>();
        var boss=new LinkedHashMap<String,Object>();
        for(int t=1;t<=Progression.TIERS;t++){
            for(int w=1;w<=Progression.WAVES;w++){
                var prog=new Progression(Progression.LAST,Progression.LAST);
                prog.select((t-1)*Progression.WAVES+w-1);
                counts.put(t+"|"+w,prog.size());
            }
            for(int n=1;n<=4;n++){
                var f=Horde.boss(t,n);
                boss.put(t+"|"+n,Map.of("id",t==Progression.TIERS?"perenoel":"chef","hp",f[0],"dmg",f[1]));
            }
        }
        out.put("counts",counts);
        out.put("boss",boss);
        out.put("growth",Banc.GAME_GROWTH);
        out.put("shares",new double[]{Horde.share(1),Horde.share(2),Horde.share(3),Horde.share(4)});
        out.put("caps",new int[]{Horde.cap(1),Horde.cap(2),Horde.cap(3),Horde.cap(4)});
        out.put("types",Progression.TYPES);out.put("from",Progression.FROM);out.put("freq",Progression.WEIGHT);
        out.put("hordes",Horde.WEIGHTS);
        var labels=new LinkedHashMap<String,String>();
        for(var r:Lutins.Role.values())labels.put(r.id,r.label);
        out.put("labels",labels);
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
                row.put("horde",horde);
                row.put("file",file.getName());
                row.put("profile",get.apply("profil"));
                row.put("n",Integer.parseInt(get.apply("joueurs")));
                row.put("t",Integer.parseInt(get.apply("tier")));
                row.put("w",Integer.parseInt(get.apply("vague")));
                row.put("win",outcome.equals("victoire"));
                row.put("s",Double.parseDouble(get.apply("duree_s")));
                row.put("dmg",Double.parseDouble(get.apply("degats_recus")));
                row.put("dead",Integer.parseInt(get.apply("morts_bots")));
                // Multipliers actually played; older files used the game ones.
                int tier=Integer.parseInt(get.apply("tier"));
                String hpM=get.apply("mult_pv"),dmgM=get.apply("mult_degats");
                row.put("hpM",hpM==null?Banc.GAME_GROWTH[tier-1]:Double.parseDouble(hpM));
                row.put("dmgM",dmgM==null?Banc.GAME_GROWTH[tier-1]:Double.parseDouble(dmgM));
                String part=get.apply("part_horde");
                int players=Integer.parseInt(get.apply("joueurs"));
                row.put("share",part==null?Horde.share(players):Double.parseDouble(part));
                String size=get.apply("taille_vague");
                row.put("size",size==null?1.0:Double.parseDouble(size));
                String cap=get.apply("plafond");
                row.put("cap",cap==null?Horde.cap(players):Integer.parseInt(cap));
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

    static byte[] page(){return (HEAD.replace("TITLE","Rapport")+REPORT+COMMON+REPORT_JS).getBytes(StandardCharsets.UTF_8);}
    static byte[] forecast(){return (HEAD.replace("TITLE","Prévision et réglages")+FORECAST+COMMON+FORECAST_JS).getBytes(StandardCharsets.UTF_8);}

    // ---- Pages. French text uses the typographic apostrophe so that JavaScript strings need no escape. ----
    private static final String HEAD="""
<!DOCTYPE html><html lang="fr"><head><meta charset="utf-8"><title>TITLE • Banc d’essai • La Nuit des Lutins</title>
<meta name="viewport" content="width=device-width,initial-scale=1">
<style>
.viz-root{color-scheme:dark;--bg:#0f131a;--surface-0:#141821;--surface-1:#1d2430;--surface-2:#252e3d;--line:#2c3544;--text-primary:#e8e6df;--text-secondary:#9fb3c8;
 --muted:#8e9aab;--series-1:#338ced;--series-2:#e76624;--series-3:#00a888;--accent:#ffc14b}
*{box-sizing:border-box}
body{margin:0;background:var(--bg);color:var(--text-primary);font:15px/1.45 system-ui,Segoe UI,sans-serif}
header{padding:20px 24px 12px;display:flex;gap:16px;align-items:center;flex-wrap:wrap;border-bottom:1px solid var(--line)}
h1{font-size:22px;margin:0;color:var(--accent);letter-spacing:.2px}h2{font-size:16px;margin:0 0 4px;color:var(--text-primary);font-weight:600}
nav{display:flex;gap:14px}nav a{color:var(--text-secondary);text-decoration:none;padding-bottom:2px}nav a:hover{color:var(--text-primary)}nav a.on{color:var(--text-primary);border-bottom:2px solid var(--accent)}
main{max-width:1240px;margin:0 auto;padding:18px 22px 60px;display:grid;gap:16px;grid-template-columns:minmax(0,1fr) 330px}
section{background:var(--surface-1);border:1px solid var(--line);border-radius:14px;padding:18px 20px}
.full{grid-column:1/-1}.muted{color:var(--muted);font-size:13px}
.filters{display:flex;gap:14px;flex-wrap:wrap;align-items:center}
select,button,input[type=number]{background:var(--surface-0);color:var(--text-primary);border:1px solid var(--line);border-radius:9px;padding:6px 11px;font:inherit;font-size:14px}
button{cursor:pointer;background:var(--surface-2)}button:hover{border-color:#3b4a60}button:disabled{opacity:.45;cursor:default}
select:hover,input[type=number]:hover{border-color:#3b4a60}
input[type=number]{width:64px;text-align:right}input.changed{border-color:var(--accent)}
label.s{display:block;margin:10px 0 2px}label.s b{float:right;font-variant-numeric:tabular-nums}
input[type=range]{width:100%;accent-color:var(--accent)}
.legend{display:flex;gap:16px;flex-wrap:wrap;font-size:13px;color:var(--text-secondary);margin:6px 0}
.legend i{display:inline-block;width:18px;height:0;border-top:2px solid;vertical-align:middle;margin-right:6px}
.legend i.dash{border-top-style:dashed}.legend i.dot{width:8px;height:8px;border:0;border-radius:50%;background:currentColor;margin-right:4px}
svg text{fill:var(--text-secondary);font-size:12px}#time text,#dmgc text{font-size:10px}
.tip{position:fixed;pointer-events:none;background:#0b0e13;border:1px solid var(--line);border-radius:10px;padding:9px 12px;box-shadow:0 8px 24px rgba(0,0,0,.45);font-size:13px;display:none;max-width:300px;z-index:5}
table{border-collapse:collapse;width:100%;font-variant-numeric:tabular-nums;font-size:14px}
th,td{padding:4px 8px;border-bottom:1px solid var(--line);text-align:right}th{color:var(--text-secondary);font-weight:600}
th:first-child,td:first-child{text-align:left}
.small{display:grid;grid-template-columns:1fr 1fr;gap:16px}
pre{background:var(--surface-0);border:1px solid var(--line);border-radius:10px;padding:8px 10px;font-size:13px;white-space:pre-wrap;margin:6px 0}
</style></head><body class="viz-root">
""";
    private static final String NAV_REPORT="""
<header><h1>Banc d’essai</h1><nav><a href="/banc">Combat en direct</a><a class="on" href="/banc/rapport">Rapport</a><a href="/banc/prevision">Prévision et réglages</a><a href="/banc/stats">Stats par lutin</a></nav><span class="muted" id="count"></span></header>
""";
    private static final String REPORT=NAV_REPORT+"""
<main>
<section class="full">
 <div class="filters">
  <label>Configuration <select id="config"></select></label>
  <label>Profil <select id="profile"></select></label>
  <label>Combats <select id="kind"><option value="waves">Vagues 1 à 5</option><option value="boss">Vagues de boss</option></select></label>
 </div>
 <h2 style="margin-top:12px">Taux de victoire des joueurs par tier</h2>
 <div class="legend" id="legend"></div>
 <svg id="win" viewBox="0 0 1000 360" style="width:100%;height:auto"></svg>
 <p class="muted">Points : taux mesuré sur le banc, avec son intervalle de confiance à 95 % (trait vertical, d’autant plus long que les combats sont peu nombreux). Tirets : simulation du rapport (profil standard seulement). Les combats joués avec des PV, des dégâts ou des parts de horde modifiés sont inclus : le détail est dans les CSV.</p>
</section>
<section class="full small">
 <div><h2>Durée moyenne d’un combat</h2><svg id="time" viewBox="0 0 380 230" style="width:100%;height:auto"></svg></div>
 <div><h2>Dégâts reçus par joueur, en moyenne</h2><svg id="dmgc" viewBox="0 0 380 230" style="width:100%;height:auto"></svg></div>
</section>
<section class="full"><h2>Tableau des valeurs</h2><table><thead><tr><th>Tier</th><th>Joueurs</th><th>Combats</th><th>Victoires</th><th>Taux mesuré</th><th>Intervalle 95 %</th><th>Simulation</th><th>Durée moy.</th><th>Dégâts reçus / joueur</th><th>Bots morts moy.</th></tr></thead><tbody id="table"></tbody></table></section>
</main>
""";
    private static final String FORECAST="""
<style>
/* Two columns: the curve stays on screen (sticky) while the settings scroll beside it. */
main.fc{grid-template-columns:minmax(0,1fr) minmax(0,1fr);align-items:start}
.stick{position:sticky;top:8px;display:grid;gap:12px}
.groups{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:10px 18px}
.groups h3{font-size:13px;color:var(--text-secondary);margin:0 0 4px;font-weight:600}
.row{display:grid;grid-template-columns:62px minmax(0,1fr) 58px;gap:6px;align-items:center;font-size:13px;margin:2px 0}
.row b{text-align:right;font-variant-numeric:tabular-nums;font-weight:600}
.row input[type=range]{margin:0}
.row input.val{width:100%;box-sizing:border-box;padding:1px 4px;font-size:13px}
.fc table input[type=number]{width:52px;padding:2px 4px}
.fc td,.fc th{padding:3px 5px}
.fc section h3{font-size:13px;color:var(--text-secondary);margin:12px 0 4px;font-weight:600}
.mini{width:auto}.mini td[colspan]{padding:0 0 8px 24px}.bascule{background:none;border:0;color:inherit;cursor:pointer;text-align:left;padding:2px 0}
.fc section{padding:10px 14px}
@media (max-width:1100px){main.fc{grid-template-columns:1fr}.stick{position:static}.groups{grid-template-columns:1fr}}
</style>
<header><h1>Banc d’essai</h1><nav><a href="/banc">Combat en direct</a><a href="/banc/rapport">Rapport</a><a class="on" href="/banc/prevision">Prévision et réglages</a><a href="/banc/stats">Stats par lutin</a></nav><span class="muted" id="count"></span></header>
<main class="fc">
<div class="stick">
<section>
 <div class="filters">
  <label>Calage sur <select id="config"></select></label>
  <label>Profil <select id="profile"></select></label>
  <label>Combats <select id="kind"><option value="waves">Vagues 1 à 5</option><option value="boss">Vagues de boss</option></select></label>
 </div>
 <div class="legend" id="legend"></div>
 <svg id="win" viewBox="0 0 760 360" style="width:100%;height:auto;max-height:58vh"></svg>
 <p class="muted" style="margin:4px 0 0">Trait plein : prévision avec tes réglages. Pointillé gris : réglages actuels du jeu. Points : taux mesurés sur le banc.</p>
</section>
<section id="barre" style="display:none">
 <p style="margin:0"><b>Serveur :</b> <select id="cible"></select>
 <span id="connex" style="display:none"><input type="password" id="mdp" placeholder="Mot de passe de ce serveur" autocomplete="off"> <button id="seco">Se connecter</button></span>
 <button id="recup">Récupérer ses réglages</button> <button id="diffuse">Diffuser sur ce serveur</button></p>
 <p style="margin:6px 0 0"><b>Profil :</b> <select id="prof"></select> <button id="pcharge">Charger dans la page</button> <button id="psauve">Enregistrer sous…</button> <button id="psuppr">Supprimer</button></p>
 <p class="muted" id="msgbarre" style="margin:6px 0 0"></p>
</section>
<section>
 <p style="margin:0"><button id="copy">Copier mes réglages pour Claude</button> <button id="serveur">Reprendre les réglages du serveur</button> <button id="reset">Revenir aux réglages du jeu</button></p>
 <p class="muted" id="saved" style="margin:6px 0 0">Les réglages du serveur sont chargés à l’ouverture de la page.</p>
 <pre id="summary" style="display:none;max-height:22vh;overflow:auto"></pre>
</section>
</div>
<div style="display:grid;gap:12px">
<section>
 <h2>Réglages globaux</h2>
 <p style="margin:0 0 6px"><label>Hausse des PV par tier <input type="number" id="g" step="0.05" min="0" value="0.25"></label> <span class="muted">(0,25 = +25 % à chaque tier)</span></p>
 <p style="margin:0 0 6px"><label>Répit entre vagues <input type="number" id="ri" step="5" min="15" max="900" value="120"> s</label> <label style="margin-left:12px">Durée max d’une vague <input type="number" id="dm" step="5" min="30" max="300" value="90"> s</label> <span class="muted">(sans effet sur les courbes, envoyés au serveur)</span></p>
 <h3>Par tier</h3>
 <p style="margin:0 0 4px"><button id="dev-tout">Tout développer</button> <button id="dev-rien">Tout replier</button></p>
 <table class="mini" id="tiers"></table>
 <h3>Par nombre de joueurs</h3><table class="mini" id="joueurs"></table>
 <h3>Dégâts par tier (multiplicateur)</h3><table class="mini" id="degs"></table>
</section>
<section>
 <h2>Les lutins</h2>
 <table><thead><tr><th>Lutin</th><th>PV</th><th>Dégâts</th><th>Cadence (s)</th><th>Dès le tier</th><th>Fréquence</th><th>Place</th><th>Part T5</th></tr></thead><tbody id="roles"></tbody></table>
 <p class="muted" style="margin:8px 0 0">PV et dégâts au tier 1 (multipliés ensuite par tier). Cadence : secondes entre deux attaques. Fréquence : poids dans le tirage des vagues, à partir du tier indiqué. Place : ce qu’il occupe sous le plafond (le jeu compte 1). Les boss ne comptent que dans « Vagues de boss ». Valeurs modifiées encadrées en jaune.</p>
</section>
</div>
<section class="full">
 <h2>Le modèle</h2><p class="muted" id="fit"></p>
 <h2 style="margin-top:12px">Pour essayer ces réglages</h2><div id="export" class="muted"></div>
</section>
</main>
""";
    private static final String COMMON="""
<div class="tip" id="tip"></div>
<script>
const TEAMS=[1,2,4],COLOR={1:'var(--series-1)',2:'var(--series-2)',4:'var(--series-3)'},NAME={1:'1 joueur',2:'2 joueurs',4:'4 joueurs'};
let D;
const $=id=>document.getElementById(id);
const sig=x=>1/(1+Math.exp(-x));
const pct=v=>Math.round(v*100)+' %';
function wilson(k,n){if(!n)return[0,0];const z=1.96,p=k/n,d=1+z*z/n,c=p+z*z/(2*n),r=z*Math.sqrt(p*(1-p)/n+z*z/(4*n*n));return[(c-r)/d,(c+r)/d];}
function selected(){const cf=$('config').value,pr=$('profile').value;return D.rows.filter(r=>(cf==='*'||r.config===cf)&&r.profile===pr);}
function stats(rows,kind){const out={};
 for(const r of rows){if((kind==='boss')!==(r.w===6))continue;const k=r.t+'|'+r.n;const o=out[k]??={n:0,k:0,s:0,dmg:0,dead:0};o.n++;o.k+=r.win?1:0;o.s+=r.s;o.dmg+=r.dmg/r.n;o.dead+=r.dead;}
 return out;}
const svgEl=(tag,attrs)=>{const e=document.createElementNS('http://www.w3.org/2000/svg',tag);for(const k in attrs)e.setAttribute(k,attrs[k]);return e;};
function axes(svg,W,H,L,B,ymax,yfmt){
 svg.innerHTML='';const T=14,R=W-24;
 const x=t=>L+(t-1)*(R-L)/4,y=v=>H-B-(v/ymax)*(H-B-T);
 for(let i=0;i<=4;i++){const v=ymax*i/4;svg.append(svgEl('line',{x1:L,x2:R,y1:y(v),y2:y(v),stroke:'#2c3544','stroke-width':1}));
  const tx=svgEl('text',{x:L-8,y:y(v)+4,'text-anchor':'end'});tx.textContent=yfmt(v);svg.append(tx);}
 for(let t=1;t<=5;t++){const tx=svgEl('text',{x:x(t),y:H-B+18,'text-anchor':'middle'});tx.textContent='Tier '+t;svg.append(tx);}
 return{x,y};}
function path(points,attrs){return svgEl('path',{d:points.map((p,i)=>(i?'L':'M')+p[0].toFixed(1)+' '+p[1].toFixed(1)).join(' '),fill:'none',...attrs});}
const tip=$('tip');
function hover(el,html){el.addEventListener('mousemove',e=>{tip.innerHTML=html;tip.style.display='block';tip.style.left=(e.clientX+14)+'px';tip.style.top=(e.clientY+14)+'px';});
 el.addEventListener('mouseleave',()=>tip.style.display='none');}
function points(svg,x,y,st,kind,extra,radius){
 TEAMS.forEach((n,ti)=>{for(let t=1;t<=5;t++){const o=st[t+'|'+n];if(!o)continue;
  const cx=x(t)+(ti-1)*7,[lo,hi]=wilson(o.k,o.n);
  svg.append(svgEl('line',{x1:cx,x2:cx,y1:y(lo),y2:y(hi),stroke:COLOR[n],'stroke-width':2,opacity:.55}));
  svg.append(svgEl('circle',{cx,cy:y(o.k/o.n),r:radius,fill:COLOR[n],stroke:'#1d2430','stroke-width':2}));
  const hit=svgEl('rect',{x:cx-9,y:y(hi)-6,width:18,height:Math.max(14,y(lo)-y(hi)+12),fill:'transparent'});svg.append(hit);
  hover(hit,'<b>Tier '+t+' • '+NAME[n]+'</b><br>'+o.k+' victoires sur '+o.n+' combats ('+pct(o.k/o.n)+')<br>Intervalle 95 % : '+pct(lo)+' à '+pct(hi)+extra(t,n,ti));}});}
function simLines(svg,x,y,kind){const sim=D.sim[kind==='boss'?'boss':'waves'];
 TEAMS.forEach((n,ti)=>svg.append(path([1,2,3,4,5].map(t=>[x(t),y(sim[t-1][ti]/100)]),{stroke:COLOR[n],'stroke-width':1.5,'stroke-dasharray':'5 4',opacity:.55})));}
function endLabel(svg,p,n){const tx=svgEl('text',{x:p[0]+6,y:p[1]+4});tx.textContent=n;tx.style.fill='var(--text-primary)';svg.append(tx);}
async function load(){
 D=await (await fetch('/banc/rapport.json',{cache:'no-store'})).json();
 const configs=[...new Set(D.rows.map(r=>r.config))],count=c=>D.rows.filter(r=>r.config===c).length;
 configs.sort((a,b)=>count(b)-count(a));
 $('config').innerHTML=configs.map(c=>'<option value="'+c+'">'+c+' ('+count(c)+' combats)</option>').join('')+'<option value="*">Toutes les données</option>';
 const profiles=[...new Set(D.rows.map(r=>r.profile))];
 $('profile').innerHTML=(profiles.length?profiles:['standard']).map(p=>'<option>'+p+'</option>').join('');
}
</script>
""";
    private static final String REPORT_JS="""
<script>
function small(svg,st,f,fmt,fixed){
 let max=fixed??0;if(!fixed){for(const k in st)max=Math.max(max,f(st[k]));max=Math.max(10,Math.ceil(max/10)*10);}
 const {x,y}=axes(svg,380,230,44,26,max,fmt);
 TEAMS.forEach(n=>{const pts=[];for(let t=1;t<=5;t++){const o=st[t+'|'+n];if(o)pts.push([x(t),y(f(o)),t,o]);}
  if(pts.length>1)svg.append(path(pts,{stroke:COLOR[n],'stroke-width':2}));
  for(const [cx,cy,t,o] of pts){svg.append(svgEl('circle',{cx,cy,r:4,fill:COLOR[n],stroke:'#1d2430','stroke-width':2}));
   const hit=svgEl('circle',{cx,cy,r:10,fill:'transparent'});svg.append(hit);hover(hit,'<b>Tier '+t+' • '+NAME[n]+'</b><br>'+fmt(f(o))+' ('+o.n+' combats)');}
  if(pts.length)endLabel(svg,pts.at(-1),n);});
}
function draw(){
 const profile=$('profile').value,kind=$('kind').value,rows=selected(),st=stats(rows,kind),showSim=profile==='standard';
 $('legend').innerHTML=TEAMS.map(n=>'<span><span style="color:'+COLOR[n]+'"><i class="dot"></i></span>'+NAME[n]+'</span>').join('')
  +(showSim?'<span><i class="dash" style="border-color:var(--text-secondary)"></i>simulation</span>':'');
 const svg=$('win'),{x,y}=axes(svg,1000,360,52,28,1,pct);
 if(showSim)simLines(svg,x,y,kind);
 TEAMS.forEach(n=>{const pts=[];for(let t=1;t<=5;t++){const o=st[t+'|'+n];if(o)pts.push([x(t)+(TEAMS.indexOf(n)-1)*7,y(o.k/o.n)]);}
  if(pts.length>1)svg.append(path(pts,{stroke:COLOR[n],'stroke-width':1.5,opacity:.45}));if(pts.length)endLabel(svg,pts.at(-1),n);});
 points(svg,x,y,st,kind,(t,n,ti)=>showSim?'<br>Simulation : '+D.sim[kind==='boss'?'boss':'waves'][t-1][ti]+' %':'',5);
 small($('time'),st,o=>o.s/o.n,v=>Math.round(v)+' s',90);
 small($('dmgc'),st,o=>o.dmg/o.n,v=>Math.round(v)+' PV',null);
 $('table').innerHTML=[1,2,3,4,5].flatMap(t=>TEAMS.map((n,ti)=>{const o=st[t+'|'+n];const [lo,hi]=o?wilson(o.k,o.n):[0,0];
  return '<tr><td>T'+t+'</td><td>'+n+'</td><td>'+(o?o.n:0)+'</td><td>'+(o?o.k:'—')+'</td><td>'+(o?pct(o.k/o.n):'—')+'</td><td>'+(o?pct(lo)+' – '+pct(hi):'—')
  +'</td><td>'+(showSim?D.sim[kind==='boss'?'boss':'waves'][t-1][ti]+' %':'—')+'</td><td>'+(o?Math.round(o.s/o.n)+' s':'—')+'</td><td>'+(o?Math.round(o.dmg/o.n)+' PV':'—')+'</td><td>'+(o?(o.dead/o.n).toFixed(2):'—')+'</td></tr>';})).join('');
 $('count').textContent=rows.length+' combats dans la sélection • '+D.rows.length+' au total';
}
load().then(()=>{for(const id of ['config','profile','kind'])$(id).addEventListener('input',draw);draw();});
</script></body></html>
""";
    private static final String FORECAST_JS="""
<script>
let GAME,CFG,fit;
// Damage of one hit after the armour, toughness, Protection and shield of the profile (Minecraft formula).
function armor(raw,a,tg){return 1-Math.min(20,Math.max(a/5,a-raw/(2+tg/4)))/25;}
function hitDps(r,P,t,mult){const raw=r.dmg*mult,prot=P.protection[t-1];
 const hit=r.magic?raw*(1-prot):raw*armor(raw,P.armor[t-1],P.toughness[t-1])*(1-prot)*(1-P.shield);return hit/(r.attack/20);}
function mix(cfg,t){const out={};let total=0;for(const id of D.model.types)if(cfg.roles[id].from<=t){out[id]=cfg.roles[id].freq;total+=cfg.roles[id].freq;}
 for(const id in out)out[id]/=total||1;return out;}
// Balance of power of a wave (Lanchester): health of the whole wave x damage per second of the elves alive at once
// (at most the cap, in places), over damage per second x effective health of the players.
function lnR(cfg,profile,t,w,n){
 const M=D.model,P=M.profiles[profile],m=mix(cfg,t),hpM=1+cfg.g*(t-1),dmgM=cfg.dmg[t-1];
 let hp=0,dps=0,place=0;for(const id in m){const r=cfg.roles[id];hp+=m[id]*r.hp*hpM;dps+=m[id]*hitDps(r,P,t,dmgM);place+=m[id]*r.place;}
 // Fights already played: reference size x size factor x share. New settings: places of the wave over the mean place of an elf.
 const budget=w===6?(cfg.start[t-1]+4*cfg.step[t-1])/2:cfg.start[t-1]+(w-1)*cfg.step[t-1];
 const count=Math.max(1,Math.round(cfg.legacy?M.counts[t+'|'+w]*cfg.share[n-1]*cfg.size[t-1]:budget*cfg.share[n-1]/Math.max(.05,place)));
 const cap=cfg.cap[n-1];let alive,H=hp*count,S;
 if(w===6){const b=M.boss[t+'|'+n],r=cfg.roles[b.id];H+=r.hp*hpM*b.hp;alive=Math.min(count,Math.max(0,cap-1)/Math.max(.05,place));S=alive*dps+hitDps(r,P,t,dmgM*b.dmg);}
 else{alive=Math.min(count,cap/Math.max(.05,place));S=alive*dps;}
 const pd=n*P.weapon[t-1]*P.accuracy*1.06/(P.interval/20),pe=n*(38+6*P.potions[t-1]);
 return Math.log(Math.max(1e-9,H*S)/(pd*pe));}
function gameConfig(){const M=D.model,roles={};
 for(const id in M.roles){const r=M.roles[id],i=M.types.indexOf(id);roles[id]={...r,from:i<0?99:M.from[i],freq:i<0?0:M.freq[i],place:1};}
 return{roles,g:.25,dmg:[...M.growth],size:[1,1,1,1,1],start:[2,4,6,8,10],step:[.5,1,1.5,2,2.5],legacy:true,share:[...M.shares],cap:[...M.caps]};}
// Configuration of a row as it was played: game elves, its multipliers, its horde variant.
function rowConfig(r){const c=JSON.parse(JSON.stringify(GAME));c.g=r.t>1?(r.hpM-1)/(r.t-1):.25;c.dmg[r.t-1]=r.dmgM;c.share[r.n-1]=r.share;c.cap[r.n-1]=r.cap;c.size[r.t-1]=r.size;
 const h=D.model.hordes[r.horde];if(h){for(const id in h)if(c.roles[id])c.roles[id].place=h[id];}return c;}
function fitModel(rows,profile){
 const X=rows.map(r=>[1,lnR(rowConfig(r),profile,r.t,r.w,r.n),r.w===6?1:0]),y=rows.map(r=>r.win?1:0);
 let w=[0,0,0];
 for(let it=0;it<60;it++){
  const g=[0,0,0],H=[[.01,0,0],[0,.01,0],[0,0,.01]];
  for(let i=0;i<X.length;i++){const p=sig(X[i][0]*w[0]+X[i][1]*w[1]+X[i][2]*w[2]);for(let a=0;a<3;a++){g[a]+=(y[i]-p)*X[i][a];for(let b=0;b<3;b++)H[a][b]+=p*(1-p)*X[i][a]*X[i][b];}}
  for(let a=0;a<3;a++)g[a]-=.01*w[a];
  const s=solve(H,g);w=w.map((v,i)=>v+s[i]);if(Math.hypot(...s)<1e-7)break;
 }
 let ll=0,ll0=0;const mean=y.reduce((a,b)=>a+b,0)/Math.max(1,y.length);
 for(let i=0;i<X.length;i++){const p=Math.min(1-1e-9,Math.max(1e-9,sig(X[i][0]*w[0]+X[i][1]*w[1]+X[i][2]*w[2])));ll+=y[i]?Math.log(p):Math.log(1-p);ll0+=y[i]?Math.log(Math.max(mean,1e-9)):Math.log(Math.max(1-mean,1e-9));}
 return{w,n:X.length,r2:ll0?1-ll/ll0:0,lost:y.filter(v=>!v).length};}
function solve(A,b){const M=A.map((r,i)=>[...r,b[i]]),n=b.length;
 for(let i=0;i<n;i++){let p=i;for(let k=i+1;k<n;k++)if(Math.abs(M[k][i])>Math.abs(M[p][i]))p=k;[M[i],M[p]]=[M[p],M[i]];
  for(let k=0;k<n;k++)if(k!==i){const f=M[k][i]/M[i][i];for(let j=i;j<=n;j++)M[k][j]-=f*M[i][j];}}
 return M.map((r,i)=>r[n]/r[i]);}
function predict(cfg,profile,t,n,kind){const waves=kind==='boss'?[6]:[1,2,3,4,5];
 return waves.reduce((a,w)=>a+sig(fit.w[0]+fit.w[1]*lnR(cfg,profile,t,w,n)+fit.w[2]*(w===6?1:0)),0)/waves.length;}
const fmt=v=>String(Math.round(v*100)/100).replace('.',',');
// Places of each wave (before the horde share, then for 1 to 4 players) and the elves expected, tier by tier.
function recap(cfg){
 for(let t=1;t<=5;t++){
  const mx=mix(cfg,t);let place=0;for(const id in mx)place+=mx[id]*cfg.roles[id].place;place=Math.max(.05,place);
  const d0=cfg.start[t-1],m0=cfg.step[t-1],bud=(w,part,boss)=>boss?(d0+4*m0)/2*part:(d0+(w-1)*m0)*part;
  const cell=pl=>fmt(pl)+' (≈'+Math.max(1,Math.round(pl/place))+')';
  const row=$('det'+(t-1)),open=row.style.display!=='none',s=cfg.share;
  document.querySelector('button.bascule[data-t="'+(t-1)+'"]').textContent=(open?'▾ ':'▸ ')+'1 joueur : '+fmt(bud(1,s[0]))+' à '+fmt(bud(5,s[0]))+' • 4 joueurs : '+fmt(bud(1,s[3]))+' à '+fmt(bud(5,s[3]));
  let h='';
  if(open){h='<table class="mini"><tr><th></th><th>Vague 1</th><th>Vague 2</th><th>Vague 3</th><th>Vague 4</th><th>Vague 5</th><th>Escorte du boss</th></tr>';
   for(let j=0;j<4;j++)h+='<tr><td>'+(j+1)+' joueur'+(j?'s':'')+'</td>'+[1,2,3,4,5].map(w=>'<td>'+cell(bud(w,s[j]))+'</td>').join('')+'<td>'+cell(bud(0,s[j],true))+'</td></tr>';
   h+='</table>';}
  row.firstElementChild.innerHTML=h;}}
const ROWS=[['hp','PV',1],['dmg','Dégâts',.5],['attack','Cadence',.05],['from','Dès le tier',1],['freq','Fréquence',1],['place','Place',.05]];
function buildInputs(){
 const M=D.model,G=GAME;
 const num=(id,v,step)=>'<input type="number" id="'+id+'" step="'+step+'" min="0" value="'+v+'">';
 $('degs').innerHTML='<tr><th></th>'+G.dmg.map((_,i)=>'<th>Tier '+(i+1)+'</th>').join('')+'</tr><tr><td>Dégâts ×</td>'+G.dmg.map((v,i)=>'<td>'+num('d'+i,v,.05)+'</td>').join('')+'</tr>';
 $('joueurs').innerHTML='<tr><th></th><th>Part de la horde</th><th>Lutins en même temps (places)</th></tr>'+G.share.map((v,i)=>'<tr><td>'+(i+1)+' joueur'+(i?'s':'')+'</td><td>'+num('p'+i,v,.01)+'</td><td>'+num('c'+i,G.cap[i],1)+'</td></tr>').join('');
 $('tiers').innerHTML='<tr><th></th><th>Places 1re vague</th><th>+ par vague</th><th>Vagues (places, lutins ≈)</th></tr>'+G.start.map((v,i)=>'<tr><td>Tier '+(i+1)+'</td><td>'+num('s'+i,v,.25)+'</td><td>'+num('m'+i,G.step[i],.05)+'</td><td style="text-align:left"><button class="bascule" data-t="'+i+'"></button></td></tr><tr id="det'+i+'" style="display:none"><td colspan="4"></td></tr>').join('');
 document.querySelectorAll('button.bascule').forEach(b=>b.onclick=()=>{const r=$('det'+b.dataset.t);r.style.display=r.style.display==='none'?'':'none';draw();});
 $('dev-tout').onclick=()=>{for(let i=0;i<5;i++)$('det'+i).style.display='';draw();};
 $('dev-rien').onclick=()=>{for(let i=0;i<5;i++)$('det'+i).style.display='none';draw();};
 const order=[...M.types,...Object.keys(M.roles).filter(id=>!M.types.includes(id))];
 $('roles').innerHTML=order.map(id=>{const r=G.roles[id],boss=r.boss;
  const cell=(k,v,step)=>'<td><input type="number" data-role="'+id+'" data-key="'+k+'" step="'+step+'" min="0" value="'+v+'"'+(boss&&['from','freq','place'].includes(k)?' disabled':'')+'></td>';
  return '<tr><td>'+M.labels[id]+(boss?' (boss)':'')+'</td>'+cell('hp',r.hp,1)+cell('dmg',r.dmg,.5)+cell('attack',(r.attack/20).toFixed(2),.05)
   +cell('from',boss?'—':r.from,1)+cell('freq',boss?'—':r.freq,1)+cell('place',boss?'1':r.place,.05)+'<td id="share-'+id+'">—</td></tr>';}).join('');
 document.querySelectorAll('input').forEach(e=>e.addEventListener('input',draw));
}
function readConfig(){const c=JSON.parse(JSON.stringify(GAME));
 c.g=+$('g').value;c.dmg=c.dmg.map((_,i)=>+$('d'+i).value);c.share=c.share.map((_,i)=>+$('p'+i).value);c.cap=c.cap.map((_,i)=>+$('c'+i).value);c.start=c.start.map((_,i)=>+$('s'+i).value);c.step=c.step.map((_,i)=>+$('m'+i).value);c.legacy=false;
 document.querySelectorAll('input[data-role]').forEach(e=>{if(e.disabled)return;const r=c.roles[e.dataset.role],k=e.dataset.key,v=+e.value;
  if(!isFinite(v))return;r[k]=k==='attack'?Math.max(1,v*20):v;
  const base=GAME.roles[e.dataset.role][k],now=k==='attack'?v*20:v;e.classList.toggle('changed',Math.abs(now-base)>1e-6);});
 return c;}
function draw(){
 const profile=$('profile').value,kind=$('kind').value,cfg=readConfig(),rows=selected();
 const mark=(id,base)=>$(id).classList.toggle('changed',Math.abs(+$(id).value-base)>1e-6);
 mark('g',.25);GAME.dmg.forEach((v,i)=>mark('d'+i,v));GAME.share.forEach((v,i)=>mark('p'+i,v));GAME.cap.forEach((v,i)=>mark('c'+i,v));GAME.start.forEach((v,i)=>mark('s'+i,v));GAME.step.forEach((v,i)=>mark('m'+i,v));
 recap(cfg);
 const m5=mix(cfg,5);for(const id in cfg.roles){const e=$('share-'+id);if(e)e.textContent=cfg.roles[id].boss?'—':pct(m5[id]||0);}
 fit=fitModel(rows,profile);
 const st=stats(rows,kind),showSim=profile==='standard';
 $('legend').innerHTML=TEAMS.map(n=>'<span><span style="color:'+COLOR[n]+'"><i class="dot"></i></span>'+NAME[n]+'</span>').join('')
  +'<span><i style="border-color:var(--text-secondary)"></i>prévision</span><span><i class="dash" style="border-color:#5b6677"></i>prévision du jeu actuel</span>'
  +(showSim?'<span><i class="dash" style="border-color:var(--text-secondary);opacity:.5"></i>simulation</span>':'')+(REAL.length?'<span>○ combats réels du serveur ('+REAL.length+')</span>':'');
 const svg=$('win'),{x,y}=axes(svg,760,360,52,28,1,pct);
 if(showSim)simLines(svg,x,y,kind);
 TEAMS.forEach(n=>{
  svg.append(path([1,2,3,4,5].map(t=>[x(t),y(predict(GAME,profile,t,n,kind))]),{stroke:'#5b6677','stroke-width':1.5,'stroke-dasharray':'2 3'}));
  const line=[1,2,3,4,5].map(t=>[x(t),y(predict(cfg,profile,t,n,kind))]);
  svg.append(path(line,{stroke:COLOR[n],'stroke-width':2}));endLabel(svg,line[4],n);});
 points(svg,x,y,st,kind,(t,n)=>'<br>Prévision : '+pct(predict(cfg,profile,t,n,kind))+'<br>Jeu actuel : '+pct(predict(GAME,profile,t,n,kind)),4);
 realPoints(svg,x,y,kind);
 const [a,b,c]=fit.w;
 $('fit').innerHTML='Calé sur '+fit.n+' combats, dont '+fit.lost+' perdus. Victoire = 1 / (1 + e<sup>−('+a.toFixed(2)+' '+(b<0?'−':'+')+' '+Math.abs(b).toFixed(2)+' ln R '+(c<0?'−':'+')+' '+Math.abs(c).toFixed(2)+' boss)</sup>). '
  +'R est le rapport de force d’une vague : PV de tous ses lutins × dégâts par seconde des lutins présents en même temps (au plus le plafond, compté en places), divisé par dégâts par seconde × résistance des joueurs. Chaque coup passe par la formule d’armure de Minecraft : un gros coup perce mieux l’armure. '
  +'Le modèle explique '+Math.round(fit.r2*100)+' % de l’incertitude des résultats (pseudo-R² de McFadden). '+(fit.lost<20?'<b>Peu de combats perdus dans la sélection : prévision fragile.</b> ':'')
  +'Plus les réglages s’éloignent de ce qui a été joué, moins la prévision est sûre.';
 $('export').innerHTML=exportText(cfg);
 $('count').textContent=rows.length+' combats pour le calage';
 save();
}
// The settings stay in this browser (localStorage): the raw value of every input, keyed by its id or role and column.
const KEY='lutins-prevision-v1';
function inputKey(e){return e.dataset.role?e.dataset.role+'.'+e.dataset.key:e.id;}
function save(){const v={};document.querySelectorAll('main input:not(.val)').forEach(e=>{if(!e.disabled)v[inputKey(e)]=e.value;if(e.type==='range'){v['>'+e.id]=e.min+'|'+e.max;}});
 for(const id of ['config','profile','kind'])v['@'+id]=$(id).value;
 try{localStorage.setItem(KEY,JSON.stringify(v));}catch(err){$('saved').textContent='Ce navigateur refuse de garder les réglages : copie-les avant de fermer la page.';}}
function restore(){let v;try{v=JSON.parse(localStorage.getItem(KEY)||'null');}catch(err){v=null;}if(!v)return;
 document.querySelectorAll('main input:not(.val)').forEach(e=>{const k=inputKey(e);if(e.type==='range'&&v['>'+e.id]){const [a,b]=v['>'+e.id].split('|');e.min=a;e.max=b;}if(!e.disabled&&k in v)e.value=v[k];});
 for(let i=0;i<5;i++)if(('w'+i) in v&&!(('s'+i) in v)){const f=+v['w'+i]||1;$('s'+i).value=+(2*(i+1)*f).toFixed(3);$('m'+i).value=+((i+1)/2*f).toFixed(3);}
 for(const id of ['config','profile','kind'])if(v['@'+id]&&[...$(id).options].some(o=>o.value===v['@'+id]))$(id).value=v['@'+id];}
function summary(){
 const cfg=readConfig(),profile=$('profile').value,kind=$('kind').value,M=D.model,out=[];
 const f=v=>(+v.toFixed(2)).toString();
 out.push('Réglages de l’onglet Prévision ('+new Date().toLocaleString('fr-FR')+')');
 out.push('Calage : '+$('config').selectedOptions[0].text+' • profil '+profile+' • '+$('kind').selectedOptions[0].text);
 out.push('Hausse des PV par tier : +'+Math.round(cfg.g*100)+' % (jeu : +25 %)');
 out.push('Dégâts par tier : '+cfg.dmg.map(f).join(' / ')+' (jeu : '+GAME.dmg.map(f).join(' / ')+')');
 out.push('Part de horde 1/2/3/4 joueurs : '+cfg.share.map(f).join(' / ')+' (jeu : '+GAME.share.map(f).join(' / ')+')');
 out.push('Places de la 1re vague par tier : '+cfg.start.map(f).join(' / ')+' (jeu : '+GAME.start.map(f).join(' / ')+')');
 out.push('Places en plus par vague : '+cfg.step.map(f).join(' / ')+' (jeu : '+GAME.step.map(f).join(' / ')+')');
 out.push('Plafond 1/2/3/4 joueurs : '+cfg.cap.join(' / ')+' (jeu : '+GAME.cap.join(' / ')+')');
 const names={hp:'PV',dmg:'dégâts',attack:'cadence (s)',from:'dès le tier',freq:'fréquence',place:'place'};
 const changes=[];
 for(const id in cfg.roles){const r=cfg.roles[id],g=GAME.roles[id],parts=[];
  for(const k in names){if(r.boss&&['from','freq','place'].includes(k))continue;
   const a=k==='attack'?g[k]/20:g[k],b=k==='attack'?r[k]/20:r[k];if(Math.abs(a-b)>1e-6)parts.push(names[k]+' '+f(a)+' → '+f(b));}
  if(parts.length)changes.push('- '+M.labels[id]+' : '+parts.join(', '));}
 out.push(changes.length?'Lutins modifiés :':'Lutins : aucun changement');out.push(...changes);
 out.push('Prévision T1→T5 (jeu actuel entre parenthèses) :');
 for(const n of TEAMS)out.push('- '+NAME[n]+' : '+[1,2,3,4,5].map(t=>Math.round(100*predict(cfg,profile,t,n,kind))+' ('+Math.round(100*predict(GAME,profile,t,n,kind))+')').join(' / '));
 return out.join('\\n');}
function exportText(cfg){
 const lines=[],code=[];
 for(const id in cfg.roles){const r=cfg.roles[id],g=GAME.roles[id];const parts=[];
  if(Math.abs(r.hp-g.hp)>1e-6)parts.push('    pv: '+r.hp);if(Math.abs(r.dmg-g.dmg)>1e-6)parts.push('    degats: '+r.dmg);
  if(parts.length)lines.push('  '+id+':\\n'+parts.join('\\n'));
  if(Math.abs(r.attack-g.attack)>1e-6)code.push('cadence de '+D.model.labels[id]);
  if(!r.boss&&(r.from!==g.from||r.freq!==g.freq))code.push('apparition de '+D.model.labels[id]);
  if(!r.boss&&Math.abs(r.place-g.place)>1e-6)code.push('place de '+D.model.labels[id]);}
 const same=(a,b)=>a.every((v,i)=>Math.abs(v-b[i])<1e-6);
 let bench='';
 if(Math.abs(cfg.g-.25)>1e-6)bench+=' pv=+'+Math.round(cfg.g*100)+'%';
 if(!same(cfg.dmg,GAME.dmg))bench+=' degats='+cfg.dmg.map(v=>+v.toFixed(2)).join(',');
 if(!same(cfg.share,GAME.share))bench+=' part='+cfg.share.map(v=>+v.toFixed(2)).join(',');
 if(!same(cfg.start,GAME.start))bench+=' depart='+cfg.start.map(v=>+v.toFixed(2)).join(',');
 if(!same(cfg.step,GAME.step))bench+=' montee='+cfg.step.map(v=>+v.toFixed(3)).join(',');
 if(!same(cfg.cap,GAME.cap))bench+=' plafond='+cfg.cap.map(v=>Math.round(v)).join(',');
 let html='';
 if(!lines.length&&!bench&&!code.length)return 'Aucun réglage modifié.';
 if(lines.length)html+='PV et dégâts des lutins, dans <code>plugins/Lutins/config.yml</code> du serveur de test (rechargé au redémarrage) :<pre>lutins:\\n'+lines.join('\\n')+'</pre>';
 if(bench)html+='Hausse par tier et parts de horde, sur le banc :<pre>/lutins banc lancer standard j=1,2,4 t=1-5 v=1-5 r=3'+bench+'</pre>';
 if(code.length)html+='Pas encore réglable sur le banc, demande-le-moi : '+[...new Set(code)].join(', ')+'.';
 return html;}
// Remplit les cases avec les réglages en vigueur sur le serveur (config.yml des lutins).
async function serverConfig(){try{const r=await fetch('/banc/reglages.json');return r.ok?await r.json():null;}catch(err){return null;}}
function applyServer(S){
 const set=(id,v)=>{const e=$(id);if(e&&v!==undefined&&v!==null)e.value=+(+v).toFixed(4);};
 set('g',S['pv-par-tier']);set('ri',S['intervalle']);set('dm',S['duree-max']);
 (S['degats-par-tier']||[]).forEach((v,i)=>set('d'+i,v));(S['vagues-depart']||[]).forEach((v,i)=>set('s'+i,v));(S['vagues-montee']||[]).forEach((v,i)=>set('m'+i,v));
 (S['part-horde']||[]).forEach((v,i)=>set('p'+i,v));(S['plafond']||[]).forEach((v,i)=>set('c'+i,v));
 const map={pv:'hp',degats:'dmg',cadence:'attack',apparition:'from',frequence:'freq',place:'place'};
 for(const id in S.types||{})for(const k in map){const e=document.querySelector('input[data-role="'+id+'"][data-key="'+map[k]+'"]');
  if(e&&!e.disabled&&S.types[id][k]!==undefined)e.value=+(+S.types[id][k]).toFixed(4);}
 draw();}
// Combats réels du serveur choisi (fichier combats.csv), tirés de la page d'administration.
let REAL=[];
async function loadReal(){REAL=[];
 if(ADMIN){try{const r=await fetch(CIBLE==='autre'?'/combats.csv?cible=autre':'/combats.csv',{cache:'no-store'});
  if(r.ok){const L=(await r.text()).split(String.fromCharCode(10)),H=L[0].split(';'),ix=k=>H.indexOf(k);
   if(ix('joueurs')>=0&&ix('resultat')>=0)REAL=L.slice(1).filter(l=>l.indexOf(';')>0).map(l=>{const c=l.split(';');return{n:+c[ix('joueurs')],t:+c[ix('tier')],w:+c[ix('vague')],win:c[ix('resultat')]==='victoire',s:0,dmg:0,dead:0};});}}catch(e){}}
 draw();}
function realPoints(svg,x,y,kind){const st=stats(REAL,kind);
 TEAMS.forEach((n,ti)=>{for(let t=1;t<=5;t++){const o=st[t+'|'+n];if(!o)continue;const cx=x(t)+(ti-1)*7,cy=y(o.k/o.n);
  svg.append(svgEl('circle',{cx,cy,r:8,fill:'none',stroke:COLOR[n],'stroke-width':2.5}));
  const hit=svgEl('circle',{cx,cy,r:11,fill:'transparent'});svg.append(hit);
  hover(hit,'<b>Combats réels • Tier '+t+' • '+NAME[n]+'</b><br>'+o.k+' victoires sur '+o.n+' combats ('+pct(o.k/o.n)+')<br>Joués avec les réglages du serveur à ce moment-là.');}});}
// Page ouverte depuis une page d'administration : choix du serveur, récupérer, diffuser, profils.
let ADMIN=null,CIBLE='ici',JETON='',PROFIL_CHARGE='';
const msgB=t=>{$('msgbarre').textContent=t;};
async function post(o){o.jeton=JETON;try{const r=await fetch('/action',{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded'},body:new URLSearchParams(o)});return await r.json();}catch(e){return {ok:false,erreur:'Réponse illisible du serveur.'};}}
function profilMap(){const cfg=readConfig(),f=v=>String(+(+v).toFixed(2)),m={};
 m['reglages.pv-par-tier']=f(cfg.g);m['intervalle']=String(Math.round(+$('ri').value||120));m['duree-max']=String(Math.round(+$('dm').value||90));m['reglages.degats-par-tier']=cfg.dmg.map(f).join(',');m['reglages.vagues-depart']=cfg.start.map(f).join(',');
 m['reglages.vagues-montee']=cfg.step.map(v=>String(+(+v).toFixed(3))).join(',');m['reglages.part-horde']=cfg.share.map(f).join(',');m['reglages.plafond']=cfg.cap.map(v=>String(Math.round(v))).join(',');
 for(const id in cfg.roles){const r=cfg.roles[id];m['lutins.'+id+'.pv']=f(r.hp);m['lutins.'+id+'.degats']=f(r.dmg);m['lutins.'+id+'.cadence']=f(r.attack/20);
  if(!r.boss){m['lutins.'+id+'.apparition']=String(Math.round(r.from));m['lutins.'+id+'.frequence']=String(Math.round(r.freq));m['lutins.'+id+'.place']=f(r.place);}}
 return m;}
function mapToS(m){const S={types:{}},L=k=>m[k]===undefined?undefined:m[k].split(',').map(Number);
 if(m['reglages.pv-par-tier']!==undefined)S['pv-par-tier']=+m['reglages.pv-par-tier'];
 if(m['intervalle']!==undefined)S['intervalle']=+m['intervalle'];if(m['duree-max']!==undefined)S['duree-max']=+m['duree-max'];
 for(const k of ['degats-par-tier','vagues-depart','vagues-montee','part-horde','plafond']){const v=L('reglages.'+k);if(v)S[k]=v;}
 for(const k in m){const g=k.split('.');if(g.length===3&&g[0]==='lutins')(S.types[g[1]]=S.types[g[1]]||{})[g[2]]=+m[k];}
 return S;}
const cibleNow=()=>ADMIN.find(t=>t.id===CIBLE);
function majConnex(){$('connex').style.display=cibleNow().connecte?'none':'';$('recup').disabled=$('diffuse').disabled=!cibleNow().connecte;}
async function listeProfils(){let n=[];try{n=(await (await fetch('/reglages.json')).json()).profils||[];}catch(e){}
 const sel=$('prof'),old=sel.value;sel.innerHTML='';for(const name of n){const o=document.createElement('option');o.value=o.textContent=name;sel.appendChild(o);}
 if(n.includes(old))sel.value=old;}
async function recup(){const r=await post({action:'cible-lire',cible:CIBLE});
 if(!r.ok){msgB(r.erreur||'Lecture impossible.');majConnex();return;}
 if(!r.donnees.lutins){msgB('Ce serveur n’a pas encore le plugin des lutins prêt.');return;}
 applyServer(r.donnees.lutins);PROFIL_CHARGE='';msgB('Réglages de « '+cibleNow().nom+' » chargés dans la page.');}
async function adminInit(){
 let c;try{const r=await fetch('/cibles.json');if(!r.ok)return;c=await r.json();}catch(e){return;}
 if(!c||!c.cibles||!c.cibles.length)return;
 ADMIN=c.cibles;const bar=$('barre'),first=document.querySelector('section');first.parentNode.insertBefore(bar,first);bar.style.cssText='position:sticky;top:0;z-index:5;background:var(--surface-1);border:1px solid var(--line);border-radius:8px;padding:10px 14px';$('serveur').style.display='none';
 const sel=$('cible');for(const t of ADMIN){const o=document.createElement('option');o.value=t.id;o.textContent=t.nom;sel.appendChild(o);}
 try{JETON=(await (await fetch('/etat.json')).json()).jeton;}catch(e){}
 await listeProfils();majConnex();loadReal();
 document.addEventListener('input',()=>{PROFIL_CHARGE='';});
 sel.onchange=()=>{CIBLE=sel.value;majConnex();loadReal();msgB('Serveur « '+cibleNow().nom+' » choisi. Tes valeurs n’ont pas changé.');};
 $('seco').onclick=async()=>{const r=await post({action:'cible-connecter',cible:CIBLE,texte:$('mdp').value});$('mdp').value='';
  if(!r.ok){msgB(r.erreur||'Connexion impossible.');return;}cibleNow().connecte=true;majConnex();loadReal();msgB('Connecté à « '+cibleNow().nom+' ». Tes valeurs n’ont pas changé : clique sur « Récupérer » pour charger les siennes.');};
 $('recup').onclick=recup;
 $('diffuse').onclick=async()=>{if(!confirm('Envoyer les réglages de la page au serveur « '+cibleNow().nom+' » ? Ils comptent dès la vague suivante.'))return;
  const o={action:'cible-diffuser',cible:CIBLE},m=profilMap();for(const k in m)o['r:'+k]=m[k];o['r:profil-actif']=PROFIL_CHARGE;
  const r=await post(o);msgB(r.ok?'Réglages diffusés sur « '+cibleNow().nom+' »'+(PROFIL_CHARGE?' (profil « '+PROFIL_CHARGE+' »)':' (sans profil : valeurs modifiées à la main)')+'. Ils comptent dès la vague suivante.':(r.erreur||'Diffusion refusée.'));if(!r.ok)majConnex();};
 $('pcharge').onclick=async()=>{const n=$('prof').value;if(!n){msgB('Aucun profil enregistré.');return;}
  const r=await post({action:'profil-lire',cible:n});if(!r.ok){msgB(r.erreur||'Profil illisible.');return;}
  applyServer(mapToS(r.valeurs));PROFIL_CHARGE=n;msgB('Profil « '+n+' » chargé dans la page. Il n’est pas encore sur un serveur : clique sur « Diffuser ».');};
 $('psauve').onclick=async()=>{const n=prompt('Nom du profil (40 caractères au plus, sans point-virgule)',$('prof').value||'Profil 1');if(!n||!n.trim())return;
  const o={action:'profil-enregistrer',cible:n.trim()},m=profilMap();for(const k in m)o['r:'+k]=m[k];
  const r=await post(o);if(r.ok){PROFIL_CHARGE=n.trim();await listeProfils();$('prof').value=n.trim();msgB('Profil « '+n.trim()+' » enregistré.');}else msgB(r.erreur||'Enregistrement refusé.');};
 $('psuppr').onclick=async()=>{const n=$('prof').value;if(!n||!confirm('Supprimer le profil « '+n+' » ?'))return;
  const r=await post({action:'profil-supprimer',cible:n});await listeProfils();msgB(r.ok?'Profil « '+n+' » supprimé.':(r.erreur||'Suppression refusée.'));};
}
load().then(()=>{GAME=gameConfig();buildInputs();restore();
 serverConfig().then(S=>{if(S){applyServer(S);$('saved').textContent='Réglages du serveur chargés à l’ouverture de la page. Tes essais restent ici jusqu’au rechargement.';}});
 $('serveur').onclick=async()=>{const S=await serverConfig();if(!S){$('saved').textContent='Réglages du serveur indisponibles.';return;}
  if(!confirm('Remplacer les réglages affichés par ceux du serveur ?'))return;applyServer(S);$('saved').textContent='Réglages du serveur repris.';};
 for(const id of ['config','profile','kind'])$(id).addEventListener('input',draw);
 $('copy').onclick=async()=>{const text=summary(),box=$('summary');box.textContent=text;box.style.display='block';
  try{await navigator.clipboard.writeText(text);$('saved').textContent='Réglages copiés : colle-les dans ton message à Claude.';}
  catch(err){$('saved').textContent='Copie automatique impossible : sélectionne le texte ci-dessous et copie-le.';}};
 $('reset').onclick=()=>{$('g').value=.25;GAME.dmg.forEach((v,i)=>$('d'+i).value=v);GAME.share.forEach((v,i)=>$('p'+i).value=v);GAME.cap.forEach((v,i)=>$('c'+i).value=v);GAME.start.forEach((v,i)=>$('s'+i).value=v);GAME.step.forEach((v,i)=>$('m'+i).value=v);
  document.querySelectorAll('input[data-role]').forEach(e=>{if(e.disabled)return;const r=GAME.roles[e.dataset.role],k=e.dataset.key;e.value=k==='attack'?(r.attack/20).toFixed(2):r[k];});draw();};
 draw();adminInit();});
</script></body></html>
""";
}
