import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
const root=path.dirname(fileURLToPath(import.meta.url));
const seed=0x1a5e2026, runs=192, step=.1, limit=90;
const clamp=(v,a,b)=>Math.max(a,Math.min(b,v));
const rngFrom=n=>()=>{n|=0;n=n+0x6D2B79F5|0;let t=Math.imul(n^n>>>15,1|n);t=t+Math.imul(t^t>>>7,61|t)^t;return ((t^t>>>14)>>>0)/4294967296};
const round=(n,d=2)=>Number(n.toFixed(d));
const roles=[
 // id, label, unlock, weight, current base HP, damage, movement attribute, attack cooldown, mode
 ['coureur','Coureur',1,30,12,3,.345,.7,'melee'],
 ['traqueur','Traqueur',1,40,24,4,.265,1,'melee'],
 ['colosse','Colosse',2,15,44,7,.215,1.6,'melee'],
 ['glace','Lutin de glace',2,12,18,2,.25,3,'ice'],
 ['artificier','Artificier',3,10,16,4,.25,3.5,'gift'],
 ['voleur','Assassin',3,8,12,7,.37,1.35,'melee'],
 ['demolisseur','Démolisseur',4,8,40,6,.22,1,'melee'],
 ['bonhomme','Bonhomme de neige',4,8,30,3,.25,1,'snow'],
 ['chef','Chef des lutins',1,0,120,8,.23,1.5,'melee'],
 ['perenoel','Père Noël corrompu',5,0,300,12,.24,1,'santa']
].map(([id,label,unlock,weight,hp,damage,speed,cooldown,mode])=>({id,label,unlock,weight,hp,damage,speed,cooldown,mode,armor:['ice','gift','snow'].includes(mode)?0:2}));
// Candidate is an explicit hypothesis, not a change to the plugin.
// Potion impact and explosion damage are currently independent of the admin damage setting.
// candidate damage for ice/gift makes it a tunable damage budget if approved.
const proposal={
 coureur:[12,2,.35,.8],traqueur:[24,4.5,.27,1],colosse:[48,8,.21,1.6],
 glace:[18,2,.25,3],artificier:[18,11,.24,3.5],voleur:[12,8,.37,1.35],
 demolisseur:[42,7,.22,1.4],bonhomme:[30,4,.22,1],
 chef:[135,11,.25,1.5],perenoel:[300,12,.25,1]
};
const candidate=roles.map(r=>{let [hp,damage,speed,cooldown]=proposal[r.id];return {...r,hp,damage,speed,cooldown}});
const byId=(set,id)=>set.find(r=>r.id===id);
const profiles=[
 {name:'débutant',armor:[4,8,11,15,15],tough:0,weapon:[5,5,6,7,8],protection:[0,0,.08,.16,.24],potions:[0,0,0,1,1],interval:1.15,accuracy:.73,skill:.65,heal:.20,shield:.12},
 {name:'standard',armor:[7,15,15,20,20],tough:[0,0,0,2,2],weapon:[5,6,7,8.5,10],protection:[0,.08,.16,.28,.40],potions:[0,0,1,1,2],interval:.85,accuracy:.86,skill:1,heal:.42,shield:.42},
 {name:'expérimenté',armor:[11,15,20,20,20],tough:[0,0,2,2,3],weapon:[6,7,8.5,10,11],protection:[0,.16,.28,.40,.55],potions:[0,1,1,2,2],interval:.72,accuracy:.94,skill:1.2,heal:.65,shield:.62}
];
const terrains=[{name:'dégagé',cover:.95,retreat:1},{name:'encombré',cover:.68,retreat:.72}];
const mult=t=>1+.25*(t-1);
const tierAt=(value,t)=>Array.isArray(value)?value[t-1]:value;
// Vanilla-like armor mitigation approximation, excluding enchantments, shields and special damage bypasses.
function armorDamage(raw,armor,tough=0){
  return raw*(1-clamp(Math.max(armor/5,armor-raw/(2+tough/4)),0,20)/25);
}
function choice(set,t,random){
 const pool=set.filter(r=>r.weight&&r.unlock<=t);let roll=random()*pool.reduce((a,r)=>a+r.weight,0);
 return pool.find(r=>(roll-=r.weight)<0)??pool.at(-1);
}
function waveSize(t,w){const n=Math.round(2*t+((w===6?5:w)-1)*t/2);return w===6?Math.max(1,Math.floor(n/2)):n}
function waveRoles(set,t,w,random,team=4,adaptive=false,staged=false){
 const count=adaptive?Math.max(1,Math.round(waveSize(t,w)*({1:.28,2:.50,4:.80}[team]))):waveSize(t,w);
 const result=Array.from({length:count},()=>choice(set,t,random));
 if(w===6){
   const boss=byId(set,t===5?'perenoel':'chef');
   const adjusted=adaptive?{...boss,hp:boss.hp*(staged?(t===5?({1:.16,2:.32,4:.60}[team]):t===3?({1:.24,2:.45,4:.85}[team]):({1:.30,2:.50,4:.85}[team])):({1:.34,2:.60,4:1}[team])),damage:boss.damage*(staged?(t===5?({1:.40,2:.55,4:.73}[team]):t===3?({1:.50,2:.65,4:.90}[team]):({1:.65,2:.75,4:.90}[team])):({1:.75,2:.90,4:1}[team]))}:boss;
   if(staged)result.unshift(adjusted);else result.push(adjusted);
 }
 return result;
}
function makeMob(r,t,random,duel=false){
 return {r,hp:r.hp*mult(t),dist:Array.from({length:4},()=>duel?6+random()*3:14+random()*12),
  next:.2+random()*.8,cast:3,summon:15,hidden:r.id==='voleur',dead:false};
}
function skillHit(p,m,terrain,random,near,style,time){
 const r=m.r;
 const obstruction=(m.dist[p.index]>3?terrain.cover:1);
 return random()<clamp(p.profile.accuracy*obstruction*(p.slow>time?.90:1)*(near>2?.9:1)*(style==='bow'?.83:1),.1,.99);
}
function priority(m,p){
 if(m.hidden)return -1;
 const role=m.r;
 let score={glace:9,artificier:8,bonhomme:6,voleur:9,coureur:5,traqueur:4,colosse:3,demolisseur:5,chef:2,perenoel:9}[role.id];
 return score+(m.dist[p.index]<2.8?5:0)-m.dist[p.index]*.2;
}
function runBattle(set,initial,t,profile,team,terrain,style,random,{dummy=false,duel=false,duration=limit,staged=false}={}){
 const cap=staged?({1:2,2:3,4:6}[team]):Infinity;
 const pending=initial.slice(cap);
 const mobs=initial.slice(0,cap).map(r=>makeMob(r,t,random,duel));
 let nextGroup=0;
 const players=Array.from({length:team},(_,i)=>({index:i,hp:20,profile,slow:0,poison:0,poisonNext:0,knock:0,next:0,ifr:0,healBudget:18,healDelay:0,potions:tierAt(profile.potions,t),nextPotion:0,retreatUntil:0,retreatReady:0,received:0,hits:0,dead:false}));
 let time=0,totalDamage=0,kills=0,summoned=0,mobHits=0,playerHits=0,firstHit=null,playerDamage=0,controlTime=0;
 const tierFactor=mult(t); const current=set===roles;
 function deal(p,raw,magic=false,poison=false){
  if(p.dead)return;
  // Half-second hurt immunity for direct damage. Poison is periodic and cannot kill.
  if(!poison&&p.ifr>time)return;
  if(!dummy && !magic && style!=="bow" && random()<profile.shield*(p.retreatUntil>time?.9:1))return;
  let amount=magic?raw:armorDamage(raw,tierAt(profile.armor,t),tierAt(profile.tough,t));
  if(!poison)amount*=1-tierAt(profile.protection,t);
  if(poison&&!dummy)amount=Math.min(amount,Math.max(0,p.hp-1));
  if(amount<=0)return;
  if(!poison){p.ifr=time+.5;p.healDelay=time+3;}
  totalDamage+=amount;p.received+=amount;p.hits++;mobHits++;if(firstHit===null)firstHit=time;
  if(!dummy){p.hp=Math.max(0,p.hp-amount);if(p.hp<=0)p.dead=true;}
 }
 while(time<duration-.0001){
  const livingP=players.filter(p=>!p.dead);let livingM=mobs.filter(m=>!m.dead);
  if(!livingP.length)break;
  if(!livingM.length&&pending.length===0)break;
  if(staged&&pending.length&&livingM.length<=Math.floor(cap/2)&&time>=nextGroup){
    nextGroup=time+3;
    while(pending.length&&livingM.length<cap){const fresh=makeMob(pending.shift(),t,random);mobs.push(fresh);livingM.push(fresh);}
  }
  // Players select targets each tick. A nearby melee opponent blocks pursuit of vulnerable ranged enemies.
  const selected=new Map();
  for(const p of livingP){
   const visible=livingM.filter(m=>!m.hidden);
   let target=null,best=-Infinity;
   for(const m of visible){let v=priority(m,p);if(style==='bow')v+=m.dist[p.index]>3?1:0;if(v>best){best=v;target=m;}}
   selected.set(p.index,target);
   const close=livingM.filter(m=>m.dist[p.index]<3.2).length;
   if(!dummy && team>=1 && (close>=3||p.hp<8) && time>=p.retreatReady && random()<.45*profile.skill){
      p.retreatUntil=time+2.2;p.retreatReady=time+5;
   }
  }
  for(const p of livingP){
   if(p.slow>time)controlTime+=step;
   if(p.poison>time && time>=p.poisonNext){deal(p,1,true,true);p.poisonNext=time+1.25;}
   if(!dummy && p.hp>0 && p.hp<8 && p.potions>0 && time>=p.nextPotion){
    p.hp=Math.min(20,p.hp+6);p.potions--;p.nextPotion=time+6;p.next=Math.max(p.next,time+.5);
   }
   if(!dummy && p.hp<20&&time>=p.healDelay&&p.healBudget>0){
    const heal=Math.min(20-p.hp,p.healBudget,profile.heal*step);p.hp+=heal;p.healBudget-=heal;
   }
  }
  for(const m of livingM){
   const r=m.r,p=livingP.reduce((a,b)=>m.dist[a.index]<=m.dist[b.index]?a:b);
   const ranged=['ice','gift','snow'].includes(r.mode);
   for(const target of livingP){
    const i=target.index,d=m.dist[i],focused=selected.get(i)===m;
    const playerSpeed=(target.slow>time?3.0:5.35)*profile.skill;
    const near=livingM.filter(o=>o.dist[i]<2.8).length;
    // movement is a radial distance approximation: chase, retreat, and time spent attacking
    let pm=0;
    if(!dummy&&target.retreatUntil>time&&target.knock<=time){pm=-playerSpeed*.82;}
    else if(!dummy&&focused&&target.knock<=time){
     if(style==='bow')pm=d<6?-playerSpeed*.53:d>13?playerSpeed*.6:0;
     else pm=d>2.65?playerSpeed*.83:0;
    }
    const mobSpeed=r.speed*13.8*terrain.retreat;
    let mm=0;
    if(ranged){
      const min=r.mode==='gift'?7:5,max=r.mode==='gift'?11:9;
      if(d<min)mm=-mobSpeed*(r.mode==='gift'?.72:.82);
      else if(d>max)mm=mobSpeed*.90;
      else mm=0;
    }else if(d>1.8)mm=mobSpeed*.91;
    // other melee opponents continue closing; focused threats and knockback delay movement
    m.dist[i]=clamp(d-(mm+pm)*step,1.3,34);
   }
   if(m.dead||p.dead)continue;
   const d=m.dist[p.index];
   if(r.id==='perenoel'&&time>=m.summon){
     m.summon+=15;
     if(mobs.filter(x=>!x.dead).length<Math.min(32,cap)){
       for(let k=0;k<2&&mobs.filter(x=>!x.dead).length<cap;k++){const a=makeMob(byId(set,'coureur'),t,random,true);a.dist=m.dist.map(v=>clamp(v+random()*2,2,30));mobs.push(a);summoned++}
     }
   }
   if(r.mode==='santa'&&time>=m.cast&&d>=3&&d<24){
    m.cast=time+3;if(random()<terrain.cover*.65)deal(p,r.damage*tierFactor*.6,true);
   }
   if(time<m.next)continue;
   const inRange=ranged?d<=15:d<2.65;
   if(!inRange)continue;
   m.next=time+r.cooldown;
   let hitChance=ranged?terrain.cover*(style==='bow'?.68:.72):(.90-(style==='bow'?.15:0));
   if(dummy)hitChance=ranged?terrain.cover*.9:.98;
   if(r.id==='voleur'&&m.hidden){hitChance=.95;m.hidden=false;}
   if(random()>hitChance)continue;
   if(r.mode==='ice'){
    const roll=random();
    if(roll<.6)p.slow=time+6;
    else if(roll<.8){p.poison=time+5;p.poisonNext=time+1.25;}
    else deal(p,current?(t>=4?12:6):r.damage*tierFactor*2,true);
   }else if(r.mode==='gift'){
    // Existing explosion damage is determined by power/distance, not configured DAMAGE.
    const impact=.55+random()*.55;
    const raw=(current?(10+2*(t-1)):r.damage*tierFactor)*impact;
    deal(p,raw);
    for(const other of livingP)if(other!==p&&m.dist[other.index]<d+2.5&&random()<.45)deal(other,raw*.5);
   }else{
    deal(p,r.damage*tierFactor);
    if(['colosse','demolisseur','chef','perenoel'].includes(r.id)&&random()<.55){p.knock=time+.4;m.dist[p.index]=Math.min(34,m.dist[p.index]+(r.id==='chef'?1.5:.9))}
    if(r.id==='chef')for(const other of livingP)if(other!==p&&m.dist[other.index]<3.2)deal(other,r.damage*tierFactor*.5);
   }
  }
  if(!dummy)for(const p of livingP){
   if(p.dead||time<p.next||p.knock>time||p.retreatUntil>time)continue;
   const target=selected.get(p.index);
   if(!target||target.dead)continue;
   const range=style==='bow'?16:3;
   if(target.dist[p.index]>range)continue;
   p.next=time+profile.interval*(style==='bow'?1.25:1);
   const close=livingM.filter(m=>m.dist[p.index]<2.8).length;
   if(!skillHit(p,target,terrain,random,close,style,time))continue;
   let raw=tierAt(profile.weapon,t)*(style==='bow'?.95:1)*(random()<.12?1.5:1);
   const damage=armorDamage(raw,target.r.armor);
   target.hp-=damage;playerHits++;playerDamage+=damage;
   if(target.hp<=0){target.dead=true;kills++}
  }
  time+=step;
 }
 return {win:pending.length===0&&mobs.every(m=>m.dead),wipe:players.every(p=>p.dead),time:Math.min(duration,time),damage:totalDamage,firstHit:firstHit??duration,mobHits,playerHits,playerDamage,kills,summoned,controlTime,dead:players.filter(p=>p.dead).length};
}
function avg(list,key){return list.reduce((s,v)=>s+v[key],0)/list.length}
function summ(list){
 const time=avg(list,'time');
 return {n:list.length,win:round(100*list.filter(x=>x.win).length/list.length,1),wipe:round(100*list.filter(x=>x.wipe).length/list.length,1),
 time:round(time,1),killTime:list.some(x=>x.win)?round(avg(list.filter(x=>x.win),'time'),1):null,damage:round(avg(list,'damage')),dps:round(avg(list,'damage')/Math.max(.1,time)),
 firstHit:round(avg(list,'firstHit'),1),hits:round(avg(list,'playerHits'),1),kills:round(avg(list,'kills'),1),
 control:round(avg(list,'controlTime'),1),summoned:round(avg(list,'summoned'),1),dead:round(avg(list,'dead'),2)};
}
function evaluate(set,kind,adaptive=false,staged=false){
 const duel=[],horde=[];
 if(!adaptive)for(let t=1;t<=5;t++)for(let ri=0;ri<set.length;ri++){
  const r=set[ri];
  const dummy=Array.from({length:runs},(_,n)=>runBattle(set,[r],t,profiles[1],1,terrains[0],'melee',rngFrom(seed+t*100000+ri*1000+n),{dummy:true,duel:true,duration:30}));
  const fights=Array.from({length:runs},(_,n)=>runBattle(set,[r],t,profiles[n%3],1,terrains[Math.floor(n/3)%2],Math.floor(n/6)%4===0?'bow':'melee',rngFrom(seed+t*100000+ri*1000+n+4000000),{duel:true}));
  // resistance metric: damage from a standardized unenchanted 6 PV hit against native armor, no movement.
  const standardDamage=armorDamage(6,r.armor);
  duel.push({kind,tier:t,id:r.id,role:r.label,available:r.weight?r.unlock<=t:r.id==='chef'?t<5:t===5,health:round(r.hp*mult(t)),baseDamage:r.damage,scaledDamage:round(r.damage*mult(t)),movement:r.speed,period:r.cooldown,
     hitsToKill:Math.ceil(r.hp*mult(t)/standardDamage),dummy:summ(dummy),combat:summ(fights),byProfile:Object.fromEntries(profiles.map((p,i)=>[p.name,summ(fights.filter((_,n)=>n%3===i))]))});
 }
 for(let t=1;t<=5;t++)for(let w=1;w<=6;w++)for(const team of [1,2,4]){
   const outcomes=Array.from({length:runs},(_,n)=>{
     const random=rngFrom(seed+t*100000+w*10000+team*1000+n);
     const initial=waveRoles(set,t,w,random,team,adaptive,staged);
     return runBattle(set,initial,t,profiles[n%3],team,terrains[Math.floor(n/3)%2],Math.floor(n/6)%4===0?'bow':'melee',random,{staged});
   });
   horde.push({kind,tier:t,wave:w,team,size:(adaptive?Math.max(1,Math.round(waveSize(t,w)*({1:.28,2:.50,4:.80}[team]))):waveSize(t,w))+(w===6?1:0),...summ(outcomes),byProfile:Object.fromEntries(profiles.map((p,i)=>[p.name,summ(outcomes.filter((_,n)=>n%3===i))]))});
 }
 return {duel,horde};
}
const mode=process.argv[2]??'all';
let result={seed,runs,step,limit,roles,candidate,profiles,terrains};
if(mode==='baseline'||mode==='all')result.baseline=evaluate(roles,'baseline');
if(mode==='candidate'||mode==='all')result.proposed=evaluate(candidate,'proposed');
if(mode==='adaptive'||mode==='all')result.adaptive=evaluate(candidate,'adaptive',true);
if(mode==='staged'||mode==='all')result.staged=evaluate(candidate,'staged',true,true);
fs.writeFileSync(path.join(root,mode+'.json'),JSON.stringify(result,null,2));
console.log(mode,'finished',result.baseline?.duel.length??0,result.proposed?.horde.length??0);
