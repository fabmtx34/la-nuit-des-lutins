# Simulation d’équilibrage — référence 1.5.2

## Méthode et limites

Modèle Monte-Carlo d’arènes simplifiées, pas de 0,1 seconde, durée maximale de 90 secondes. 192 répétitions par scénario, graine fixe 442376230. Résultats estimatifs et reproductibles avec Node.js, sans modification du monde ni du plugin. Les 10 types sont évalués à chacun des cinq tiers, même verrouillés (colonne de disponibilité). Pour les hordes, seules les créatures déverrouillées sont tirées avec les poids de Progression.java et les boss arrivent à la sixième vague. Trois profils de joueur alternent, avec terrain dégagé ou encombré, mêlée ou arc. Les attaques, boucliers, soins, délais d’invulnérabilité, distances, ralentissements, poison, explosions, recul, invocations et priorités de cible sont approximés. Les joueurs du modèle ne construisent pas de barricades ; la destruction de blocs reste donc un avantage tactique non chiffré. L’animation, le vrai pathfinding et les dommages des potions et explosions doivent être vérifiés ensuite sur Paper.

Les dégâts de la 1.5.2 sont lus dans le code ; le Coureur et le Traqueur partent des réglages locaux de 12 et 24 PV (valeurs du code 14 et 22). Les explosions actuelles de l’Artificier dépendent de leur puissance et de la proximité, et les potions du Lutin de glace dépendent de leurs effets ; leur attribut de dégâts ne contrôle pas les projectiles. La colonne dégâts proposée représente un budget de projectile ou d’effet pour ces deux types. Il faudra le rendre configurable si la proposition est retenue. Les dégâts et les PV augmentent de 25 % par tier, la cadence et la vitesse restent stables. Le DPS sur cible de référence (30 s) inclut les délais, les effets de contrôle et les renforts pour le Père Noël. Le temps de victoire ne comprend que les duels remportés.

Les probabilités ne sont ni des prévisions fiables de réussite en jeu ni des objectifs garantis ; elles permettent de comparer des variantes sous les mêmes hypothèses. Les boucliers et équipements des profils sont modélisés, la précision des joueurs et l’attaque des mobs sont probabilistes. Les dégâts du joueur par frappe sont normaux ou critiques selon le scénario.

## Profils de joueur modélisés

| Profil | Armure T1–T5 | Dégâts de l’arme T1–T5 | Attaque | Bouclier | Protection enchantée T1–T5 | Potions T1–T5 |
|---|---|---|---:|---:|---|---|
| débutant | 4 / 8 / 11 / 15 / 15 | 5 / 5 / 6 / 7 / 8 | 1,15 s | 12 % | 0 % / 0 % / 8 % / 16 % / 24 % | 0 / 0 / 0 / 1 / 1 |
| standard | 7 / 15 / 15 / 20 / 20 | 5 / 6 / 7 / 8,5 / 10 | 0,85 s | 42 % | 0 % / 8 % / 16 % / 28 % / 40 % | 0 / 0 / 1 / 1 / 2 |
| expérimenté | 11 / 15 / 20 / 20 / 20 | 6 / 7 / 8,5 / 10 / 11 | 0,72 s | 62 % | 0 % / 16 % / 28 % / 40 % / 55 % | 0 / 1 / 1 / 2 / 2 |

## Caractéristiques de départ recommandées (tier 1 théorique)

| Lutin | PV actuels → proposés | Dégâts actuels → proposés | Vitesse actuelle → proposée | Attaque actuelle → proposée |
|---|---:|---:|---:|---:|
| Coureur | 12 → 12 | 3 → 2 | 0,345 → 0,35 | 0,7 → 0,8 s |
| Traqueur | 24 → 24 | 4 → 4,5 | 0,265 → 0,27 | 1 → 1 s |
| Colosse | 44 → 48 | 7 → 8 | 0,215 → 0,21 | 1,6 → 1,6 s |
| Lutin de glace | 18 → 18 | 2 → 2 | 0,25 → 0,25 | 3 → 3 s |
| Artificier | 16 → 18 | 4 → 11 | 0,25 → 0,24 | 3,5 → 3,5 s |
| Assassin | 12 → 12 | 7 → 8 | 0,37 → 0,37 | 1,35 → 1,35 s |
| Démolisseur | 40 → 42 | 6 → 7 | 0,22 → 0,22 | 1 → 1,4 s |
| Bonhomme de neige | 30 → 30 | 3 → 4 | 0,25 → 0,22 | 1 → 1 s |
| Chef des lutins | 120 → 135 | 8 → 11 | 0,23 → 0,25 | 1,5 → 1,5 s |
| Père Noël corrompu | 300 → 300 | 12 → 12 | 0,24 → 0,25 | 1 → 1 s |

Le Coureur est fortement réduit en dégâts, le Traqueur garde un DPS régulier, le Colosse a davantage de résistance, l’Assassin conserve une cadence réduite mais augmente légèrement ses dégâts. Le Bonhomme de neige est renforcé sans dépasser les spécialistes de mêlée. Le Chef a un coup plus puissant ; le Père Noël conserve sa puissance individuelle avec une adaptation spécifique de ses PV et dégâts au nombre de joueurs pendant les vagues.

## Progression proposée de chaque lutin (PV / dégâts par coup ou budget par impact)

| Lutin | T1 | T2 | T3 | T4 | T5 |
|---|---:|---:|---:|---:|---:|
| Coureur | 12 / 2 | 15 / 2,5 | 18 / 3 | 21 / 3,5 | 24 / 4 |
| Traqueur | 24 / 4,5 | 30 / 5,63 | 36 / 6,75 | 42 / 7,88 | 48 / 9 |
| Colosse | 48 / 8* | 60 / 10 | 72 / 12 | 84 / 14 | 96 / 16 |
| Lutin de glace | 18 / 2* | 22,5 / 2,5 | 27 / 3 | 31,5 / 3,5 | 36 / 4 |
| Artificier | 18 / 11* | 22,5 / 13,75* | 27 / 16,5 | 31,5 / 19,25 | 36 / 22 |
| Assassin | 12 / 8* | 15 / 10* | 18 / 12 | 21 / 14 | 24 / 16 |
| Démolisseur | 42 / 7* | 52,5 / 8,75* | 63 / 10,5* | 73,5 / 12,25 | 84 / 14 |
| Bonhomme de neige | 30 / 4* | 37,5 / 5* | 45 / 6* | 52,5 / 7 | 60 / 8 |
| Chef des lutins | 135 / 11 | 168,75 / 13,75 | 202,5 / 16,5 | 236,25 / 19,25 | 270 / 22* |
| Père Noël corrompu | 300 / 12* | 375 / 15* | 450 / 18* | 525 / 21* | 600 / 24 |

* Créature non déverrouillée à ce tier, valeur théorique pour la simulation individuelle. Les dégâts de potion et d’explosion sont des budgets proposés, pas une mesure du code actuel. Les bosses ont ensuite un coefficient spécifique au groupe dans la variante recommandée.

## Duels — comparaison au tier 4

| Lutin | DPS ancien | DPS proposé | Coups pour tuer à 6 PV | Temps de victoire proposé | PV perdus en moyenne par le joueur |
|---|---:|---:|---:|---:|---:|
| Coureur | 1,39 | 0,74 | 4 | 3,9 s | 2,54 |
| Traqueur | 1,44 | 1,69 | 8 | 6,1 s | 10,81 |
| Colosse | 2,04 | 2,48 | 15 | 13,5 s | 14,91 |
| Lutin de glace | 0,63 | 0,42 | 6 | 10,2 s | 6,97 |
| Artificier | 1,03 | 1,38 | 6 | 6,3 s | 7,67 |
| Assassin | 2,39 | 2,93 | 4 | 4 s | 12,55 |
| Démolisseur | 2,52 | 2,28 | 13 | 11,6 s | 12,54 |
| Bonhomme de neige | 0,88 | 1,3 | 9 | 8,1 s | 10,65 |
| Chef des lutins | 2,66 | 4,38 | 41 | 38,3 s | 29,32 |
| Père Noël corrompu | 5,62 | 5,66 | 89 | Aucune victoire | 31,56 |

## Hordes — variantes comparées

Le scénario de référence garde la taille de vague du plugin. La variante « proposé » modifie uniquement les paramètres de créatures. La variante « adaptatif » réduit le nombre total selon la taille de l’équipe, et ajuste les bosses. La variante « groupes successifs » est recommandée : même nombre total que l’adaptatif, maximum de 2/3/6 mobs simultanés pour 1/2/4 joueurs, avec une relance au plus tôt trois secondes après la précédente et un groupe de réserve lorsque la moitié du groupe est éliminée. Les invocations du Père Noël respectent ce plafond. Il s’agit d’une seule vague avec un seul résultat final, pas d’un chevauchement de vagues.

| Tier | Effectif vague 5 du plugin | Groupe proposé 1 / 2 / 4 joueurs | Effectif initial de boss proposé 1 / 2 / 4* |
|---|---:|---:|---:|
| T1 | 4 | 1 / 2 / 3 | 2 / 2 / 3 |
| T2 | 8 | 2 / 4 / 6 | 2 / 3 / 4 |
| T3 | 12 | 3 / 6 / 10 | 3 / 4 / 6 |
| T4 | 16 | 4 / 8 / 13 | 3 / 5 / 7 |
| T5 | 20 | 6 / 10 / 16 | 4 / 6 / 9 |

* Total boss et escorte hors invocations supplémentaires. Le boss est présent dès le premier groupe.

### Coefficients des boss proposés en groupe

| Boss | Groupe | PV × | Dégâts × | PV effectifs au tier de la ligne | Dégâts effectifs |
|---|---:|---:|---:|---:|---:|
| Chef des lutins T1 | 1 | 0,3 | 0,65 | 40,5 | 7,15 |
| Chef des lutins T1 | 2 | 0,5 | 0,75 | 67,5 | 8,25 |
| Chef des lutins T1 | 4 | 0,85 | 0,9 | 114,75 | 9,9 |
| Chef des lutins T2 | 1 | 0,3 | 0,65 | 50,63 | 8,94 |
| Chef des lutins T2 | 2 | 0,5 | 0,75 | 84,38 | 10,31 |
| Chef des lutins T2 | 4 | 0,85 | 0,9 | 143,44 | 12,38 |
| Chef des lutins T3 | 1 | 0,24 | 0,5 | 48,6 | 8,25 |
| Chef des lutins T3 | 2 | 0,45 | 0,65 | 91,13 | 10,72 |
| Chef des lutins T3 | 4 | 0,85 | 0,9 | 172,13 | 14,85 |
| Chef des lutins T4 | 1 | 0,3 | 0,65 | 70,88 | 12,51 |
| Chef des lutins T4 | 2 | 0,5 | 0,75 | 118,13 | 14,44 |
| Chef des lutins T4 | 4 | 0,85 | 0,9 | 200,81 | 17,32 |
| Père Noël corrompu T5 | 1 | 0,16 | 0,4 | 96 | 9,6 |
| Père Noël corrompu T5 | 2 | 0,32 | 0,55 | 192 | 13,2 |
| Père Noël corrompu T5 | 4 | 0,6 | 0,73 | 360 | 17,52 |

### Taux de victoire du profil standard — moyennes des vagues ordinaires (1–5)

| Tier | Actuel solo | Actuel duo | Actuel 4 | Groupes solo | Groupes duo | Groupes 4 | Boss proposé solo / duo / 4 |
|---|---:|---:|---:|---:|---:|---:|---|
| T1 | 41,9 % | 95,9 % | 100 % | 100 % | 100 % | 100 % | 37,5 % / 81,3 % / 95,3 % |
| T2 | 3,8 % | 45,9 % | 99,1 % | 86,3 % | 96,2 % | 99,1 % | 43,8 % / 68,8 % / 89,1 % |
| T3 | 0 % | 9,7 % | 74,7 % | 65 % | 82,8 % | 94,7 % | 37,5 % / 54,7 % / 56,3 % |
| T4 | 0 % | 6,6 % | 68,1 % | 70,3 % | 91,3 % | 97,2 % | 40,6 % / 51,6 % / 71,9 % |
| T5 | 0 % | 2,2 % | 55,3 % | 57,8 % | 91 % | 95 % | 42,2 % / 67,2 % / 70,3 % |

Les résultats complets du modèle sont dans [duels.csv](duels.csv) et [hordes.csv](hordes.csv). Le JSON conserve toutes les agrégations et profils. La simulation peut être relancée avec `node simulations/equilibrage.mjs all` depuis la racine du dépôt, puis `node simulations/rapport.mjs` pour reconstruire les rapports. Aucun changement de jeu ni de configuration n’a été appliqué.
