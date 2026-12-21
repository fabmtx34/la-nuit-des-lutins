import fs from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
const folder=path.dirname(fileURLToPath(import.meta.url));
const a=JSON.parse(fs.readFileSync(path.join(folder,'all.json'),'utf8'));
const fmt=(n,d=2)=>n==null?'—':Number(n.toFixed(d)).toLocaleString('fr-FR',{maximumFractionDigits:d});
const csv=(name,rows)=>{
 const cols=Object.keys(rows[0]);
 const cell=v=>'"'+String(v??'').replaceAll('"','""').replace(/^(\d+)\.(\d+)$/,'$1,$2')+'"';
 fs.writeFileSync(path.join(folder,name),'\ufeff'+cols.map(cell).join(';')+'\r\n'+rows.map(r=>cols.map(k=>cell(r[k])).join(';')).join('\r\n'));
};
const duelRows=[];
for(const mode of ['baseline','proposed'])for(const x of a[mode].duel)duelRows.push({
 scenario:mode,tier:x.tier,lutin:x.role,deverrouille:x.available,pv:x.health,degats_base:x.baseDamage,degats_tier:x.scaledDamage,vitesse:x.movement,intervalle_s:x.period,
 coups_pour_tuer_arme_6pv:x.hitsToKill,dps_cible_30s:x.dummy.dps,temps_victoire_s:x.combat.killTime,victoires_pct:x.combat.win,degats_joueur:x.combat.damage,
 victoire_debutant_pct:x.byProfile['débutant'].win,victoire_standard_pct:x.byProfile.standard.win,victoire_experimente_pct:x.byProfile['expérimenté'].win});
csv('duels.csv',duelRows);
const waves=[];
for(const mode of ['baseline','proposed','adaptive','staged'])for(const x of a[mode].horde)waves.push({
 scenario:mode,tier:x.tier,vague:x.wave,joueurs:x.team,effectif_initial_et_reserve:x.size,essais:x.n,victoires_pct:x.win,defaites_totales_pct:x.wipe,
 duree_moy_s:x.time,duree_si_victoire_s:x.killTime,degats_totaux_equipe:x.damage,dps_moy_equipe:x.dps,
 joueurs_morts_moy:x.dead,renforts_moy:x.summoned,victoire_debutant_pct:x.byProfile['débutant'].win,victoire_standard_pct:x.byProfile.standard.win,victoire_experimente_pct:x.byProfile['expérimenté'].win});
csv('hordes.csv',waves);
const out=[];
out.push('# Simulation d’équilibrage — référence 1.5.2','',
 '## Méthode et limites','',
 'Modèle Monte-Carlo d’arènes simplifiées, pas de 0,1 seconde, durée maximale de 90 secondes. 192 répétitions par scénario, graine fixe '+a.seed+'. Résultats estimatifs et reproductibles avec Node.js, sans modification du monde ni du plugin. Les 10 types sont évalués à chacun des cinq tiers, même verrouillés (colonne de disponibilité). Pour les hordes, seules les créatures déverrouillées sont tirées avec les poids de Progression.java et les boss arrivent à la sixième vague. Trois profils de joueur alternent, avec terrain dégagé ou encombré, mêlée ou arc. Les attaques, boucliers, soins, délais d’invulnérabilité, distances, ralentissements, poison, explosions, recul, invocations et priorités de cible sont approximés. Les joueurs du modèle ne construisent pas de barricades ; la destruction de blocs reste donc un avantage tactique non chiffré. L’animation, le vrai pathfinding et les dommages des potions et explosions doivent être vérifiés ensuite sur Paper.',
 '', 'Les dégâts de la 1.5.2 sont lus dans le code ; le Coureur et le Traqueur partent des réglages locaux de 12 et 24 PV (valeurs du code 14 et 22). Les explosions actuelles de l’Artificier dépendent de leur puissance et de la proximité, et les potions du Lutin de glace dépendent de leurs effets ; leur attribut de dégâts ne contrôle pas les projectiles. La colonne dégâts proposée représente un budget de projectile ou d’effet pour ces deux types. Il faudra le rendre configurable si la proposition est retenue. Les dégâts et les PV augmentent de 25 % par tier, la cadence et la vitesse restent stables. Le DPS sur cible de référence (30 s) inclut les délais, les effets de contrôle et les renforts pour le Père Noël. Le temps de victoire ne comprend que les duels remportés.',
 '', 'Les probabilités ne sont ni des prévisions fiables de réussite en jeu ni des objectifs garantis ; elles permettent de comparer des variantes sous les mêmes hypothèses. Les boucliers et équipements des profils sont modélisés, la précision des joueurs et l’attaque des mobs sont probabilistes. Les dégâts du joueur par frappe sont normaux ou critiques selon le scénario.',
 '', '## Profils de joueur modélisés','',
 '| Profil | Armure T1–T5 | Dégâts de l’arme T1–T5 | Attaque | Bouclier | Protection enchantée T1–T5 | Potions T1–T5 |',
 '|---|---|---|---:|---:|---|---|');
for(const p of a.profiles)out.push('| '+[p.name,p.armor.join(' / '),p.weapon.map(n=>fmt(n)).join(' / '),fmt(p.interval)+' s',fmt(p.shield*100)+' %',p.protection.map(n=>fmt(n*100)+' %').join(' / '),p.potions.join(' / ')].join(' | ')+' |');
out.push('', '## Caractéristiques de départ recommandées (tier 1 théorique)','',
 '| Lutin | PV actuels → proposés | Dégâts actuels → proposés | Vitesse actuelle → proposée | Attaque actuelle → proposée |',
 '|---|---:|---:|---:|---:|');
for(let i=0;i<a.roles.length;i++){const old=a.roles[i],r=a.candidate[i];out.push('| '+[r.label,old.hp+' → '+r.hp,fmt(old.damage)+' → '+fmt(r.damage),fmt(old.speed,3)+' → '+fmt(r.speed,3),fmt(old.cooldown)+' → '+fmt(r.cooldown)+' s'].join(' | ')+' |')}
out.push('', 'Le Coureur est fortement réduit en dégâts, le Traqueur garde un DPS régulier, le Colosse a davantage de résistance, l’Assassin conserve une cadence réduite mais augmente légèrement ses dégâts. Le Bonhomme de neige est renforcé sans dépasser les spécialistes de mêlée. Le Chef a un coup plus puissant ; le Père Noël conserve sa puissance individuelle avec une adaptation spécifique de ses PV et dégâts au nombre de joueurs pendant les vagues.',
 '', '## Progression proposée de chaque lutin (PV / dégâts par coup ou budget par impact)','',
 '| Lutin | T1 | T2 | T3 | T4 | T5 |','|---|---:|---:|---:|---:|---:|');
for(const r of a.candidate){const ds=a.proposed.duel.filter(x=>x.id===r.id);out.push('| '+r.label+' | '+ds.map(x=>fmt(x.health)+' / '+fmt(x.scaledDamage)+(x.available?'':'*')).join(' | ')+' |')}
out.push('', '* Créature non déverrouillée à ce tier, valeur théorique pour la simulation individuelle. Les dégâts de potion et d’explosion sont des budgets proposés, pas une mesure du code actuel. Les bosses ont ensuite un coefficient spécifique au groupe dans la variante recommandée.',
 '', '## Duels — comparaison au tier 4','',
 '| Lutin | DPS ancien | DPS proposé | Coups pour tuer à 6 PV | Temps de victoire proposé | PV perdus en moyenne par le joueur |',
 '|---|---:|---:|---:|---:|---:|');
for(const x of a.proposed.duel.filter(x=>x.tier===4)){const old=a.baseline.duel.find(o=>o.id===x.id&&o.tier===4);out.push('| '+[x.role,fmt(old.dummy.dps),fmt(x.dummy.dps),x.hitsToKill,x.combat.killTime==null?'Aucune victoire':fmt(x.combat.killTime)+' s',fmt(x.combat.damage)].join(' | ')+' |')}
out.push('', '## Hordes — variantes comparées','',
 'Le scénario de référence garde la taille de vague du plugin. La variante « proposé » modifie uniquement les paramètres de créatures. La variante « adaptatif » réduit le nombre total selon la taille de l’équipe, et ajuste les bosses. La variante « groupes successifs » est recommandée : même nombre total que l’adaptatif, maximum de 2/3/6 mobs simultanés pour 1/2/4 joueurs, avec une relance au plus tôt trois secondes après la précédente et un groupe de réserve lorsque la moitié du groupe est éliminée. Les invocations du Père Noël respectent ce plafond. Il s’agit d’une seule vague avec un seul résultat final, pas d’un chevauchement de vagues.',
 '', '| Tier | Effectif vague 5 du plugin | Groupe proposé 1 / 2 / 4 joueurs | Effectif initial de boss proposé 1 / 2 / 4* |', '|---|---:|---:|---:|');
for(let t=1;t<=5;t++){const rows=a.staged.horde.filter(x=>x.tier===t);out.push('| T'+t+' | '+a.baseline.horde.find(x=>x.tier===t&&x.wave===5).size+' | '+rows.filter(x=>x.wave===5).map(x=>x.size).join(' / ')+' | '+rows.filter(x=>x.wave===6).map(x=>x.size).join(' / ')+' |')}
out.push('', '* Total boss et escorte hors invocations supplémentaires. Le boss est présent dès le premier groupe.',
 '', '### Coefficients des boss proposés en groupe','',
 '| Boss | Groupe | PV × | Dégâts × | PV effectifs au tier de la ligne | Dégâts effectifs |','|---|---:|---:|---:|---:|---:|');
for(let t=1;t<=5;t++)for(const p of [1,2,4]){const r=a.candidate.find(r=>r.id===(t===5?'perenoel':'chef'));const h=t===5?{1:.16,2:.32,4:.60}[p]:t===3?{1:.24,2:.45,4:.85}[p]:{1:.30,2:.50,4:.85}[p],d=t===5?{1:.40,2:.55,4:.73}[p]:t===3?{1:.50,2:.65,4:.90}[p]:{1:.65,2:.75,4:.90}[p];const f=1+.25*(t-1);out.push('| '+[r.label+' T'+t,p,fmt(h),fmt(d),fmt(r.hp*f*h),fmt(r.damage*f*d)].join(' | ')+' |')}
out.push('', '### Taux de victoire du profil standard — moyennes des vagues ordinaires (1–5)','',
 '| Tier | Actuel solo | Actuel duo | Actuel 4 | Groupes solo | Groupes duo | Groupes 4 | Boss proposé solo / duo / 4 |','|---|---:|---:|---:|---:|---:|---:|---|');
for(let t=1;t<=5;t++){const av=(mode,p)=>{const rows=a[mode].horde.filter(x=>x.tier===t&&x.team===p&&x.wave<6);return fmt(rows.reduce((s,x)=>s+x.byProfile.standard.win,0)/rows.length,1)+' %'};out.push('| T'+t+' | '+[1,2,4].map(p=>av('baseline',p)).join(' | ')+' | '+[1,2,4].map(p=>av('staged',p)).join(' | ')+' | '+a.staged.horde.filter(x=>x.tier===t&&x.wave===6).map(x=>fmt(x.byProfile.standard.win,1)+' %').join(' / ')+' |')}
out.push('', 'Les résultats complets du modèle sont dans [duels.csv](duels.csv) et [hordes.csv](hordes.csv). Le JSON conserve toutes les agrégations et profils. La simulation peut être relancée avec `node simulations/equilibrage.mjs all` depuis la racine du dépôt, puis `node simulations/rapport.mjs` pour reconstruire les rapports. Aucun changement de jeu ni de configuration n’a été appliqué.', '');
fs.writeFileSync(path.join(folder,'RAPPORT.md'),out.join('\n'));
