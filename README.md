# La Nuit des Lutins · 1.6.0 (essai local)

Plugin pour serveur Paper 26.2 (Java 25). Les joueurs n'installent aucun mod : ils rejoignent avec Minecraft Java 26.2 et acceptent le pack de ressources proposé à la connexion.

## Installation

La version 1.6.0 (équilibrage issu des simulations) est en essai sur le serveur local et n'a pas encore de release. Pour un autre serveur, télécharger `Lutins-Paper-1.5.2.jar` depuis la [release v1.5.2](https://github.com/fabmtx34/la-nuit-des-lutins/releases/tag/v1.5.2), le placer dans le dossier `plugins` du serveur en retirant l'ancienne version, puis redémarrer. Utiliser une carte réservée à Noël et la sauvegarder avant : les autres monstres sont bloqués dans le monde des lutins.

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

Les boss sont ensuite adaptés au nombre de joueurs : par exemple le Chef a 30 % de ses PV et 65 % de ses dégâts en solo, 85 % et 90 % à quatre ; le Père Noël a 16 % et 40 % en solo, 60 % et 73 % à quatre. Les valeurs viennent de `simulations/RAPPORT.md` et restent à valider en jeu.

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
- **PV et dégâts de base** de chacun des dix types, boss compris. Clic gauche ou droit pour les PV, Maj + clic pour les dégâts. Le multiplicateur du tier s’applique ensuite. Les nouveaux réglages valent pour les prochains lutins.

Les boutons près de la valeur changent une unité. Ceux des extrémités changent quinze secondes. Les réglages de durée tiennent compte du temps déjà écoulé.

- La cloche annonce une vague. Les joueurs proches se partagent le même groupe. Pour les joueurs éloignés, le serveur répartit l’effectif entre les zones. Un terrain encombré peut réduire le groupe.
- Une vague arrive en groupes successifs (voir plus haut). Les Coureurs invoqués par le Père Noël comptent dans le nombre de lutins en même temps. Quand tous les lutins prévus sont vaincus, le répit commence. À la fin du temps de combat, les survivants automatiques sont rappelés. Les anciens lutins du prototype peuvent aussi disparaître au chargement de leur zone.
- Le bouton rouge arrête les vagues et rappelle les lutins automatiques. Le bouton vert relance le décompte. Le cor démarre une vague pendant le répit. Le décompte se fige sans joueur en survie ou aventure ayant chargé le pack.

## Affichage

Le PC serveur reçoit le pack intégré au plugin par la boucle locale. Les autres joueurs reçoivent le même pack depuis la release GitHub de la version installée (`releases/download/v<version>/lutins.zip`). Supprimer une éventuelle option locale `pack-public-version: 1.4.1` pour distribuer les nouvelles armes aux autres PC après la mise à jour. Le pack inclut un shader de texte qui ancre le tableau au bord supérieur droit. `/lutins hud` bascule le tableau. `/lutins hud on` et `/lutins hud off` le règlent directement.

## Banc d'essai

Le banc fait combattre les vrais lutins contre des bots scriptés (profils des simulations), sans joueur connecté, dans un monde plat séparé `banc-essai`. Il ne touche ni à la progression ni aux statistiques.

- `/lutins banc lancer standard j=1,2,4 t=1-5 v=1-6 r=2` lance une campagne ; `/lutins banc vitesse 4` accélère le serveur.
- `/lutins banc voir` montre l'arène en spectateur avec un panneau des combats ; `/lutins banc retour` ramène le joueur.
- Tableau de bord : `http://127.0.0.1:8127/banc` (adresse du pack local). Résultats CSV dans `plugins/Lutins/banc/`.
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
