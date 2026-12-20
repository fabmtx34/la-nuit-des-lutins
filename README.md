# La Nuit des Lutins

Plugin pour **Paper 26.2 et Java 25**. Les joueurs lancent Minecraft Java 26.2 classique et acceptent le pack de ressources proposé à la connexion. Seul l’administrateur installe le plugin.

## Installation sur le serveur

1. Vérifier la version de Paper dans la console avec `version`. Arrêter le serveur avec `stop` et sauvegarder le monde. Privilégier une carte dédiée à Noël.
2. Télécharger [Lutins-Paper-1.1.0.jar](https://github.com/fabmtx34/la-nuit-des-lutins/releases/download/v1.1.0/Lutins-Paper-1.1.0.jar) dans les fichiers de la [publication](https://github.com/fabmtx34/la-nuit-des-lutins/releases/tag/v1.1.0). Le ZIP du code source ne contient pas le plugin compilé.
3. Placer le JAR dans `plugins/` puis relancer le serveur avec le script habituel. Le plugin cible le premier monde chargé. Pour en choisir un autre, modifier `monde` dans `plugins/Lutins/config.yml` avant la première partie puis redémarrer.
4. Vérifier la ligne « Lutins actifs » et l’adresse du pack dans la console. L’adresse doit fonctionner depuis les PC des joueurs. Le pack est obligatoire pour toutes les connexions au serveur, y compris si plusieurs mondes sont disponibles.
5. Se connecter avec Minecraft Java 26.2 et accepter le pack. Si le jeu l’a déjà refusé, modifier l’entrée du serveur dans le menu Multijoueur et régler les packs de ressources sur « Demander » ou « Activés ».

## Pack de ressources

Le JAR est préconfiguré pour GitHub Releases. Si une ancienne configuration existe, utiliser le lien direct de [lutins.zip](https://github.com/fabmtx34/la-nuit-des-lutins/releases/download/v1.1.0/lutins.zip) de la même version dans `url-pack`. Ne pas décompresser ni recompresser le ZIP. Minecraft vérifie son empreinte. Tailscale et playit.gg peuvent continuer à transporter la partie indépendamment du pack.

Avec `url-pack: ''`, le plugin héberge le ZIP sur le port TCP 8127 de l’adresse indiquée dans `adresse`. La valeur 127.0.0.1 sert uniquement aux essais sur le PC hôte. Sur un réseau Tailscale, indiquer l’adresse IPv4 Tailscale du PC qui héberge le serveur et vérifier que les joueurs peuvent y accéder. L’URL GitHub évite ce réglage.

## Jouer

En survie ou aventure, rester à la surface sur un terrain dégagé. Toutes les 30 secondes, de jour et de nuit, une cloche annonce chaque groupe. Le serveur tente de faire apparaître trois lutins par joueur, jusqu’à douze à proximité et trente-deux nouvelles apparitions par vague au total. Le terrain peut réduire ces nombres.

| Lutin | Chance par tentative | PV | Particularité |
| --- | ---: | ---: | --- |
| Coureur rouge | 30 % | 14 | Rapide |
| Traqueur vert | 60 % | 22 | Ralentit pendant deux secondes |
| Colosse violet | 10 % | 44 | Repousse ses victimes |

Le plugin habille des zombies et adapte leur comportement. Les autres apparitions de créatures classées comme ennemis par Paper sont bloquées dans le monde choisi. Les créatures déjà présentes peuvent rester. Cette règle peut gêner les autres plugins de monstres et la progression normale.

## Compteurs et commandes

- Un tableau compact affiche les apparitions et les survivants par type, puis les totaux. Il emploie la barre d’action avec une police de cinq pixels. Un autre message peut le masquer temporairement.
- Le serveur ne reçoit pas la taille de l’écran. Le préréglage 426 × 240 vise le haut à droite en 16:9. Pour ajuster la position, saisir `/lutins hud 1920 1080 4` en remplaçant les nombres par la largeur, la hauteur et le facteur d’interface choisi dans Minecraft. Avec l’échelle automatique, on peut entrer directement les dimensions de l’interface, par exemple `/lutins hud 480 270`. La hauteur de placement est limitée à 320 unités d’interface. Au-delà, le tableau reste à droite et plus bas.
- `/lutins hud off` masque le tableau pour soi. `/lutins hud` restaure la position par défaut. Ces préférences sont conservées par joueur.
- `/lutins` donne les apparitions, les morts, les disparitions et les survivants par type. Les compteurs du monde sont sauvegardés toutes les cinq secondes et à l’arrêt. Les survivants incluent les lutins des zones déchargées.
- `/lutins test` tente de faire apparaître un lutin de chaque type autour de l’opérateur dans le monde choisi. Permission `lutins.test`. Ces apparitions comptent aussi.
- En console, `lutins test X Y Z` place les trois lutins à deux, quatre et six blocs à l’est du point indiqué. Choisir une zone chargée et dégagée en difficulté normale.

## Réglages et retrait

Dans `plugins/Lutins/config.yml`, les valeurs `intervalle` (secondes), `groupe` et `limite` règlent les vagues. Redémarrer après modification. La version 1.1.0 remplace automatiquement le lien GitHub officiel 1.0.0 au démarrage sans modifier le fichier. Si vous hébergez votre propre ZIP, mettez-le à jour avant de redémarrer.

Pour retirer le plugin, arrêter le serveur et sortir son JAR du dossier `plugins`. Les lutins déjà enregistrés restent des zombies équipés. Restaurer la sauvegarde préalable pour retrouver l’état exact du monde avant l’événement.

## Compilation

Avec PowerShell 7 et un JDK 25 dans le PATH, exécuter `./build.ps1`. Le script récupère Paper 26.2 build 135, vérifie son empreinte et prépare les bibliothèques. Il écrit le plugin et le pack dans `dist/`. Publier les deux fichiers issus de la même compilation.
