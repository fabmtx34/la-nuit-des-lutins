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
javac -d .build/tests src/WaveClock.java src/Progression.java src/Horde.java tests/ClockTest.java tests/ProgressionTest.java tests/HordeTest.java
java -ea -cp .build/tests noel.ClockTest
java -ea -cp .build/tests noel.ProgressionTest
java -ea -cp .build/tests noel.HordeTest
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

## 21 décembre 2026 — reprise dans Codex, versions 1.4.2 à 1.5.2

Développement local poursuivi après le travail de Claude. La carte et la progression ont été conservées. Les décisions ci-dessous remplacent les anciennes décisions concernant le Voleur, les commandes et les essais.

### Fonctionnalités et décisions

| Version | Changements |
| --- | --- |
| 1.4.2 | Le Voleur devient l'Assassin. Conservation de la tenue noire et or et de l'identifiant interne stable `voleur` (sauvegardes, configuration, statistiques et textures). Suppression du vol, de la fuite avec l'objet et de la perte d'objet. 12 PV, 7 dégâts, déplacement 0,37. |
| 1.4.3 | Assassin invisible et silencieux dès son apparition, équipement, nom et barre de PV masqués. Réapparition à la première attaque réussie ; il reste visible ensuite. |
| 1.4.4 | Aperçu interactif : dix créatures alignées, clic droit pour activer une seule créature, passage du testeur en survie. La sélection suivante retire la créature active et ses renforts. Essais exclus des statistiques de vague. |
| 1.4.5 | Lors du clic sur l'Assassin de test, déplacement à 16 blocs environ sur terrain accessible avant invisibilité, afin de laisser une vraie phase d'approche. Messages et journal de la révélation. |
| 1.4.6–1.4.7 | Simplification : `/lutins` ouvre directement l'administration, `/lutins reset-test` ou bouton Terminer retire les créatures et projectiles de test, revient en créatif, sans recréer automatiquement le rang. `/lutins hud [on ou off]` contrôle le tableau. Retrait de l'ancien affichage de statistiques dans le chat, de `/lutins-admin`, de `/lutins admin` et de `/lutins test`. |
| 1.4.8 | Deux dagues en acier, garde dorée et manche sombre, modèle personnalisé plus court, une par main. |
| 1.4.9–1.4.10 | Objectif de mêlée dédié, alternance main droite/gauche et attaque native Minecraft (dégâts configurables, protections normales). L'Assassin a finalement une cadence de 75 % du lutin classique, soit 27 ticks (1,35 s) par coup et 7 PV de base par coup. |
| 1.5.0 | Armes personnalisées pour tous les types et comportements associés. Création des textures pixel art et des modèles avec `tools/armes.ps1`. |
| 1.5.1 | Armure de test turquoise (bouton du menu). Le plastron précédent est placé dans l'inventaire si une case est disponible. L'armure annule les dégâts uniquement pour un administrateur pendant son aperçu. Les dégâts avant annulation sont journalisés et affichés ; un coup annulé par l'armure révèle quand même l'Assassin. Les attaques des mobs restent inchangées. |
| 1.5.2 | Animation d'estoc STAB sur les deux dagues, huit ticks, main alternée. Objectif de combat à distance dédié pour l'Artificier, le Lutin de glace et le Bonhomme de neige : approche, recul avec recherche de chemin et maintien de la distance. Journal des dégâts reçus et PV restants des créatures testées. Durée de l'aperçu portée à dix minutes, retour en créatif à son expiration. |

### Armes et comportements actuels

| Type | Arme | Comportement |
| --- | --- | --- |
| Coureur | Deux sucres d'orge | Attaques alternées, 14 ticks |
| Traqueur | Épée dentelée | Mêlée standard |
| Colosse | Marteau de Noël | Coup lourd, 32 ticks, recul |
| Lutin de glace | Bâton de glace | Maintient 5–9 blocs, projectiles de potion glacés toutes les 60 ticks, effets existants |
| Artificier | Cadeau 3D rouge et or lancé à la main | Maintient 7–11 blocs, recul à vitesse réduite (0,72 fois sa vitesse de navigation), lance toutes les 70 ticks |
| Assassin | Deux dagues | Approche invisible et silencieuse, estoc alterné ; 27 ticks |
| Démolisseur | Masse de démolition | Mêlée standard et destruction des blocs fragiles |
| Bonhomme de neige | Boules de glace | Maintient 5–9 blocs, lance toutes les 20 ticks. Le modèle vanilla ne représente pas les objets dans ses branches |
| Chef | Grande hache | 30 ticks, attaque de zone à demi-dégâts sur les autres joueurs proches |
| Père Noël corrompu | Sceptre de Noël | Projectiles magiques à distance (60 % des dégâts de base mis à l'échelle), invocation de deux Coureurs toutes les 15 s |

Le pack utilise des sélecteurs de modèles basés sur les données personnalisées d'objets, avec un modèle vanilla de secours. Les armes sont des accessoires lorsque nécessaire, afin que leurs attributs vanilla ne s'additionnent pas aux dégâts réglés par le plugin. Les polices et shaders sont conservés.

### Résultats des essais et équilibrage en attente

Les essais individuels ont confirmé les dégâts bloqués, la furtivité de l'Assassin, ses attaques successives et le fonctionnement du menu. Les essais de 08:25 à 08:30 ont mesuré les DPS suivants au tier 3 (PV par seconde, entre les coups, après les éventuelles protections du joueur).

| Type | DPS observé |
| --- | ---: |
| Coureur | 3,50 |
| Traqueur | 3,46 |
| Colosse | 3,02 |
| Lutin de glace | 0,75 |
| Artificier | 1,03 |
| Assassin | 4,69 |
| Démolisseur | 5,44 |
| Bonhomme de neige | 2,38 |
| Chef | 2,80 |
| Père Noël + ses renforts | 11,18 |

Ces mesures sont exploratoires. Les attaques à distance, le poison, les déplacements, les protections portées et les invocations ne rendent pas le test strictement reproductible. La protection de test annule l'événement de dégâts, ce qui peut modifier la cadence réellement observée en combat ordinaire. Le joueur a jugé cet essai insuffisamment représentatif pour équilibrer l'ensemble. Aucune augmentation ou réduction des dégâts de base n'a été appliquée sur la seule foi de ces mesures.

Pour la suite, prendre en compte la résistance (PV de base, armure éventuelle, mobilité), puis définir une méthode de comparaison reproductible. Le Coureur peut être fort en DPS s'il compense par sa faible résistance, mais l'utilisateur envisage de le placer sous le Traqueur et le Colosse. Le Bonhomme de neige et le Chef pourraient mériter une amélioration ; cela reste à décider. Le réglage des PV et dégâts est toujours disponible dans `/lutins`.

L'utilisateur a validé les nouvelles animations dans sa partie et demande de sauvegarder l'état actuel avant tout nouvel équilibrage.

### Reprendre le développement

- Serveur de test Paper 26.2, Java 25. Dossier `D:\IA\Minecraft\essai-paper`, port 25566, carte `noel-paper`, pack local sur 127.0.0.1:8127. À la dernière vérification, version 1.5.2, tier 3 vague 6, vagues arrêtées pour les essais.
- Dépôt de développement `D:\IA\Minecraft\la-nuit-des-lutins`. Construire avec `./build.ps1 -PaperHome D:/IA/Minecraft/essai-paper -JdkBin D:/IA/Minecraft/.build/jdk-25.0.5.1/bin`. Les fichiers sont `dist/Lutins-Paper-1.5.2.jar` et `dist/lutins.zip`.
- À chaque nouveau pack, fournir le JAR et le ZIP issus de la même compilation. L'option locale `pack-public-version: 1.4.1` est restée en place sur le serveur de test pour éviter la publication du pack pendant le développement. Désormais, supprimer cette option au prochain redémarrage si les autres PC doivent recevoir le pack public 1.5.2. Les clients locaux reçoivent le pack intégré le plus récent.
- Les commandes `/creatif` et `/survie` appartiennent au petit plugin local ModesTest ; elles ne sont pas incluses dans Lutins.
- Ne pas publier les sauvegardes, données de joueurs, journaux serveur, fichiers de connexion, caches ou anciennes versions compilées. Le journal de développement, les sources et les licences sont suivis par Git.

### Publication de la 1.5.2

La version correspond au plugin en service sur le serveur de test. La release publique regroupe le JAR, le pack de ressources correspondant et les trois fichiers de licence. Aucun équilibrage supplémentaire ne fait partie de cette publication.

- Release : https://github.com/fabmtx34/la-nuit-des-lutins/releases/tag/v1.5.2
- SHA-256 du JAR : 1D181BCFDA805B3A02382679A5192BAD70C0B0CC02CE45C8B233AE43E8F40AF5
- SHA-256 du pack : AA32E4F87FDA96568BE5EA2C889CC9C7AC1BAE3D2527251F46774370D834A80A

## 21 décembre 2026 — objectifs d'équilibrage validés avant simulation

L'utilisateur veut une simulation reproductible, individuelle et en horde, pour trouver les bonnes valeurs de PV, de dégâts, de cadence d'attaque et de vitesse de déplacement à chacun des cinq tiers. Le danger doit dépendre du rôle tactique, de la résistance, de la mobilité et des synergies entre les créatures. Le tableau suivant est la référence validée ; les valeurs numériques restent à déterminer.

| Créature | Classe | Rôle tactique | DPS souhaité | Résistance souhaitée | Vitesse d'attaque souhaitée | Vitesse de déplacement souhaitée |
| --- | --- | --- | --- | --- | --- | --- |
| Coureur | Éclaireur | Masse et harcèlement | Faible | Faible | Rapide | Très rapide |
| Traqueur | Fantassin | DPS régulier | Moyen à élevé | Moyenne | Normale | Normale |
| Colosse | Tank | Encaisse et désorganise | Élevé | Très élevée | Lente | Lente |
| Assassin | Assassin | Attaque surprise, DPS pur | Très élevé | Faible | Moyenne | Très rapide |
| Lutin de glace | Contrôleur | Debuffs, poison et ralentissement | Faible | Faible | Lente | Moyenne |
| Artificier | Artillerie | Dégâts à distance et de zone | Élevé | Faible | Lente | Moyenne |
| Bonhomme de neige | Tireur | Harcèlement continu à distance | Moyen | Moyenne | Rapide | Lente |
| Démolisseur | Briseur de défenses | Destruction et pression | Élevé | Élevée | Lente | Lente |
| Chef des lutins | Boss de mêlée | Tank et DPS de zone | Très élevé | Très élevée | Lente | Moyenne |
| Père Noël corrompu | Boss final | DPS magique et invocation | Extrême | Extrême | Moyenne | Moyenne |

Les Coureurs doivent être nombreux et peu dangereux individuellement : le danger vient de leur masse, de leur vitesse et de leur pression combinée. Les DPS purs infligent de forts dégâts sur une courte durée. Les attaques à distance, les dégâts sur la durée et les debuffs doivent inciter le joueur à prioriser ces ennemis et à aller les chercher. Le Colosse et le Chef protègent indirectement le reste de la horde en occupant le joueur. Le Démolisseur fragilise les défenses.

### Simulation à relancer

- Partir de la version 1.5.2, des dix rôles et des valeurs de base dans `src/Lutins.java`. Conserver les modifications de configuration du serveur de test comme scénario de référence distinct des valeurs par défaut.
- Simuler chaque créature isolément puis les compositions des vagues existantes, en utilisant les règles de `src/Progression.java` : cinq tiers de six vagues, boss en sixième vague, déverrouillage des types selon le tier, augmentation des PV et des dégâts de 25 % par tier.
- Comparer plusieurs profils de joueurs et situations : combat au corps à corps, poursuite des tireurs, esquive, équipement et taille du groupe. Intégrer le délai de frappe, la distance de combat, les soins éventuels, les effets de contrôle, le poison, les explosions, le recul et les renforts du Père Noël. Évaluer les PV, les coups pour tuer, le temps nécessaire pour tuer, le DPS individuel, la pression cumulée de la horde et les risques de défaite.
- Distinguer une simulation estimative d'un test réel dans Paper. La simulation ne doit pas prendre les DPS chronométrés avec l'armure de test pour des mesures exactes, notamment parce que celle-ci annule les dégâts et modifie les intervalles d'invulnérabilité.
- Proposer des valeurs de base et une table de progression par tier, les justifier par les résultats et relancer plusieurs fois les scénarios avec une graine contrôlée. Ne modifier le plugin qu'après validation de l'équilibrage proposé.

État de reprise : la simulation n'a pas encore été exécutée à la demande de l'utilisateur, qui privilégie la sauvegarde de ces décisions avant l'épuisement éventuel de son crédit. La version publique et celle du serveur restent la 1.5.2.

## 21 décembre — simulation d'équilibrage (en cours)

Construction d'un modèle déterministe en JavaScript, simulant des combats à pas de temps de 0,1 s. Il est séparé du serveur et n'applique aucune modification aux caractéristiques réelles. Deux jeux de paramètres distincts : configuration de référence 1.5.2 avec les PV actuellement réglés sur le serveur de test, puis proposition d'équilibrage respectant les rôles validés. Les PV et dégâts sont multipliés de 1 à 2 par tier ; les vitesses de mouvement et cadences restent constantes par tier, pour isoler l'effet de la progression. Les résultats distingueront les créatures verrouillées lors des duels théoriques et les compositions réellement autorisées en vague.

### Simulation — première passe numérique

L'exécution des duels et des 30 vagues (solo, duo et quatre joueurs) avec 160 répétitions par scénario confirme que l'équilibrage par créature ne suffit pas lorsqu'un gros effectif attaque simultanément. Les résultats provisoires de la variante avec effectifs adaptés montrent une amélioration, mais le boss final est encore difficile. La simulation suivante explore également le plafonnement des attaques simultanées, en gardant un nombre total croissant de créatures par vague. Ces variantes ne sont pas appliquées au serveur.
### Simulation — résultats finaux et état de reprise

Simulation terminée : 192 répétitions par scénario, graine fixe `0x1a5e2026`, 107 520 combats ou essais sur cible au total. Les dix créatures sont étudiées isolément aux cinq tiers (y compris les tiers théoriques où elles sont verrouillées). Les 30 vagues réelles sont comparées pour 1, 2 et 4 joueurs, avec quatre variantes et plusieurs profils de joueur. Une deuxième exécution a reproduit la même empreinte SHA-256 du résultat JSON : `F5ED8E249925E3A74C3B811899EF7A964ECB38EECCC8EB84768C69715EC4D6C2`.

Le [rapport complet](simulations/RAPPORT.md) contient les valeurs actuelles et proposées, les PV et dégâts par tier, les résultats individuels, les effectifs et les coefficients de boss. Les [duels](simulations/duels.csv) et [hordes](simulations/hordes.csv) détaillent chaque scénario. Les agrégations et profils sont conservés dans `simulations/all.json`. Reproduction : `node simulations/equilibrage.mjs all`, puis `node simulations/rapport.mjs`.

| Créature | PV T1 proposés | Dégâts T1 proposés | Vitesse | Intervalle d'attaque |
| --- | ---: | ---: | ---: | ---: |
| Coureur | 12 | 2 | 0,350 | 0,8 s |
| Traqueur | 24 | 4,5 | 0,270 | 1 s |
| Colosse | 48 | 8 | 0,210 | 1,6 s |
| Assassin | 12 | 8 | 0,370 | 1,35 s |
| Lutin de glace | 18 | 2 | 0,250 | 3 s |
| Artificier | 18 | 11 | 0,240 | 3,5 s |
| Bonhomme de neige | 30 | 4 | 0,220 | 1 s |
| Démolisseur | 42 | 7 | 0,220 | 1,4 s |
| Chef des lutins | 135 | 11 | 0,250 | 1,5 s |
| Père Noël corrompu | 300 | 12 | 0,250 | 1 s |

Multiplicateurs PV et dégâts T1 à T5 : 1 / 1,25 / 1,5 / 1,75 / 2. Pour Glace et Artificier, les dégâts indiquent un budget modélisé de potion et d'explosion qui demanderait une adaptation spécifique du code. Les vitesses et intervalles sont constants sur les cinq tiers.

La variante recommandée introduit des groupes successifs dans une même vague : effectif total à 28/50/80 % de la référence pour 1/2/4 joueurs, plafond simultané de 2/3/6 créatures, renfort au plus tôt après 3 secondes lorsque la moitié du groupe est éliminée. Les invocations du Père Noël respectent le plafond. Les coefficients spécifiques des boss par tier et effectif sont détaillés dans le rapport.

| Tier | Victoires vagues ordinaires solo / duo / 4 (référence) | Groupes successifs solo / duo / 4 | Boss solo / duo / 4 |
| --- | --- | --- | --- |
| T1 | 41,9 / 95,9 / 100 % | 100 / 100 / 100 % | 37,5 / 81,3 / 95,3 % |
| T2 | 3,8 / 45,9 / 99,1 % | 86,3 / 96,2 / 99,1 % | 43,8 / 68,8 / 89,1 % |
| T3 | 0 / 9,7 / 74,7 % | 65 / 82,8 / 94,7 % | 37,5 / 54,7 / 56,3 % |
| T4 | 0 / 6,6 / 68,1 % | 70,3 / 91,3 / 97,2 % | 40,6 / 51,6 / 71,9 % |
| T5 | 0 / 2,2 / 55,3 % | 57,8 / 91 / 95 % | 42,2 / 67,2 / 70,3 % |

Ces taux sont des estimations pour le profil standard du modèle. La navigation Minecraft réelle, les collisions, les obstacles, la tactique humaine, les ticks réseau et les particularités de Paper demanderont une validation en jeu. La progression n'est pas strictement monotone, notamment après le déverrouillage de nouveaux types de créatures et les ajustements des boss. La version 1.5.2 du plugin et le serveur de test demeurent au même état. Prochaine étape après validation par l'utilisateur : implémenter les valeurs et règles retenues, puis comparer aux tests réels en jeu.

## 21 décembre 2026 — application de l'équilibrage simulé (version 1.6.0, Claude Code)

Demande de l'utilisateur : appliquer les valeurs et règles de `simulations/RAPPORT.md` (variante « groupes successifs »), en respectant les rôles validés, puis installer sur le serveur de test. Travail en cours, détails ci-dessous mis à jour au fil de l'eau.

### État du code avant modification (1.5.2)

- Cadences de mêlée réglées par le plugin pour le Coureur (14 ticks), le Colosse (32), l'Assassin (27) et le Chef (30) seulement. Le Traqueur, le Démolisseur et le Père Noël gardaient l'attaque vanilla du zombie (20 ticks).
- Fiole de dégâts du Lutin de glace : potion vanilla de dégâts instantanés (6 PV, 12 au tier 4), indépendante du réglage de dégâts.
- Cadeau de l'Artificier : explosion vanilla de puissance 1,6 + 0,2 par tier, indépendante du réglage de dégâts.
- Vagues : tout l'effectif apparaît d'un coup, sans tenir compte du nombre de joueurs. Seules les invocations du Père Noël (2 Coureurs toutes les 15 s) arrivaient en cours de vague.

### Valeurs appliquées

Valeurs par défaut du code (`Role` dans `src/Lutins.java`), reprises du rapport sans modification. PV et dégâts au tier 1, multipliés par 1 / 1,25 / 1,5 / 1,75 / 2 selon le tier. Vitesse et cadence identiques à tous les tiers.

| Lutin | PV | Dégâts | Vitesse | Attaque |
| --- | ---: | ---: | ---: | ---: |
| Coureur | 12 | 2 | 0,35 | 16 ticks (0,8 s) |
| Traqueur | 24 | 4,5 | 0,27 | 20 ticks (1 s) |
| Colosse | 48 | 8 | 0,21 | 32 ticks (1,6 s) |
| Lutin de glace | 18 | 2 | 0,25 | 60 ticks (3 s) |
| Artificier | 18 | 11 | 0,24 | 70 ticks (3,5 s) |
| Assassin | 12 | 8 | 0,37 | 27 ticks (1,35 s) |
| Démolisseur | 42 | 7 | 0,22 | 28 ticks (1,4 s) |
| Bonhomme de neige | 30 | 4 | 0,22 | 20 ticks (1 s) |
| Chef des lutins | 135 | 11 | 0,25 | 30 ticks (1,5 s) |
| Père Noël corrompu | 300 | 12 | 0,25 | 20 ticks (1 s) |

- La cadence est maintenant un champ de `Role` (`attack`, en ticks). Tous les lutins de mêlée (Coureur, Traqueur, Colosse, Assassin, Démolisseur, Chef, Père Noël) passent par l'objectif de mêlée du plugin ; le Traqueur, le Démolisseur et le Père Noël n'utilisent plus l'attaque vanilla. Les lanceurs utilisent la même valeur entre deux tirs.
- Le réglage de dégâts du menu pilote désormais aussi :
  - la fiole de dégâts du Lutin de glace (tirage à 20 %, inchangé) : dégâts magiques égaux au double des dégâts du lutin, armure ignorée, pleins sur un coup direct et décroissants jusqu'à 4 blocs. Soit 4 PV au tier 1 et 8 au tier 5, au lieu de 6 puis 12 avec la potion vanilla. La lenteur (60 %) et le poison (20 %) ne changent pas ;
  - l'explosion du cadeau de l'Artificier : plus d'explosion vanilla. Effet visuel et sonore, puis dégâts d'explosion (armure et protection contre les explosions comptées) de 110 % des dégâts au centre à 55 % à 3 blocs. Le joueur touché (ou le plus proche) prend le plein montant, les autres joueurs dans le rayon la moitié, comme dans le modèle. Légère poussée. Les blocs fragiles cassent toujours dans un rayon de 1.
- Les surcharges du serveur de test (`lutins.coureur.pv: 12`, `lutins.traqueur.pv: 24`) sont égales aux nouvelles valeurs et ont été laissées.

### Hordes : groupes successifs

Nouvelle classe pure `src/Horde.java`, testée par `tests/HordeTest.java` (le test vérifie les tableaux du rapport et rejoue les 30 vagues pour 1 à 6 joueurs).

- Nombre de joueurs : joueurs en survie ou aventure, pack chargé, au début de la vague. Il reste fixe jusqu'à la fin de la vague.
- Effectif total de la vague : effectif de référence de `Progression.size()` × 28 % (1 joueur), 50 % (2), 65 % (3), 80 % (4), puis +10 points par joueur au-delà de 4, plafonné à 100 %. Arrondi, au moins 1. Le boss s'ajoute en vague 6.
- Lutins en vie en même temps (boss et invocations compris) : 2 (1 joueur), 3 (2), 5 (3), 6 (4), puis 1,5 par joueur arrondi.
- Renfort : quand au plus la moitié du plafond est en vie et au moins 3 secondes de combat après le groupe précédent, le plugin complète jusqu'au plafond autour d'un combattant au hasard (24 à 36 blocs, comme les autres apparitions). Un lutin sans emplacement libre attend le groupe suivant. La vague n'est finie qu'une fois les renforts épuisés ; le rappel en fin de durée maximale supprime aussi les renforts restants.
- Le boss arrive dans le premier groupe. Les invocations du Père Noël ne dépassent pas le plafond (0 à 2 Coureurs selon la place libre).
- Tableau : une ligne « RENFORTS » indique les lutins encore à venir (police `noel:h36` ajoutée, le tableau peut faire 14 lignes). Annonce et journal du serveur donnent le total, le premier groupe, le plafond et chaque renfort.
- Menu : la fiche de la vague donne les effectifs pour 1, 2 et 4 joueurs ; chaque fiche de lutin donne sa cadence et sa vitesse.

Effectif total (plafond simultané) obtenu, boss compris en vague 6 :

| Vague | 1 joueur | 2 joueurs | 3 joueurs | 4 joueurs | 6 joueurs |
|---|---:|---:|---:|---:|---:|
| T1 V1 | 1 (2) | 1 (3) | 1 (5) | 2 (6) | 2 (9) |
| T1 V5 | 1 (2) | 2 (3) | 3 (5) | 3 (6) | 4 (9) |
| T1 V6 (boss) | 2 (2) | 2 (3) | 2 (5) | 3 (6) | 3 (9) |
| T2 V5 | 2 (2) | 4 (3) | 5 (5) | 6 (6) | 8 (9) |
| T2 V6 (boss) | 2 (2) | 3 (3) | 4 (5) | 4 (6) | 5 (9) |
| T3 V5 | 3 (2) | 6 (3) | 8 (5) | 10 (6) | 12 (9) |
| T3 V6 (boss) | 3 (2) | 4 (3) | 5 (5) | 6 (6) | 7 (9) |
| T4 V5 | 4 (2) | 8 (3) | 10 (5) | 13 (6) | 16 (9) |
| T4 V6 (boss) | 3 (2) | 5 (3) | 6 (5) | 7 (6) | 9 (9) |
| T5 V5 | 6 (2) | 10 (3) | 13 (5) | 16 (6) | 20 (9) |
| T5 V6 (boss) | 4 (2) | 6 (3) | 8 (5) | 9 (6) | 11 (9) |

La table complète des 30 vagues s'obtient avec `java -ea -cp .build/tests noel.HordeTest table`.

### Boss adaptés au nombre de joueurs

Coefficients du rapport appliqués aux PV et dégâts du boss, après le multiplicateur du tier (dégâts de mêlée, attaque de zone du Chef et projectiles du Père Noël compris). La barre de vie et le journal du serveur donnent les valeurs obtenues.

| Boss | 1 joueur | 2 joueurs | 3 joueurs* | 4 joueurs | 6 joueurs* |
| --- | --- | --- | --- | --- | --- |
| Chef T1, T2, T4 (PV / dégâts) | ×0,30 / ×0,65 | ×0,50 / ×0,75 | ×0,675 / ×0,825 | ×0,85 / ×0,90 | ×1 / ×1 |
| Chef T3 | ×0,24 / ×0,50 | ×0,45 / ×0,65 | ×0,65 / ×0,775 | ×0,85 / ×0,90 | ×1 / ×1 |
| Père Noël T5 | ×0,16 / ×0,40 | ×0,32 / ×0,55 | ×0,46 / ×0,64 | ×0,60 / ×0,73 | ×0,80 / ×0,83 |

\* Non simulés : 3 joueurs est la moyenne de 2 et 4 ; au-delà de 4, +0,10 par joueur pour les PV et +0,05 pour les dégâts, plafonnés à ×1.

### Choix faits sans simulation (à valider en jeu)

- Effectifs, plafonds et coefficients de boss pour 3 joueurs et pour plus de 4 joueurs (interpolation ou extrapolation, voir plus haut).
- Forme exacte de la décroissance des dégâts de fiole (comme le jeu : 1 − distance/4) et d'explosion (110 % → 55 % sur 3 blocs).
- Les renforts apparaissent à 24-36 blocs : il leur faut plusieurs secondes pour rejoindre le combat, ce que le modèle ne compte pas. Les vagues en plusieurs groupes peuvent donc durer plus longtemps que prévu ; la durée maximale du combat (90 s sur le serveur de test) peut devenir trop courte aux tiers 4 et 5.
- La fiole de dégâts du Lutin de glace est plus faible qu'en 1.5.2 (4 PV au lieu de 6 au tier 1, 8 au lieu de 12 au tier 4+) : c'est la valeur du rapport.

### Vérifications

- Tests : `ClockTest`, `ProgressionTest` et le nouveau `HordeTest` passent. `HordeTest` retrouve exactement les effectifs et coefficients du rapport pour 1, 2 et 4 joueurs, vérifie que le plafond n'est jamais dépassé et que tous les lutins prévus finissent par venir.
- Compilation de `Lutins-Paper-1.6.0.jar` et du pack, installation sur le serveur de test le 21 décembre 2026 à 09:14 (JAR 1.5.2 retiré). Le plugin démarre sans erreur (« Lutins actifs sur noel-paper … T3 • Vague 6/6 • Boss | Record T3 V6 ») et le pack servi en local est identique à `dist/lutins.zip`.
- Rien n'a encore été joué avec la 1.6.0. Aucun combat réel n'a donc encore été comparé aux simulations.
- Le serveur garde `vagues-arretees: true` et `pack-public-version: 1.4.1` : les autres PC du réseau reçoivent toujours l'ancien pack public, sans la police `h36` ni les armes. Pas de release 1.6.0.

### À tester en jeu

1. Solo, puis à deux : vérifier l'effectif annoncé, le plafond de lutins en vie, l'arrivée des renforts et la ligne « RENFORTS » du tableau.
2. Lutin de glace : fiole de dégâts (environ 6 PV au tier 3, armure ignorée), lenteur et poison.
3. Artificier : explosion sans dégâts de bloc hors blocs fragiles, dégâts plus forts au centre, moitié pour un second joueur proche.
4. Cadences : le Traqueur, le Démolisseur et le Père Noël ont maintenant une cadence réglée par le plugin ; vérifier qu'ils attaquent et se déplacent normalement.
5. Boss T3 V6 (vague en cours) : PV et dégâts adaptés au nombre de joueurs (le journal du serveur affiche les valeurs).
6. Durée des vagues aux tiers 4 et 5 avec les renforts.

## 21 décembre 2026 — banc d'essai automatique (Claude Code)

Le banc d'essai fait combattre les vrais lutins du plugin, avec leur IA, contre des bots scriptés. Il tourne sans joueur connecté, dans un monde plat séparé nommé `banc-essai`. Les combats suivent les mêmes règles que le jeu : effectifs `Horde.total`, plafond, renforts, boss adapté au nombre de joueurs, invocations du Père Noël dans la limite du plafond. Le banc ne touche ni à la progression, ni au record, ni aux statistiques du serveur. Le code est dans `src/Banc.java`.

### Commandes (administrateurs des lutins, ou console)

- `/lutins banc lancer [debutant|standard|experimente] [j=1,2,4] [t=1-5] [v=1-6] [r=2] [horde=…] [recul=…] [parade]` : lance une campagne. Valeurs par défaut : profil standard, 1, 2 et 4 bots, tiers 1 à 5, vagues 1 à 6, 2 essais par scénario.
- `/lutins banc voir` passe le joueur en spectateur au-dessus de l'arène, avec un panneau latéral et une barre de progression. `/lutins banc retour` le ramène à sa position et dans son mode de jeu.
- `/lutins banc vitesse 1-10` change la vitesse de tout le serveur (×4 tient sans problème : 90 s de jeu en 23 s). Elle revient à ×1 en fin de campagne.
- `/lutins banc arreter` et `/lutins banc etat`.
- Tableau de bord web : `http://127.0.0.1:8127/banc` (combat en cours, bots, boss, lutins par type, progression, résultats par tier et nombre de bots comparés au rapport de simulation). Données brutes : `/banc.json` et `/banc.csv`. Chaque campagne écrit aussi un CSV dans `plugins/Lutins/banc/`.

### Les bots

Ce sont des entités `Mannequin` pilotées à chaque tick d'après les profils de `simulations/equilibrage.mjs` :
- armure et robustesse par tier, Protection répartie sur les pièces, épée, bouclier (blocage aléatoire, 42 % pour le profil standard, sauf magie et poison) ;
- frappe toutes les 0,85 s à 3 blocs au plus, précision 86 %, 12 % de critiques à ×1,5 ;
- priorité de cible du modèle (tireurs d'abord, bonus au plus proche, l'Assassin caché n'est pas vu) ;
- potions de soin (+6 PV sous 8 PV, 6 s entre deux), régénération naturelle avec budget, retraite courte quand 3 lutins sont collés ou sous 8 PV.

Les bots tapent avec la mécanique du jeu (`damage(…, bot)`) : leurs coups repoussent donc les lutins comme ceux d'un joueur.

### Réglages nécessaires sur le serveur de test

- `spigot.yml` : section `world-settings.banc-essai` avec `entity-activation-range` à 0, pour que les entités du banc restent actives sans joueur proche. Sauvegarde de l'original dans le dossier temporaire de la session Claude.
- `pause-when-empty-seconds=60` dans `server.properties` gelait les mondes une minute après le départ du dernier joueur, alors que le minuteur du plugin continuait : les combats finissaient en « temps écoulé » sans un coup. Le banc met ce réglage à 0 pendant une campagne et le rétablit à la fin (vérifié : il revient à 60).
- `lancer.ps1` lit maintenant `commandes.txt` chaque seconde et envoie chaque ligne à la console du serveur. C'est ainsi qu'une campagne se lance sans être connecté.

### Résultats de la première campagne (270 combats, profil standard, 3 essais par case)

Vagues ordinaires : très proches des simulations. Taux de victoire du banc contre simulation, en solo / à deux / à quatre :

| Tier | Banc | Simulation |
|---|---|---|
| 1 | 100 / 100 / 100 | 100 / 100 / 100 |
| 2 | 93 / 100 / 100 | 86 / 96 / 99 |
| 3 | 67 / 93 / 93 | 65 / 83 / 95 |
| 4 | 80 / 93 / 93 | 70 / 91 / 97 |
| 5 | 93 / 93 / 100 | 58 / 91 / 95 |

Boss : les bots ont gagné les 42 combats, contre 37 à 95 % prévus. Les compteurs ajoutés ensuite montrent la cause : en 20 à 40 s, le boss ne porte que 0 à 16 coups, alors que le modèle suppose un coup toutes les 1,5 s. Sans résistance au recul, chaque coup d'épée le repousse et il passe son temps à revenir. La simulation ne modélise pas ce recul.

### Essais courts et décisions

- Recul du boss (16 combats par valeur, tiers 2 et 4, 1 et 2 bots). Victoires des bots en solo T2 / à deux T2 / solo T4 / à deux T4 : sans résistance 100 / 75 / 100 / 100 ; résistance 0,5 : 25 / 75 / 75 / 100 ; résistance 0,8 : 50 / 75 / 50 / 100 (simulation : 44 / 69 / 41 / 52). Avec 4 essais par case, l'écart entre 0,5 et 0,8 n'est pas significatif.
- Décision de l'utilisateur : un lutin normal recule à 100 %, un tank (Colosse, Démolisseur) à 75 % (résistance 0,25), un boss à 50 % (résistance 0,5). Appliqué dans `dress` (`Lutins.java`). L'ancienne valeur 0,8 avait été retirée parce qu'on ne voyait plus le boss reculer ; 0,5 garde un recul visible.
- Parade (option `parade` du banc, pas encore dans le jeu) : le Colosse et le Démolisseur parent 15 % des coups des bots, le boss 25 %.
- Horde « en paquets » (option `horde=` du banc, pas encore dans le jeu), demandée parce que les renforts arrivent au compte-gouttes et que les bots se suivent et tuent les lutins un par un :
  - poids par rôle sous le plafond : `paquets` (Coureur 0,5, autres 1), `paquets-gros` (Coureur 0,5, Colosse et Démolisseur 1,25), `paquets-masse` (Coureur 0,25, Colosse et Démolisseur 1,5) ;
  - le groupe suivant arrive quand il reste au plus un tiers du plafond occupé (au lieu de la moitié) ;
  - le groupe se répartit en paquets venus de deux ou trois directions éloignées (au lieu d'un seul point à ±4 blocs).
  - Au tier 3 (vagues 2 et 4), les variantes ne changent presque rien : en solo ces vagues ne comptent que 2 ou 3 lutins. Un essai sur la vague 5 du tier 5 est en cours.
- Les lutins ne brûlent plus au soleil : l'Assassin invisible arrivait en flammes (le banc est figé à midi). Événement `EntityCombustEvent` annulé pour les lutins, sauf feu venant d'un bloc ou d'une entité.

- Recul appliqué au jeu, essai de 16 combats de boss (tiers 2 et 4, 1 et 2 bots), victoires en solo T2 / à deux T2 / solo T4 / à deux T4 : sans parade 25 / 50 / 50 / 100 ; avec parade 25 / 50 / 75 / 75 (simulation 44 / 69 / 41 / 52). Avec 4 combats par case, la parade ne change rien de mesurable.
- Essai tier 5 vague 5 (1, 2 et 4 bots, 6 combats chacun), victoires en solo / à deux / à quatre : horde du jeu 100 / 100 / 100 ; `paquets-masse` 83 / 100 / 100 (un temps écoulé en solo). Les combats durent 52 à 62 s au lieu de 47 à 55 s, les dégâts reçus changent peu. Simulation : 58 / 91 / 95. Au tier 5, les bots gagnent plus souvent que prévu en solo.
- Le premier ajustement du modèle de prévision (367 combats, recul du boss 0) n'explique que 9 % de l'incertitude des résultats (pseudo-R² de McFadden) : les vagues ordinaires sont presque toutes gagnées, il y a peu d'échecs pour caler la courbe.

### Onglet Rapport (`http://127.0.0.1:8127/banc/rapport`, code dans `src/Rapport.java`)

- Lit tous les CSV de `plugins/Lutins/banc/` (les anciens fichiers sans colonnes horde, recul ou parade sont reconnus : avant 10:27 le 21/12/2026, le boss n'avait pas de résistance au recul, ensuite 0,5).
- Filtres : configuration (horde, recul du boss, parade), profil, vagues ordinaires ou de boss.
- Graphique principal : taux de victoire par tier pour 1, 2 et 4 joueurs. Les points sont les taux mesurés avec leur intervalle de confiance à 95 % (Wilson). Le trait plein est la prévision. Les tirets sont la simulation du rapport.
- Prévision : régression logistique P = 1 / (1 + e^−(a + b ln R + c boss)), calée sur les combats sélectionnés. R est le rapport de force de la vague (loi de Lanchester) : somme des PV des lutins × somme de leurs dégâts par seconde (après armure, Protection et bouclier du profil), divisé par dégâts par seconde × PV effectifs des joueurs (20 PV + 18 de régénération + 6 par potion). La composition moyenne de chaque tier vient de `Progression.pick`, les effectifs de `Horde.total`, les boss de `Horde.boss`.
- Curseurs : PV des lutins, dégâts des lutins, hausse par tier (+25 % aujourd'hui), taille des hordes. Ils modifient R et déplacent la courbe ; la courbe aux réglages actuels reste affichée en pointillé. Le recul, la parade et la horde ne se règlent qu'en choisissant une configuration déjà jouée.
- Deux petits graphiques (durée moyenne, dégâts reçus par joueur) et un tableau de toutes les valeurs.
- Une courbe déplacée reste une estimation à confirmer par une campagne sur le banc.

### Creux du tier 4 et hausse des dégâts séparée des PV

- Le graphique des dégâts reçus montre un creux au tier 4. Explication : le profil standard passe au diamant au tier 4 (armure 20 au lieu de 15, robustesse 2, Protection 28 % au lieu de 16 %), alors que les lutins ne prennent que +17 %. Après armure, un coup de Traqueur fait 3,0 PV au T3, 1,9 au T4 et 1,9 au T5. De plus, le tier 4 ajoute le Démolisseur et le Bonhomme (moins dangereux) et le tier 5 n'ajoute aucun lutin.
- Le banc accepte `pv=` et `degats=` : cinq multiplicateurs (`degats=1,1.25,1.5,2,2.5`) ou une hausse fixe (`pv=+25%`). `Lutins.dress` prend des multiplicateurs de PV et de dégâts séparés ; le jeu garde 1 + 0,25 (tier − 1) pour les deux (`Banc.GAME_GROWTH`). Les CSV ont deux colonnes de plus, `mult_pv` et `mult_degats`.
- Le rapport a maintenant : PV des lutins ×, hausse des PV par tier, un curseur de dégâts par tier (T1 à T5) et la taille des hordes. Le modèle calcule chaque coup avec la formule d'armure de Minecraft (armure, robustesse, Protection, bouclier du profil), ce qui reproduit l'effet du diamant au T4. Les combats joués avec une hausse modifiée forment une configuration à part dans le filtre, et le calage utilise les multiplicateurs réellement joués.
- Limite constatée : calée sur des combats presque tous gagnés, la pente du modèle est faible (−0,49 par unité de ln R). Passer les dégâts à ×1,75 / ×2,25 / ×2,75 aux tiers 3 à 5 ne baisse la prévision à 2 joueurs que de 90 / 90 / 88 % à 89 / 88 / 85 %. Il faut des combats avec plus de défaites, joués avec des dégâts plus forts, pour que la courbe devienne fiable.

### Pour la suite

- Arbitrer : variante de horde, parade, puis seulement une nouvelle campagne complète (l'utilisateur ne veut pas de campagne complète avant).
- Code non encore enregistré sur GitHub au moment d'écrire ces lignes : `src/Banc.java`, `src/Rapport.java`, changements de `Lutins.java` (combat contre les bots, recul, soleil), `Horde.java` (variantes de poids), `build.ps1`, README, journal. `build.ps1` compile `Banc.java` et `Rapport.java`. Le tableau de bord et le rapport sont servis dès le démarrage du plugin ; le monde `banc-essai` n'est créé qu'au lancement d'une campagne. Version installée sur le serveur de test le 21/12/2026 à 10:43.
- Pour reprendre les essais : serveur de test lancé par `essai-paper/lancer.ps1`, puis écrire une commande par ligne dans `essai-paper/commandes.txt`, par exemple `lutins banc lancer standard j=1,2 t=2,4 v=6 r=4` et `lutins banc vitesse 4`. Résultats en direct sur `/banc`, rapport sur `/banc/rapport`.
- Les bots sont des joueurs « parfaits » dans leur placement : ils frappent toujours à portée maximale. Les écarts avec un vrai joueur, surtout un enfant, sont à garder en tête.

### Objectif de difficulté et étapes en cours (21/12/2026, vers 11 h)

- Cible validée par l'utilisateur : environ 90 % de victoires au tier 1, puis une baisse régulière jusqu'à environ 75 % au tier 5 (90 / 86 / 82,5 / 79 / 75), **quel que soit le nombre de joueurs** (1, 2 ou 4). La forme vient de la courbe « 4 joueurs » de la prévision.
- Campagne de calage lancée à 10:52 : `lutins banc lancer standard j=1,2,4 t=3-5 v=1-5 r=3 degats=1,1.25,1.75,2.25,2.75` (135 combats, vitesse ×4, fichier `banc-20261221-105207.csv`). Premier signe : au tier 4 en solo, avec des dégâts ×2,25, les bots tombent à 47 % de victoires (80 % avec les réglages du jeu).
- Écrits, compilés mais pas encore installés au moment de cette note :
  - la part de horde par nombre de joueurs sur le banc (`part=.28,.5,.65,.8`, colonne `part_horde` des CSV, `Horde.total(reference,share)`) ;
  - le rapport coupé en deux onglets. `/banc/rapport` ne montre que les mesures. `/banc/prevision` a les réglages globaux (hausse des PV, dégâts par tier, part de horde et plafond par nombre de joueurs) et un tableau de chaque lutin (PV, dégâts, cadence, tier d'apparition, fréquence, place sous le plafond). La prévision suit en direct, et l'onglet donne les lignes à copier (`config.yml` et commande du banc).
  - Le modèle compte maintenant les lutins présents en même temps (au plus le plafond, compté en places) pour les dégâts, et toute la vague pour les PV.
- Étapes suivantes, autorisées par l'utilisateur : installer cette version, chercher avec la prévision les réglages qui donnent la cible pour 1, 2 et 4 joueurs (dégâts par tier, part de horde et plafond par nombre de joueurs), puis lancer la campagne de confirmation sur le banc et noter ici les résultats. Le plafond par nombre de joueurs n'est pas encore une option du banc.

### Calage, recherche des réglages et campagne de confirmation (21/12/2026, vers 11 h 25)

- Résultats de la campagne de calage (dégâts ×1 / 1,25 / 1,75 / 2,25 / 2,75, 15 combats par case), victoires en solo / à deux / à quatre : T3 87 / 67 / 93 ; T4 47 / 87 / 93 ; T5 73 / 93 / 93. À quatre, les bots restent autour de 93 % même avec des dégâts forts.
- Le modèle de prévision, calé sur toutes les données (639 combats, 73 perdus), a une pente de −1,41 par unité de ln R (au lieu de −0,49 avant la campagne de calage). Il n'explique toujours que 6 % de l'incertitude (pseudo-R² de McFadden) : la prévision reste à confirmer.
- Prévision avec les réglages actuels du jeu, vagues 1 à 5, T1→T5 : solo 98 / 93 / 85 / 88 / 85 ; à deux 99 / 95 / 90 / 92 / 91 ; à quatre 100 / 97 / 93 / 94 / 93.
- Recherche automatique (dégâts croissants à partir de ×1 au T1, part de horde et plafond par nombre de joueurs) vers la cible 90 → 75 % :
  - dégâts par tier ×1 / ×1,3 / ×1,35 / ×1,9 / ×2,25 (hausse des PV inchangée, +25 % par tier) ;
  - part de la horde de référence : 0,38 en solo, 1,0 à deux, 1,38 à trois (interpolé), 1,75 à quatre ;
  - plafond de lutins en même temps : 2 / 3 / 5 (interpolé) / 7.
  - Prévision obtenue, T1→T5 : solo 95 / 86 / 83 / 79 / 74 ; à deux 95 / 87 / 82 / 79 / 76 ; à quatre 95 / 86 / 82 / 78 / 75.
- Campagne de confirmation lancée avec l'accord de l'utilisateur : `lutins banc lancer standard j=1,2,4 t=1-5 v=1-5 r=3 degats=1,1.3,1.35,1.9,2.25 part=.38,1,1.38,1.75 plafond=2,3,5,7` puis `lutins banc vitesse 4` (225 combats). Résultats à lire dans l'onglet Rapport (configuration « horde jeu • recul du boss 0.5 ») ou dans le CSV de la campagne.
- Ces réglages ne sont pas encore dans le jeu : `Horde.share`, `Horde.cap` et la hausse des dégâts (`Progression.multiplier`, commune aux PV et aux dégâts aujourd'hui) seront à modifier après confirmation et arbitrage.
- 11:11 : premier lancement bloqué par un bug (effectif de la vague calculé avant la création du combat, `NullPointerException` à chaque tick, scénarios perdus). Corrigé dans `Banc.begin`, serveur redémarré, campagne relancée vers 11:15. Le CSV vide du premier lancement (`banc-20261221-111126.csv`) peut être supprimé.
- Le banc accepte aussi `plafond=2,3,5,7` (lutins en même temps pour 1, 2, 3, 4 joueurs ; colonne `plafond` des CSV).
- Résultats de la campagne de confirmation (`banc-20261221-111320.csv`, 225 combats, 15 par case), victoires T1→T5 : solo 93 / 67 / 80 / 67 / 67 ; à deux 100 / 100 / 73 / 60 / 47 ; à quatre 100 / 100 / 67 / 40 / 47 (cible 90 / 86 / 82 / 79 / 75). Les grosses hordes à deux et à quatre durent 67 à 75 s en moyenne aux tiers 4 et 5 et finissent souvent en temps écoulé (jusqu'à 6 sur 15) : le modèle ne connaît pas la limite de 90 s.
- Recalage sur toutes les données (864 combats, 132 perdus) : pente −2,35, pseudo-R² 15 %. Le modèle recalé prévoit 95 / 84 / 75 / 68 / 60 pour les réglages testés, quel que soit le nombre de joueurs ; il sous-estime donc la difficulté des grosses hordes de groupe.
- Deuxième itération lancée (choix fondé sur les mesures plus que sur le modèle) : `lutins banc lancer standard j=1,2,4 t=1-5 v=1-5 r=3 degats=1,1.25,1.3,1.6,1.85 part=.38,.75,1,1.25 plafond=2,3,5,7`, vitesse ×4.
- Question ouverte pour l'utilisateur : avec des hordes plus grosses en groupe, faut-il allonger la durée maximale d'une vague (90 s sur le serveur de test) selon le nombre de joueurs ou le tier ?
- Résultats de la deuxième itération (`banc-20261221-115350.csv`), victoires T1→T5 : solo 93 / 67 / 73 / 87 / 93 ; à deux 100 / 100 / 80 / 93 / 80 ; à quatre 100 / 100 / 87 / 100 / 100. Trop facile aux tiers 4 et 5, alors que la première itération était trop dure (40 à 67 %). À quatre joueurs, le résultat est très sensible à la part de horde (1,75 → 40-47 % ; 1,25 → 100 %).
- Constante des deux itérations : le solo au tier 2 reste à 67 % (cible 86 %). Le tier 2 ajoute le Colosse et le Lutin de glace face à une armure de fer sans Protection forte : c'est la composition plutôt que les multiplicateurs qui pèse.
- Troisième itération lancée, valeurs intermédiaires : `lutins banc lancer standard j=1,2,4 t=1-5 v=1-5 r=3 degats=1,1.2,1.3,1.75,2.05 part=.38,.85,1.15,1.5 plafond=2,3,5,7`. Le T2 est un peu adouci (×1,2).
- Résultats de la troisième itération (`banc-20261221-122839.csv`), victoires T1→T5 : solo 93 / 73 / 80 / 67 / 80 ; à deux 100 / 100 / 73 / 87 / 80 ; à quatre 100 / 100 / 80 / 93 / 87. Moyenne des trois tailles de groupe : 98 / 91 / 78 / 82 / 82 (cible 90 / 86 / 82 / 79 / 75).
- C'est l'itération la plus proche de la cible. Avec 15 combats par case, chaque taux a une marge d'environ ±20 points : les écarts restants (T1 et T2 trop faciles en groupe, T5 un peu facile) sont à peine mesurables.
- Arrêt des itérations ici en attendant l'arbitrage de l'utilisateur. Réglages candidats : dégâts ×1 / 1,2 / 1,3 / 1,75 / 2,05 (PV toujours +25 % par tier), part de horde 0,38 / 0,85 / 1,15 / 1,5, plafond 2 / 3 / 5 / 7. Rien n'est encore modifié dans le jeu.
- Pistes pour finir le réglage : durcir T1 et T2 en groupe (part de horde plus forte aux premiers tiers, ou dégâts T1 au-dessus de ×1), et confirmer avec plus de combats par case (r=6) seulement sur les cases qui restent loin de la cible.

### Onglet Prévision : réglages gardés et copiables (21/12/2026, 14 h)

- Les réglages de l'onglet Prévision sont maintenant gardés dans le navigateur (`localStorage`, clé `lutins-prevision-v1`) : curseurs, tableau des lutins et filtres sont rétablis au prochain chargement. Rien n'est enregistré sur le serveur, à la demande de l'utilisateur.
- Bouton « Copier mes réglages pour Claude » : copie un résumé texte (réglages globaux comparés au jeu, lutins modifiés avec ancienne et nouvelle valeur, prévision T1→T5 par nombre de joueurs) à coller dans la conversation. Le texte s'affiche aussi sous le bouton si la copie automatique échoue.
- « Revenir aux réglages du jeu » remet tout à zéro, y compris ce qui est gardé.

### Réglages de l'utilisateur dans l'onglet Prévision et taille des vagues par tier (21/12/2026, vers 14 h 30)

- Disposition de l'onglet Prévision revue : la courbe reste fixe à gauche, les réglages et le tableau des lutins sont à droite. Les valeurs des curseurs se tapent aussi au clavier ; une valeur hors des bornes élargit le curseur.
- Réglages retenus pour l'instant par l'utilisateur dans la page (prévision seulement, pas encore confirmée au banc) : hausse des PV +30 % par tier ; dégâts 1 / 1,25 / 1,25 / 1,75 / 1,9 ; part de horde 0,25 / 0,5 / 0,75 / 1 ; plafond 2 / 4 / 6 / 8 ; places Coureur 0,25, Traqueur 0,75, Lutin de glace 0,75, Colosse 1,25, Démolisseur 1,25, les autres à 1 (Artificier remis à 11 de dégâts). Prévision T3→T5 : solo 84 / 75 / 74, à deux 82 / 79 / 75, à quatre 85 / 79 / 77.
- Explication du creux au T3 : les joueurs restent en fer aux tiers 2 et 3 alors que les vagues grossissent de moitié (6 à 12 lutins au lieu de 4 à 8) ; le diamant du T4 compense. D'où des dégâts identiques au T2 et au T3, puis une hausse nette au T4.
- Nouveau réglage « taille des vagues par tier » (multiplicateur de l'effectif de référence, 1 par défaut) : curseurs dans l'onglet Prévision, option `taille=1.5,1.3,1,1,1` sur le banc, colonne `taille_vague` des CSV. Effectif d'une vague sur le banc = référence × part de horde × taille du tier, arrondi.
- Avec les réglages ci-dessus, la prévision donne T1 95 / 87 / 89 avec une taille de 2,4 au T1, et T2 85 / 88 / 87 avec 1,35 au T2. La prévision avance par sauts, parce que les vagues de début sont minuscules (en solo au T1, 1 ou 2 lutins).
- Reste à faire avant la campagne de confirmation : l'option `places=` sur le banc.

### Réglages dans config.yml et serveur Docker des copains (21/12/2026, vers 14 h 30)

- Le plugin lit maintenant les réglages de l'onglet Prévision dans `config.yml` (section `reglages` et `lutins.<type>.place`) : `pv-par-tier`, `degats-par-tier`, `taille-vagues`, `part-horde`, `plafond`, et la place de chaque lutin sous le plafond. Sans valeur, le jeu garde ses réglages actuels (le serveur de test ne change pas). Les renforts comptent désormais des places et non des lutins (`Horde.reinforce(double load, …)`). Code non publié.
- Décision de l'utilisateur : deux environnements séparés. Le serveur des copains dans Docker et GitHub ne reçoivent que des versions publiées (release). Le serveur de test et le banc d'essai gardent la version en développement, sur le PC.
- Serveur Docker préparé dans `D:\IA\Minecraft\serveur-copains` (hors dépôt) : image `itzg/minecraft-server:java25`, conteneur `lutins-copains`, même `paper.jar` que le serveur de test (Paper 26.2), port 25565 seul publié, liste blanche obligatoire (Fabien034, opérateur), mode en ligne, monde neuf `noel`, 3 Go de mémoire Java, limite de 4 Go et 4 cœurs, `no-new-privileges`. `data/plugins/Lutins/config.yml` contient les réglages retenus (PV +30 %, dégâts 1 / 1,25 / 1,25 / 1,75 / 1,9, taille 1,5 / 1,25 / 1 / 1 / 1, part 0,25 / 0,5 / 0,75 / 1, plafond 2 / 4 / 6 / 8, places Coureur 0,25, Traqueur 0,75, Glace 0,75, Colosse 1,25, Démolisseur 1,25).
- Démarrage vérifié (« Done » en 20 s), puis conteneur arrêté : il contient encore le build local 1.6.0, qui n'est pas une version publiée.
- Pack de textures : les joueurs extérieurs reçoivent le pack de la release indiquée par `pack-public-version` (1.4.1 aujourd'hui). Le pack actuel a changé depuis la 1.5.2 (police `h36` des barres de vie), donc il faudra une nouvelle release avec son `lutins.zip`, et faire pointer le serveur Docker dessus.
- Demande de l'utilisateur, à faire : une page d'administration du serveur Docker à onglets (réglages du serveur, réglages du plugin, combat en direct, réglage des lutins, enregistrement des vraies parties pour les statistiques d'équilibrage).
- Accès extérieur choisi : nom DuckDNS (gratuit). Conteneur `lutins-duckdns` (image `lscr.io/linuxserver/duckdns`) ajouté au `docker-compose.yml`, avec le nom et le jeton lus dans `serveur-copains/.env` (modèle `.env.exemple`, jamais sur GitHub). Pas encore démarré : l'utilisateur crée d'abord son compte.
- Réseau : box Orange (Livebox, 192.168.1.1) puis bornes en 192.168.68.1 (probablement TP-Link Deco), donc double NAT. Le port 25565 doit être redirigé deux fois : Livebox vers l'adresse de la borne principale, puis borne vers le PC (192.168.68.112). Le premier saut public (80.10.4.5) laisse penser à une vraie adresse publique (pas de CGNAT), à confirmer par l'essai extérieur.
- Pare-feu Windows : script `serveur-copains/Autoriser-pare-feu.ps1`, à lancer par l'utilisateur en administrateur (règle `LutinsDocker25565`, TCP 25565 entrant seulement, profils Public et Privé).
- Fait avec l'utilisateur dans Chrome : nom `blackhole-craft.duckdns.org` créé sur DuckDNS ; dans la Livebox, bail DHCP statique 192.168.1.11 pour la borne `decoMeshM4R` et règle NAT/PAT « Minecraft » TCP 25565 → 192.168.1.11 (active). Onglet CGN : mode « Dual Stack », pas de partage d'adresse IPv4 signalé, rien modifié. Restent : redirection 25565 dans l'application Deco vers le PC (192.168.68.112) avec réservation d'adresse, jeton DuckDNS dans `.env`, règle du pare-feu Windows.
- Suite réseau : règle de pare-feu Windows « LutinsDocker25565 » créée par l'utilisateur (TCP 25565 entrant, profils Privé et Public). Dans l'application Deco, règle de redirection « minecraft » vers « Fixe Fabien » 192.168.68.112 (adresse liée par l'application), ports à saisir à la main en 25565 par l'utilisateur, car le clavier AZERTY via Mobile connecté transforme le 6 en tiret. Conteneur `lutins-duckdns` démarré : `blackhole-craft.duckdns.org` résout bien vers l'adresse publique de la box. Reste : test depuis l'extérieur (4G) quand une version publiée tournera dans le conteneur.

## Release 1.6.0 et ouverture du serveur des copains (21/12/2026)

- Commit 35aa8fa poussé, release GitHub v1.6.0 publiée avec Lutins-Paper-1.6.0.jar, lutins.zip et les licences, sur accord explicite de l'utilisateur.
- Le JAR téléchargé depuis la release (empreinte identique au build local) est installé dans `serveur-copains/data/plugins`, et le conteneur `lutins-copains` est démarré. Les joueurs reçoivent le pack depuis la release v1.6.0.
- Adresse à donner : `blackhole-craft.duckdns.org` (port par défaut). Liste blanche active : pseudos des copains à ajouter, test depuis la 4G à faire.
- Demande suivante : salle d'attente pour les inconnus et espace de modération web (voir la section suivante).
- Suite : nouveau projet voisin `D:\IA\Minecraft\serveur-admin` (plugin AdminBlackhole : salle d'attente et modération web), voir son propre `JOURNAL.md`. Le plugin des lutins n'est pas modifié ; la salle d'attente est dans un autre monde, car les lutins comptent aussi les joueurs en aventure comme cibles dans leur monde. Idée notée pour plus tard : code d'entrée pour les copains.

## Version 1.6.1 (publiée le 21/12/2026)
- Commande `/lutins recharger` (relit `config.yml`, réapplique répit et durée max) et deux méthodes publiques `recharger()` et `reglagesJson()` utilisées par la page d'administration du serveur (projet `serveur-admin`, onglet Lutins). Compilé, installé sur le serveur de test seulement. Le Docker des copains reste en 1.6.0.
- Réglages de la page Prévision (enregistrés seulement dans le navigateur, clé lutins-prevision-v1) : copie de sauvegarde dans D:\IA\Minecraft\sauvegardes\reglages-prevision-2026-12-21.txt. Ils ne sont pas appliqués au jeu.
- Partie 1 des profils/combats (reste dans la version 1.6.1, non publiée) : cadence (`lutins.<id>.cadence`, secondes), tier d'apparition (`.apparition`, 1 à 5) et fréquence (`.frequence`, 1 ou plus) lus dans `config.yml`, valeurs du jeu par défaut ; `Progression.configure(from,weight)` (refuse des valeurs invalides, test ajouté) ; `attackTicks(role)` remplace `role.attack` en combat, dans la fiche du menu et dans le rapport ; rechargement par `/lutins recharger`. Tests ClockTest, ProgressionTest, HordeTest : OK. Testé sur le serveur de test via la page d'administration.
- Reste (conception : serveur-admin/docs/superpowers/specs/2026-12-21-profils-combats-design.md) : profils nommés + export/import par bloc de texte, enregistrement des combats réels (même CSV que le banc), page de prévision lisant les profils du serveur, onglet « Combat en direct » dans la page d'administration.
- 1.6.1 (suite) : enregistrement des vagues réelles dans `combats/combats.csv`, `directJson()` (état en direct pour la page d'administration), `profil-actif` lu dans la configuration, bouton « Copier le profil pour le serveur » sur la page de prévision. Non publié.

## État à la fin de la session du 21/12/2026
Voir le journal du projet voisin `D:\IA\Minecraft\serveur-admin\JOURNAL.md` (section « État à la fin de la session du 21/12/2026 ») : serveurs, versions non publiées (lutins 1.6.1 : /lutins recharger, cadence / apparition / fréquence en configuration, enregistrement des combats réels, état en direct, export de profil), points à vérifier (armes des lutins sur le serveur de test, vague 1 à un seul lutin) et règles de publication.
- Voir le journal de serveur-admin : budget de places par vague, étape 1 faite (WaveBudget).

## Version 1.6.2 (publiée le 21/12/2026)
- Page de prévision : quand elle est ouverte depuis la page d'administration (`/banc/prevision` du plugin AdminBlackhole), une barre en haut permet de choisir le serveur, récupérer ses réglages, diffuser les valeurs de la page et gérer des profils. Ouverte directement, elle reste comme avant (réglages du serveur chargés à l'ouverture). Bouton « Copier le profil pour le serveur » retiré. Pack de ressources inchangé.

## Stats par lutin : maquette (21/12/2026, demande de Fabien, rien de codé dans le plugin)
Maquette HTML avec données d'exemple : `maquettes/stats-lutins.html` (filtres serveur/tier/joueurs/vagues, 4 chiffres clés, barres « Qui fait mal ? » (DPS, dégâts par vague, part du total), « Qui encaisse ? » (dégâts reçus en % des PV, survie), barres « évité par armure et bouclier », courbes par tier pour 1 à 4 lutins suivis, carte tier × vague, bouton tableau). Par lutin, le plugin ne mesure encore que le nombre de morts ; les dégâts ne sont comptés que par vague entière. À faire après validation de la maquette : compter par lutin coups, dégâts bruts/finaux, coups parés au bouclier, dégâts reçus et temps de vie, écrire une ligne par lutin et par vague dans un second fichier (`combats/lutins.csv`) et construire la page à partir de ces données.

## 21/12/2026 (soir) — Stats par lutin (version 1.6.3, publiée)
- Nouveau : le plugin mesure chaque type de lutin à chaque vague (coups, dégâts avant/après armure, coups bloqués au bouclier, temps de vie, dégâts reçus, PV) et écrit une ligne par type dans `plugins/Lutins/combats/lutins.csv` (classe `RoleStats`, test `tests/RoleStatsTest.java`).
- Chaque combat (`combats.csv`) et chaque ligne de `lutins.csv` garde le profil de lutins et une **empreinte** des réglages utilisés (colonne `empreinte`, 8 caractères) pour comparer des combats joués avec les mêmes réglages. Le nom du profil est maintenant envoyé avec « Diffuser » ; il est vide si les valeurs ont été modifiées à la main.
- Nouvelle page `/banc/stats` (« Stats par lutin », classe `Stats`) construite d'après la maquette approuvée ; filtres serveur/tier/joueurs/vagues/profil. Route `/banc/lutins.csv`.
- Style de toutes les pages (Combat en direct, Rapport, Prévision, Administration) harmonisé sur celui des stats.
- Serveur de test : ancien historique archivé dans `essai-paper/plugins/Lutins/combats-archives/` ; il repart de zéro avec la 1.6.3.
- Les anciennes vagues ne peuvent pas être mesurées après coup. Serveur des copains mis à jour aussi (release v1.6.3).

- 21/12/2026 : v1.6.3 publiée et installée sur le serveur des copains (historique des combats archivé dans combats-archives).

### Décisions du 21/12/2026 (soir)
- Historique des combats remis à zéro sur le serveur de test et sur celui des copains (anciens fichiers rangés dans `plugins/Lutins/combats-archives/`, rien supprimé). On ne garde que les simulations du banc pour le moment.
- Chaque enregistrement garde le profil de lutins et l'empreinte des réglages, pour comparer des combats joués avec les mêmes réglages.
- Une seule page de prévision, celle du serveur de test (8128) : sur le serveur des copains, `lien-prevision: "http://127.0.0.1:8128/banc/prevision"` dans `plugins/AdminBlackhole/config.yml` (réglage local, pas dans le dépôt). Elle ne marche que si le serveur de test tourne.
- Toutes les pages (banc, rapport, prévision, administration) suivent le style de la page Stats par lutin.
- Les anciennes vagues ne sont pas mesurables après coup : les stats par lutin se remplissent au fil des parties.
- Publications faites sur demande : lutins v1.6.3 (public), AdminBlackhole v0.3.2 (privé).

## 21/12/2026 (soir) — Lutins 1.6.4 (non publiée)
- Page de prévision : deux cases ajoutées, « Répit entre vagues » (`intervalle`) et « Durée max d'une vague » (`duree-max`). Elles sont lues sur le serveur, enregistrées dans les profils et envoyées par « Diffuser » (plus d'écart 15/30 entre les serveurs). Sans effet sur les courbes. Installée sur le serveur de test seulement.
- Vérifié : ancien profil « Prévision 21/12/2026 » déjà supprimé ; Dinnerbone absent de la liste des autorisés du test (il n'apparaît que dans l'historique) ; pseudos autorisés des copains (SkullandRibz, KIRIKOU2123, ___kiwiii___, Fabien034) tous valides chez Mojang.
