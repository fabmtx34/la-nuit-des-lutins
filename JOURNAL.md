# Journal de suivi de La Nuit des Lutins

Ce journal liste les modifications faites avec Claude Code depuis la reprise du projet, le 20 décembre 2026, et les décisions prises en cours de route. Il sert à reprendre le travail avec un autre assistant (ChatGPT, Codex) sans perdre le contexte. À mettre à jour à chaque nouvelle modification.

## Emplacements

| Élément | Chemin |
| --- | --- |
| Dépôt du plugin Paper | `D:\IA\Minecraft\la-nuit-des-lutins` |
| Code du plugin | `src/Lutins.java`, `src/WaveClock.java`, `src/Progression.java` |
| Tests | `tests/ClockTest.java`, `tests/ProgressionTest.java` |
| Serveur Paper de test | `D:\IA\Minecraft\essai-paper` (adresse `192.168.68.112:25566`) |
| JDK 25 local | `D:\IA\Minecraft\.build\jdk-25.0.5.1` |
| Ancien prototype Fabric (abandonné) | `D:\IA\Minecraft\src`, `D:\IA\Minecraft\serveur` |

Le serveur de test charge `plugins/Lutins-Paper-<version>.jar` et le plugin local `ModesTest.jar` (commandes `/creatif` et `/survie`, réservées au test).

## Décisions

- Rien n'est publié sur GitHub sans demande explicite de l'utilisateur. Le 20 décembre 2026, il a demandé le push puis la release v1.4.0 (`github.com/fabmtx34/la-nuit-des-lutins`).
- Les joueurs n'installent aucun mod. Le serveur Paper envoie un pack de ressources à la connexion. Le PC hôte reçoit le pack local (adresse `127.0.0.1:8127`), les autres PC reçoivent le pack de la release GitHub de la version installée.
- Les vagues s'enchaînent en 5 tiers de 6 vagues. La 6e vague de chaque tier est une vague de boss.
- Une vague est réussie quand les joueurs ont tué tous les lutins. Si la durée maximale du combat est atteinte, les lutins se retirent et la même vague recommence. Si les lutins disparaissent sans aucun mort, la vague recommence aussi.
- Après la dernière vague du tier 5, elle se répète.
- La progression et le record sont communs à tout le serveur et conservés au redémarrage (fichier `plugins/Lutins/statistiques-<uuid du monde>.yml`, clés `progression.vague` et `progression.record`).
- Dans le menu d'administration, on peut revenir en arrière librement, mais jamais au-delà du record (la vague la plus avancée déjà atteinte en jeu). Le changement de vague n'est possible que hors combat.
- Les PV et les dégâts de base de chaque type sont réglables en jeu. Le multiplicateur du tier s'applique ensuite (×1, ×1,25, ×1,5, ×1,75, ×2).
- Le boss n'a pas de résistance au recul, à la demande de l'utilisateur.
- « Arrêter » et « Suspendre » sont deux actions différentes (voir plus bas).

## Modifications

### 1. Vagues terminées trop tôt (version 1.2.1)

Problème signalé : la vague 3 affichait « début de vague » puis aussitôt « fin de vague ». Le journal du serveur ne montrait aucun lutin tué pendant ces cinq secondes. La cause exacte n'a pas été prouvée, mais deux défauts du code pouvaient vider la vague sans combat.

- Un lutin dont le chunk était déchargé (introuvable par `Bukkit.getEntity`) était retiré de la vague comme s'il était mort. Le suivi passe maintenant par les événements de mort et de retrait. Un lutin dans un chunk déchargé reste dans la vague jusqu'au rappel.
- Les lutins des vagues pouvaient disparaître quand le joueur mourait ou s'éloignait (`setRemoveWhenFarAway`). Ils restent désormais, et le temps maximal de combat les rappelle. Les lutins de `/lutins test` gardent l'ancien comportement.
- La console écrit un bilan à chaque vague : lutins apparus, tués, disparus sans mourir et cause de la disparition (par exemple `DESPAWN`).

Le test en jeu de 11:56 a confirmé le correctif (3 apparus, 3 tués, aucun disparu).

### 2. Tiers, boss et menu `/lutins-admin` (version 1.3.0)

- Nouvelle classe `Progression` : tier, vague, record, effectif, multiplicateur et part de Colosses.

| Tier | Lutins par vague | PV et dégâts | Colosses |
| --- | --- | --- | --- |
| 1 | 2 à 4 | ×1 | 0 % |
| 2 | 4 à 8 | ×1,25 | 10 % |
| 3 | 6 à 12 | ×1,5 | 15 % |
| 4 | 8 à 16 | ×1,75 | 20 % |
| 5 | 10 à 20 | ×2 | 25 % |

  Les Coureurs font toujours 30 % des lutins, les Traqueurs le reste.
- Boss « Chef des lutins » : il reprend le modèle du Colosse à l'échelle 1,5 (environ 2,9 blocs), il est lumineux, il a 120 PV et 8 de dégâts de base, et une barre de boss rouge s'affiche pour tous les joueurs. Il arrive avec une escorte égale à la moitié de l'effectif de la vague 5 du tier.
- Le réglage « effectif par vague » a été retiré : c'est le tier qui le fixe.
- Commande `/lutins-admin` (l'ancienne `/lutins admin` marche toujours). Elle est accessible aux opérateurs, aux joueurs ayant `lutins.admin` et aux UUID listés dans `administrateurs` du `config.yml`. Aucune permission n'est imposée dans `plugin.yml`, pour ne pas bloquer les administrateurs ajoutés par UUID.
- Le tableau en haut à droite a une 7e ligne `T1 VAGUE 3/6`, avec `BOSS` en rouge pendant la vague du boss. La petite police du pack a reçu les glyphes `B` et `/` et une hauteur supplémentaire (`h106`). Les joueurs qui ont le pack public 1.1.0 ne voient pas cette ligne.

Le test en jeu a montré la progression jusqu'à T2 V4 et le boss du tier 1 tué en 28 secondes.

### 3. Arrêt, pause, barre de PV et recul du boss (version 1.3.0, suite)

- Menu : deux boutons séparés.
  - « Arrêter les vagues » rappelle tous les lutins de la vague. La vague en cours n'est pas comptée et sera rejouée. « Relancer les vagues » repart sur un répit complet.
  - « Suspendre » fige le décompte et les lutins sur place (ils restent présents mais ne bougent plus). « Reprendre » les fait repartir là où ils étaient.
- Chaque lutin a une barre de PV au-dessus de la tête (10 carrés verts, jaunes puis rouges, suivis des PV restants). Elle est mise à jour à chaque dégât et à chaque soin. Comme la barre fait partie du nom, les messages de mort des joueurs sont réécrits (« X a été tué par un lutin traqueur »).
- Le boss n'a plus de résistance au recul (elle était de 0,8, d'où l'absence de recul signalée).
- Correction d'affichage : le multiplicateur ×1,25 s'affichait « ×1,3 ».

Hitbox : elles suivent l'attribut `SCALE` appliqué au zombie de base (0,6 × 1,95 bloc). Le modèle et la hitbox sont mis à l'échelle ensemble. Ces valeurs sont calculées et n'ont pas été mesurées en jeu.

| Lutin | Échelle | Largeur | Hauteur |
| --- | --- | --- | --- |
| Coureur | 0,79 | 0,47 | 1,54 |
| Traqueur | 0,93 | 0,56 | 1,81 |
| Colosse | 1,11 | 0,67 | 2,16 |
| Chef (boss) | 1,5 | 0,90 | 2,93 |

### 4. Nouveaux lutins et boss final (version 1.4.0)

- Cinq nouveaux types de lutins, plus le boss final. Les skins sont créés par `tools/skins.py`, qui recolore les trois skins d'origine (mêmes pixels, même style). `tools/apercu.py` produit une vue de face des huit modèles (`dist/apercu-lutins.png`). Ces deux scripts n'ont besoin que de Python, sans bibliothèque externe (`tools/minipng.py` lit et écrit les PNG).

| Lutin | Base | Skin tiré de | Arrive au tier | Comportement |
| --- | --- | --- | --- | --- |
| Lutin de glace | squelette | Traqueur, en bleu glacé | 2 | Garde ses distances, lance une fiole toutes les 3 s environ : lenteur (60 %), poison (20 %), dégâts instantanés (20 %). Lenteur II dès le tier 3, dégâts II au tier 4. |
| Artificier | squelette | Coureur, en jaune et rouge | 3 | Garde ses distances, lance un cadeau toutes les 3,5 s environ. Explosion faible sans dégât aux blocs, puis les blocs fragiles proches cassent. |
| Voleur | zombie | Coureur, en noir et or | 3 | Au premier coup qui blesse, prend l'objet tenu en main, gagne Vitesse II et s'enfuit. L'objet tombe à sa mort, il est perdu si le voleur se retire. |
| Démolisseur | zombie | Colosse, en orange et gris | 4 | Chaque seconde, casse un bloc fragile devant lui en direction de sa cible. Tient une hache d'apparence (un bâton, donc sans bonus de dégâts). |
| Bonhomme de neige | golem de neige du jeu | aucun | 4 | Ne vise que les joueurs, ses boules de neige font les dégâts réglés dans le menu. Ne fond ni sous la pluie ni en biome chaud. |
| Père Noël corrompu | zombie | Colosse, en rouge, barbe blanche | boss du tier 5 | Remplace le Chef à la vague 5-6. Appelle deux Coureurs toutes les 15 s, ils rejoignent la vague. |

- Les lanceurs sont des squelettes pour profiter de leur IA de tir (distance et esquive). Leur arc est affiché comme un cadeau ou une fiole, et le plugin remplace la flèche au moment du tir.
- Répartition par tier : Coureur 30, Traqueur 40, Colosse 15, glace 12, Artificier 10, Voleur 8, Démolisseur 8, Bonhomme 8 (poids relatifs, seulement parmi les types déjà arrivés). La table est dans `Progression.TYPES`, `FROM` et `WEIGHT`.
- Le Traqueur n'inflige plus de lenteur : il devient le « Lutin vert » à attaque classique, et la lenteur passe au Lutin de glace.
- Les lutins ne se blessent plus entre eux (explosions, fioles, boules de neige), et les fioles du Lutin de glace n'affectent pas les autres lutins.
- Le tableau en haut à droite garde ses trois lignes (Coureur, Traqueur, Colosse). Les autres types comptent dans le total.
- Menu `/lutins-admin` : les PV et dégâts des dix types sont sur la 5e ligne (les huit lutins puis le Chef), et le Père Noël sous le bouton « Lancer maintenant ». Chaque fiche indique le tier d'arrivée.
- Fichiers de langue `assets/noel/lang` non mis à jour (ils ne servent pas aux noms affichés).

### 5. Release publique v1.4.0

Décision de l'utilisateur : publier la 1.4.0 en release GitHub, pour tester depuis un autre PC du réseau (et pour l'hôte du serveur des enfants).

- Les joueurs qui ne sont pas sur le PC serveur reçoivent le pack depuis la release de la version installée : `https://github.com/fabmtx34/la-nuit-des-lutins/releases/download/v<version du plugin>/lutins.zip`. Le pack de la release est le même fichier que celui intégré au JAR, donc une seule empreinte SHA-1 sert aux deux.
- Conséquence : chaque nouvelle version du plugin doit avoir sa release GitHub avec `lutins.zip`, sinon les autres PC ne reçoivent aucun pack.
- L'ancien affichage de secours (pack 1.1.0, réglage `/lutins hud largeur hauteur échelle`) est supprimé : tout le monde a le tableau complet ancré en haut à droite.
- Release publiée le 20 décembre 2026 : https://github.com/fabmtx34/la-nuit-des-lutins/releases/tag/v1.4.0 (tag `v1.4.0`, commit `b9afe81`), avec `Lutins-Paper-1.4.0.jar` et `lutins.zip`. Les fichiers téléchargés depuis GitHub ont la même empreinte que ceux de `dist/` (pack SHA-1 `e74fd77adf935aa972a081a76d13f845ddeeb087`).
- Le serveur de test a été redémarré avec ce JAR à 12:48.

### 6. Tableau par vague, aperçu en créatif, test pour les administrateurs (version 1.4.1)

Demandes de l'utilisateur : le tableau ne montrait que les trois premiers lutins ; il ne veut plus le nombre d'apparus, seulement les lutins en vie et morts de la vague en cours ; il veut voir à quoi ressemblent les lutins depuis le menu admin en mode créatif ; `/lutins test` ne marchait pas pour lui.

- Tableau : colonnes « EN VIE » et « MORTS » de la vague en cours (les compteurs repartent à zéro au début de chaque vague ; pendant le répit, le tableau garde le bilan de la dernière vague). Lignes affichées : les types arrivés au tier en cours, le boss pendant une vague de boss, et tout type présent dans la vague (par exemple les Coureurs appelés par le Père Noël). Au maximum 13 lignes.
- Le tableau a désormais une ligne par police `noel:h46` à `noel:h166` (polices `h46` à `h96` ajoutées), deux nouveaux glyphes `F` et `M`, et quatre nouvelles couleurs autorisées par le shader de texte : glace `0x7fd3fe`, voleur `0xc1bfd2`, démolisseur `0xff9b3d`, artificier `0xfff25c`. Le Bonhomme est en blanc, le Chef en violet, le Père Noël en rouge.
- `font.ps1` reste la description de la police, mais les fichiers ont été générés avec un script Python équivalent : Windows PowerShell 5.1 réécrit mal `shift.json`.
- Menu `/lutins-admin` : bouton « Aperçu des lutins » (case 47), affiché seulement en mode créatif. Il fait apparaître les dix lutins en ligne à 7 blocs devant le joueur, tournés vers lui, immobiles, invulnérables, non comptés dans les statistiques, retirés après 60 s.
- `/lutins test` accepte maintenant les administrateurs de la liste `administrateurs` de la configuration, comme le menu (avant : opérateurs seulement, et la liste des opérateurs du serveur de test est vide).

### 7. Licences et mention de l'IA

Décision de l'utilisateur (20 décembre 2026) : code réutilisable et modifiable par tous, usage commercial interdit, et mention que le projet est généré par IA.

- Code (`src/`, `tests/`, `tools/`, `resources/`, scripts, shaders) : PolyForm Noncommercial 1.0.0, texte officiel dans `LICENSE-CODE.md`.
- Skins, textures, modèles, police (`assets/noel/`, `pack.mcmeta`) : CC BY-NC-SA 4.0, texte officiel dans `LICENSE-ASSETS.txt`.
- `LICENSE.md` résume les deux licences, porte la ligne `Required Notice: Copyright 2026 fabmtx34` et la mention de création assistée par IA (ChatGPT et Codex, puis Claude). Le README renvoie vers ce fichier.
- Ces licences interdisent l'usage commercial : le projet n'est donc pas « open source » au sens de l'OSI, mais « source disponible ».
- Les releases v1.4.0 et v1.4.1 ont été publiées avant l'ajout des licences et n'en contiennent pas de copie.

## Construire et installer en local

Depuis `D:\IA\Minecraft\la-nuit-des-lutins` :

```powershell
./build.ps1 -PaperHome D:\IA\Minecraft\essai-paper -JdkBin D:\IA\Minecraft\.build\jdk-25.0.5.1\bin
```

Le script produit `dist/Lutins-Paper-1.4.0.jar` et `dist/lutins.zip`. Avec `-PaperHome` pointé sur le serveur de test, il utilise ses bibliothèques au lieu de télécharger Paper.

Installation : arrêter le serveur avec `essai-paper/Arreter.cmd` (il crée `arret.demande`, et `lancer.ps1` envoie alors `stop`), copier le JAR dans `essai-paper/plugins` en retirant l'ancienne version du plugin, puis relancer `essai-paper/lancer.ps1`.

Tests :

```powershell
javac -d .build/tests src/WaveClock.java src/Progression.java tests/ClockTest.java tests/ProgressionTest.java
java -ea -cp .build/tests noel.ClockTest
java -ea -cp .build/tests noel.ProgressionTest
```

Les erreurs `oshi` au démarrage du serveur (compteurs de performance Windows) n'ont aucun lien avec le plugin.

## État au 20 décembre 2026

- Version 1.4.1 publiée (https://github.com/fabmtx34/la-nuit-des-lutins/releases/tag/v1.4.1, commit `3fa797c`) et installée sur le serveur de test le 20 décembre 2026 à 12:56, progression à T2 V5.
- Le 20 décembre 2026, à la demande de l'utilisateur, tout le travail (y compris les versions 1.2.x de ChatGPT restées non commitées) a été commité et poussé sur `main` (commit `b06c66d`). La release v1.4.0 a été publiée ensuite (voir la section 5).
- À vérifier en jeu : la barre de PV au-dessus des lutins, les boutons Arrêter et Suspendre, le recul du boss, le rendu des glyphes `B` et `/`, et tous les comportements de la 1.4.0 (aucun n'a encore été vu en jeu).

## Décisions pour les nouveaux lutins (20 décembre 2026)

- Le Colosse violet est conservé comme lutin costaud qui repousse. Le Lutin voleur aura une autre couleur.
- Les cadeaux explosifs de l'artificier et le démolisseur ne cassent que des blocs fragiles (planches, bûches, terre, verre, portes, barrières, laine). La pierre, les minerais et les coffres restent intacts.
- Le Lutin voleur prend l'objet que le joueur tient en main, s'enfuit, et le lâche quand on le tue. S'il se retire en fin de vague, l'objet est perdu.
- Le Bonhomme de neige maléfique garde l'apparence du golem de neige du jeu (le jeu ne permet pas de l'habiller sans mod côté joueur). Ses boules de neige blessent.
- Le Lutin de glace se comporte comme la sorcière du jeu : il garde ses distances et lance des fioles, surtout de lenteur.

## Liste de départ des créatures (toutes ajoutées en 1.4.0)

Liste prévue au départ, avec le lien vers les types du plugin : Lutin vert = Traqueur, Lutin rouge = Coureur.

| Créature | Comportement |
| --- | --- |
| Lutin vert | Attaque classique en groupe |
| Lutin rouge | Rapide et agressif |
| Lutin artificier | Lance des cadeaux explosifs |
| Lutin de glace | Comme la sorcière du jeu de base : garde ses distances et lance des fioles, surtout de lenteur (décision du 20 décembre 2026) |
| Lutin voleur | Dérobe des objets |
| Lutin démolisseur | Détruit les barricades |
| Bonhomme de neige maléfique | Attaque à distance |
| Père Noël corrompu | Boss final |
