# La Nuit des Lutins

Plugin pour serveur Paper 26.2 (Java 25). Les joueurs n'installent aucun mod : ils rejoignent avec Minecraft Java 26.2 et acceptent le pack de ressources proposé à la connexion.

## Installation

1. Télécharger `Lutins-Paper-<version>.jar` depuis la [dernière release](https://github.com/fabmtx34/la-nuit-des-lutins/releases/latest).
2. Le placer dans le dossier `plugins` d'un serveur Paper 26.2 (Java 25), en retirant l'ancienne version, puis redémarrer.
3. Utiliser une carte réservée à Noël et la sauvegarder avant : les autres monstres sont bloqués dans le monde des lutins.

Au premier démarrage, le plugin crée `plugins/Lutins/config.yml`. Les joueurs n'ont rien à installer : le pack de ressources leur est proposé à la connexion (voir « Affichage »). Les réglages se font dans ce fichier (voir « Fichier de réglages ») ou en jeu avec `/lutins`. Après avoir modifié `config.yml`, la commande `/lutins recharger` le relit sans redémarrer (sauf le choix du monde, lu au démarrage). `/lutins help` récapitule les commandes que chacun a le droit d'utiliser. Avec un monde d'accueil séparé : `/noel` (ou `/lutins noel`) y envoie le joueur, `/hub` (ou `/lutins hub`) le ramène, et `/lutins noel <joueur>` (administrateur) y envoie quelqu'un d'autre.

## Fichier de réglages

`plugins/Lutins/config.yml`, tous les réglages sont facultatifs :

| Clé | Rôle |
| --- | --- |
| `monde` | monde des lutins (vide = premier monde du serveur) |
| `monde-graine`, `monde-structures` | si `monde` est un monde absent, le plugin le crée avec cette graine au démarrage (structures désactivées par défaut) ; une fois créé, il est rechargé à chaque démarrage |
| `arrivee` | point d'arrivée dans le monde des lutins : `x`, `z`, `y` (facultatif : sinon le sol à cet endroit), `yaw`, `pitch` (sans `arrivee`, le point d'apparition du monde) ; `/lutins arrivee` l'enregistre à l'endroit où l'on se trouve |
| `adresse`, `port`, `url-pack` | où les joueurs récupèrent le pack de ressources (voir « Affichage ») |
| `intervalle`, `duree-max` | répit entre deux vagues (15 à 900 s, 120 par défaut) et durée maximale d'un combat (30 à 300 s, 90 par défaut) |
| `vagues-actives` | vagues en route ou à l'arrêt |
| `administrateurs` | UUID autorisés à ouvrir `/lutins`, en plus des opérateurs |
| `lutins.<type>` | `pv`, `degats`, `cadence`, `apparition`, `frequence`, `place` d'un type de lutin (coureur, traqueur, colosse, glace, artificier, voleur, demolisseur, bonhomme, chef, perenoel) |
| `reglages.*` | équilibrage global : `pv-par-tier`, `degats-par-tier`, `taille-vagues`, `vagues-depart`, `vagues-montee`, `part-horde`, `plafond` |

Des exemples commentés se trouvent dans le fichier lui-même.

## Progression des vagues

Les vagues s’enchaînent en 5 tiers de 6 vagues. Le nombre de lutins augmente à chaque vague. À chaque tier, les PV et les dégâts sont multipliés par 1,25 de plus et de nouveaux lutins rejoignent les vagues. La sixième vague d’un tier est une vague de boss : le Chef des lutins (tiers 1 à 4) ou le Père Noël corrompu (tier 5), avec une barre de vie et une petite escorte.

L’effectif dépend du nombre de joueurs en survie ou aventure au début de la vague : 28 % de l’effectif de référence pour 1 joueur, 50 % pour 2, 65 % pour 3, 80 % pour 4, puis 10 points de plus par joueur, jusqu’à 100 %. Au plus 2, 3, 5 ou 6 lutins sont en vie en même temps (1, 2, 3 ou 4 joueurs, puis 1,5 par joueur). Les autres arrivent en renfort quand la moitié du groupe est tombée, au plus tôt 3 secondes après le groupe précédent. Le tableau affiche alors une ligne « RENFORTS ».

| Tier | Référence par vague | Solo | Duo | 4 joueurs | PV et dégâts | Nouveaux lutins | Boss |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 1 | 2 à 4 | 1 | 1 à 2 | 2 à 3 | ×1 | Coureur, Traqueur | Chef des lutins |
| 2 | 4 à 8 | 1 à 2 | 2 à 4 | 3 à 6 | ×1,25 | Colosse, Lutin de glace | Chef des lutins |
| 3 | 6 à 12 | 2 à 3 | 3 à 6 | 5 à 10 | ×1,5 | Artificier, Assassin | Chef des lutins |
| 4 | 8 à 16 | 2 à 4 | 4 à 8 | 6 à 13 | ×1,75 | Démolisseur, Bonhomme de neige | Chef des lutins |
| 5 | 10 à 20 | 3 à 6 | 5 à 10 | 8 à 16 | ×2 | aucun | Père Noël corrompu |

| Lutin | PV / dégâts au tier 1 | Vitesse | Attaque |
| --- | ---: | ---: | ---: |
| Coureur | 12 / 2 | 0,35 | 0,8 s |
| Traqueur | 24 / 4,5 | 0,27 | 1 s |
| Colosse | 48 / 8 | 0,21 | 1,6 s |
| Lutin de glace | 18 / 2 (fiole de dégâts : ×2, armure ignorée) | 0,25 | 3 s |
| Artificier | 18 / 11 (explosion : 110 % au centre, 55 % à 3 blocs) | 0,24 | 3,5 s |
| Assassin | 12 / 8 | 0,37 | 1,35 s |
| Démolisseur | 42 / 7 | 0,22 | 1,4 s |
| Bonhomme de neige | 30 / 4 | 0,22 | 1 s |
| Chef des lutins | 135 / 11 | 0,25 | 1,5 s |
| Père Noël corrompu | 300 / 12 | 0,25 | 1 s |

Les boss sont ensuite adaptés au nombre de joueurs : par exemple le Chef a 30 % de ses PV et 65 % de ses dégâts en solo, 85 % et 90 % à quatre ; le Père Noël a 16 % et 40 % en solo, 60 % et 73 % à quatre. Ces valeurs viennent de simulations et restent à affiner en jeu.

| Lutin | Arme et comportement |
| --- | --- |
| Coureur (rouge) | Deux sucres d'orge pointus, attaques alternées rapides. |
| Traqueur (vert) | Épée dentelée, mêlée standard. |
| Colosse (violet) | Marteau de Noël, coups lents, résistance et recul. |
| Lutin de glace (bleu) | Bâton de glace, maintient 5 à 9 blocs et lance des fioles glacées. |
| Artificier (jaune) | Maintient 7 à 11 blocs, recule devant le joueur et lance des cadeaux explosifs à la main. |
| Assassin (noir et or) | Invisible et silencieux pendant son approche, puis alterne deux dagues toutes les 1,35 s. |
| Démolisseur (orange) | Masse de démolition, casse les blocs fragiles. |
| Bonhomme de neige | Se déplace, maintient 5 à 9 blocs et lance des boules de glace. Ne fond pas. |
| Chef des lutins | Grande hache et attaques de zone, boss des tiers 1 à 4. |
| Père Noël corrompu | Sceptre, projectiles magiques et invocation de deux Coureurs toutes les 15 secondes. |

Les lutins ne se blessent jamais entre eux. Chaque lutin a une barre de PV au-dessus de la tête. Sous les coups, le Colosse et le Démolisseur reculent à 75 % d'un lutin normal, les boss à 50 %. Les lutins ne brûlent pas au soleil.

Le tableau en haut à droite donne, pour la vague en cours, les lutins en vie et les lutins tués de chaque type. Il liste les types du tier en cours, le boss pendant une vague de boss, et tout type présent dans la vague. Pendant le répit, il garde le bilan de la dernière vague.

Une vague est réussie quand les joueurs ont tué tous les lutins. Si le temps de combat s’écoule, les lutins se retirent et la même vague recommence. Après la dernière vague du tier 5, celle-ci se répète. La progression et le record sont communs à tout le serveur et conservés au redémarrage.

## Réglages en jeu

Un opérateur, un joueur ayant la permission `lutins.admin` ou un UUID ajouté à la liste `administrateurs` du fichier `plugins/Lutins/config.yml` peut ouvrir `/lutins`. Les changements sont enregistrés pour le serveur dès le clic.

- **Progression** : vague précédente ou suivante, tier précédent ou suivant. On peut revenir en arrière librement, mais jamais au-delà du record, c’est-à-dire de la vague la plus avancée déjà atteinte. Le changement se fait pendant le répit.
- **Aperçu des lutins** (en créatif) : aligne les dix lutins pendant dix minutes. Un clic droit lance le combat individuel. Le bouton **Terminer / reset du test** ou la commande `/lutins reset-test` retire les lutins et leurs projectiles, puis revient en créatif. Relancer le test pour recommencer.
- **Armure de test** : bouton qui équipe un plastron turquoise. Il bloque les dégâts pendant les essais et journalise les dégâts bloqués. Les coups reçus par les lutins d'essai et leurs PV restants sont aussi journalisés.
- **Arrêter** rappelle les lutins (la vague sera rejouée). **Suspendre** fige le décompte et les lutins sur place.
- **Répit** entre deux vagues : 15 à 900 s, 120 s au départ.
- **Durée maximale du combat** : 30 à 300 s, 90 s au départ.
- **PV et dégâts de base** de chacun des dix types, boss compris : à régler depuis la page web « Prévision et réglages » (le menu ne les modifie plus). Le multiplicateur du tier s’applique ensuite. Les nouveaux réglages valent pour les prochains lutins.

Les boutons près de la valeur changent une unité. Ceux des extrémités changent quinze secondes. Les réglages de durée tiennent compte du temps déjà écoulé.

- La cloche annonce une vague. Les joueurs proches se partagent le même groupe. Pour les joueurs éloignés, le serveur répartit l’effectif entre les zones. Un terrain encombré peut réduire le groupe.
- Une vague arrive en groupes successifs (voir plus haut). Les Coureurs invoqués par le Père Noël comptent dans le nombre de lutins en même temps. Quand tous les lutins prévus sont vaincus, le répit commence. À la fin du temps de combat, les survivants automatiques sont rappelés. Les anciens lutins du prototype peuvent aussi disparaître au chargement de leur zone.
- Le bouton rouge arrête les vagues et rappelle les lutins automatiques. Le bouton vert relance le décompte. Le cor démarre une vague pendant le répit. Le décompte se fige sans joueur en survie ou aventure ayant chargé le pack.

## Affichage

Le PC serveur reçoit le pack intégré au plugin par la boucle locale. Les autres joueurs reçoivent le même pack depuis la release GitHub de la version installée (`releases/download/v<version>/lutins.zip`). Supprimer une éventuelle option locale `pack-public-version: 1.4.1` pour distribuer les nouvelles armes aux autres PC après la mise à jour. Le pack inclut un shader de texte qui ancre le tableau au bord supérieur droit. `/lutins hud` bascule le tableau. `/lutins hud on` et `/lutins hud off` le règlent directement.

Pour essayer un pack modifié avant de le publier, garder l'ancienne version pour les autres PC avec `pack-public-version` et son empreinte SHA-1 dans `pack-public-sha1`. Sans ces deux options, tout le monde reçoit le pack de la version installée.

### Blocs cadeaux

Le pack habille cinq états inutilisés des blocs de champignon géant en cadeaux de Noël à poser dans le décor. Les champignons naturels gardent leur apparence. Les propriétés non citées valent `false`.

| Cadeau | Bloc à poser |
|---|---|
| Rouge | `red_mushroom_block[down=true,up=false,east=false,…]` |
| Vert | `brown_mushroom_block[down=true,up=false,east=false,…]` |
| Bleu | `mushroom_stem[down=true,up=false,east=false,…]` |
| Blanc | `red_mushroom_block[down=true,up=false,east=true,…]` |
| Violet | `brown_mushroom_block[down=true,up=false,east=true,…]` |

Écrire les six propriétés dans la commande, par exemple `/setblock ~ ~ ~ minecraft:red_mushroom_block[down=true,up=false,north=false,south=false,east=false,west=false]`. Mettre `disable-mushroom-block-updates: true` dans `config/paper-global.yml`, sinon deux cadeaux du même bloc posés côte à côte changent d'apparence.

## Event du village (option `village.actif`, désactivée par défaut)

Une cloche, un village, une nuit de défense.

- **Cliquer sur la cloche** réunit les joueurs du monde dans l'atelier. La nuit tombe pendant le compte à rebours, puis les vagues commencent. À la fin, le jour revient.
- **Les affaires de chacun sont mises de côté** sur le disque avant l'event (inventaire, armure, main gauche, expérience, vie, faim, effets, mode de jeu, position), puis rendues à la fin, au départ du village ou à la connexion suivante. Si la sauvegarde échoue, le joueur garde tout et ne participe pas.
- **L'atelier est sûr** : les lutins n'y entrent pas et n'y tirent pas. On en ressort automatiquement pendant une vague.
- **Mourir met à terre** pendant 10 s (`village.a-terre`) : on attend dans l'atelier, puis on revient devant la porte. Si tout le monde est à terre en même temps, la vague est perdue et recommence. Seul, on se relève une fois par vague. Il n'y a pas de chrono ; les derniers lutins finissent par briller à travers les murs, et une limite de sécurité (`village.limite-vague`, 300 s) rappelle ceux qui restent introuvables.
- **Les cadeaux de l'atelier** ouvrent le choix de l'équipement, avant la nuit et entre les vagues. Les armes suivent les tiers : pierre, cuivre, fer, diamant, netherite. Le jour, sans event, on peut déjà les ouvrir pour lire la fiche de chaque rôle et préparer son équipement. Le bouton **M'entraîner** (le jour seulement) donne l'équipement du rôle contre un à cinq lutins qui frappent vraiment mais ne meurent pas : tier et type de lutin au choix, dégâts faits et reçus affichés, personne ne meurt et rien ne compte. Tous les joueurs peuvent y venir ensemble. Chacun choisit un style :
  - **Normal** : équipement libre (armes, arc ou arbalète, bouclier simple). Armure du tier, jusqu'à la netherite.
  - **Tank** : une arme et un bouclier, parade automatique, attire les lutins. La même armure que le style normal, avec Protection III (`village.equipement.protection-tank`). Le bouclier reste en main gauche, et l'effet Faiblesse rappelle ses dégâts réduits de 20 %.
  - **Ambidextre** : deux armes au choix, clic gauche pour la main droite, clic droit pour la main gauche, dégâts entiers des deux côtés. La même armure que le style normal, mais 20 % de dégâts reçus en plus (`combat.deux-armes.degats-recus`) et pas de bouclier. Arc ou arbalète possible.
- **Le village est protégé** : les joueurs ne posent et ne cassent rien ; les administrateurs construisent hors event. Les lutins cassent seulement les portes, trappes et portillons en bois, et les étals choisis dans `village.etals`. Tout est remis en état à la fin, même après une coupure du serveur.
- **Les lumières du pack** posées dans le village s'allument pendant le compte à rebours et s'éteignent à la fin. Elles sont trouvées toutes seules. Les vrais pièges à fil restent utilisables.

Mise en place : `/lutins village point <arrivee|sortie|atelier1|atelier2|cloche1|cloche2|cadeau>`, puis `/lutins village etat`.
Pour sortir : `/hub` fait quitter seul. Cliquer de nouveau sur la cloche arrête l'event pour tous : le jour revient et chacun se retrouve dans l'atelier avec ses affaires.

Autres commandes : `/lutins village lancer`, `/lutins village arreter`.

### Lumières de Noël

`/lutins blocs` ouvre le menu des guirlandes et des boules (administrateurs, monde de Noël seulement). `/lutins blocs allumer` et `/lutins blocs eteindre` changent toutes les lumières posées.

## Combat selon l'équipement tenu (option `combat.actif`, désactivée par défaut)

Pendant l'event du village, le style choisi décide. Sinon, c'est l'objet en main gauche :
- **Bouclier** : parade automatique (10 à 30 % selon le palier), menace triplée, dégâts infligés réduits de 20 %. S'accroupir en levant le bouclier provoque les lutins proches.
- **Épée, hache, lance ou masse** : clic droit pour frapper de la main gauche, sans recul. Impossible avec une armure en fer, diamant ou netherite.
- **Autre chose** : jeu normal.

Les lutins visent le joueur qui a la plus grande menace. Chacun voit en rouge le nom de ceux qui le visent.

Pendant l'event, rester appuyé sur le clic droit devant un gâteau ou la nourriture d'un étal (fumoir, four, chaudron d'eau, melon) rend un cœur par seconde, en marchant lentement. Relâcher ou regarder ailleurs perd le reste de la part. Les parts sont communes, limitées, et reviennent à chaque tier ; un étal cassé au quart n'a plus rien à donner. Le plugin écrit sur les panneaux de la carte listés dans `village.repas.panneaux` ce que rend l'aliment voisin et ce qui reste. Les fours, fumoirs et chaudrons des maisons listés dans `village.repas.maisons` marchent aussi, avec moins de parts. Réglages : `village.repas`. Les réglages sont dans la section `combat` de `config.yml`.

## Statistiques et banc d'essai

Le plugin enregistre dans `plugins/Lutins/combats/` : `combats.csv` (un combat par ligne : résultat, durée, dégâts, morts, profil et empreinte des réglages utilisés) `joueurs.csv` (une ligne par joueur et par vague : style, dégâts infligés et reçus, lutins tués, coups bloqués, morts) et `lutins.csv` (une ligne par type de lutin et par vague : dégâts, coups bloqués, temps de vie, dégâts reçus).

Le banc d'essai fait combattre les vrais lutins contre des bots scriptés, sans joueur connecté, dans un monde plat séparé `banc-essai`. Il ne touche ni à la progression ni aux statistiques.

- `/lutins banc lancer standard j=1,2,4 t=1-5 v=1-6 r=2` lance une campagne ; `/lutins banc vitesse 4` accélère le serveur.
- `/lutins banc voir` montre l'arène en spectateur ; `/lutins banc retour` ramène le joueur.
- Pages web (adresse du pack local, `http://127.0.0.1:8127`) : `/banc` combat en direct, `/banc/rapport`, `/banc/prevision` (prévision et réglages d'équilibrage), `/banc/stats` (stats par lutin). Résultats CSV dans `plugins/Lutins/banc/`.
- Sur un serveur de test, régler `entity-activation-range` à 0 pour le monde `banc-essai` dans `spigot.yml`. Le banc suspend lui-même `pause-when-empty-seconds` pendant une campagne.

## Développement

PowerShell 7 et JDK 25 sont nécessaires. Exécuter `./build.ps1` pour produire le JAR et le pack dans `dist/`. Le script utilise Paper 26.2 build 135. Pour tester la minuterie et la progression, lancer les commandes suivantes.

```powershell
javac -d .build/tests src/WaveClock.java src/Progression.java tests/ClockTest.java tests/ProgressionTest.java
java -ea -cp .build/tests noel.ClockTest
java -ea -cp .build/tests noel.ProgressionTest
```

## Licence et création par IA

Le code est sous licence PolyForm Noncommercial 1.0.0, les skins, textures et la police sous CC BY-NC-SA 4.0 : usage, modification et partage libres, usage commercial interdit. Détails dans [LICENSE.md](LICENSE.md).

Ce projet a été créé avec l'aide d'assistants d'IA (ChatGPT, Codex, puis Claude), sous la direction de l'auteur. Le code, les skins et le pack ont été en grande partie générés par ces outils.
