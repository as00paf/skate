# Armes

La fenêtre Armes modifie les armes du jeu, enregistrées dans `Assets/Data/game.weapons` (un fichier par jeu). Ouvrez-la depuis **Vue > Fenêtres > Projet > Armes**.

## Modifier les armes

**Ajouter une arme** en crée une. Ouvrez une arme pour la modifier; ses champs sont en groupes, et un groupe ou un champ ne s'affiche que s'il change quelque chose pour cette arme : un pistolet n'affiche aucun projectile, et **Rebond** ne s'affiche que pour un projectile qui rebondit.

- En haut : son **Id**, sa **Classe** (voir plus bas) et son **Type**. Le tir instantané touche tout de suite le long d'un rayon; le projectile lance un tir qui vole.
- **Tir** : les **Dégâts**, le **Mode de tir**, la **Cadence**, les **Plombs** et la **Dispersion** (un fusil à pompe) et, pour le tir instantané, la **Portée** et l'atténuation des dégâts. Le **Recul** est le nombre de degrés dont chaque tir lève la vue à la première personne.
- **Visée** : le grossissement de la vue (**Zoom de visée**), le temps qu'il prend (**Temps de visée**), et la part de la dispersion et de la vitesse de marche gardée pendant la visée.
- **Munitions et rechargement** : le chargeur, l'objet de munition et le rechargement.
- **Sons** : un fichier son pour le tir, le tir à vide, le rechargement, l'impact ou l'explosion. Un champ vide joue le son intégré et `none` ne joue rien.

**Monter**, **Descendre** et **Supprimer** réorganisent et suppriment les armes. Chaque modification est **une étape que vous pouvez annuler** avec Ctrl+Z. Une valeur inutilisable n'est pas enregistrée : une ligne jaune sous le champ dit pourquoi, jusqu'à votre prochaine modification valide. Sont refusés un id vide ou répété, du texte dans un champ numérique, une cadence, un chargeur, des dégâts ou un zoom de visée à 0 ou moins, et un objet de munition ou un prefab qui n'existe pas. La flèche de ces deux derniers liste ce que contient le projet.

Les composants Porte-armes, Ramassage d'arme et Arme tenue des scènes et des prefabs suivent le changement de l'**Id**. Les scripts non : la console nomme ceux qui utilisent encore l'ancien id.

## Classes d'armes

La **Classe** est un pistolet, un pistolet-mitrailleur, un fusil, un fusil à pompe, un fusil de précision, un lanceur ou un objet à lancer. Elle décide de l'**Emplacement** affiché en dessous. En jeu, **1** prend la prochaine arme principale (fusil, pistolet-mitrailleur, fusil à pompe, fusil de précision), **2** la prochaine arme de poing (pistolet), **3** la prochaine arme lourde (lanceur) et **4** le prochain objet à lancer.

## Projectiles et objets à lancer

Ces groupes s'affichent quand le **Type** est **Projectile**. Pour une grenade, réglez aussi la **Classe** sur **Objet à lancer**.

- **Au contact** : il se déclenche au premier impact, rebondit et roule, ou colle à ce qu'il touche et bouge avec.
- **Mèche** le déclenche ce temps après le lancer. Avec **Déclenchement à distance**, il attend que le joueur appuie sur l'**Action de visée** avec cette arme en main, ou qu'un script le demande au porteur. Celui qui rebondit ou colle a besoin d'une mèche ou du déclenchement à distance; sans l'un ni l'autre, il reçoit une mèche de 3 secondes.
- **Élévation du lancer** le lance ce nombre de degrés au-dessus de la visée.
- **Explosion** : son rayon, ses dégâts et sa poussée, et le préfabriqué qu'elle montre (vide pour la boule de feu intégrée). Une explosion blesse les personnages, brise les objets et pousse les corps qu'aucun mur n'abrite, et blesse son tireur à moitié.
- **Éclair aveuglant** : son rayon et sa durée. Il blanchit l'écran du joueur et aveugle les personnages IA qui regardent vers lui; les murs l'arrêtent.
- **Fumée, feu ou gaz** : ce qui reste au sol. Réglez son rayon, sa durée et sa croissance, ses dégâts par seconde, s'il **bloque la vue** (les personnages IA ne voient pas au travers) et le préfabriqué de son apparence (vide pour les flammes ou la fumée intégrées).

Un rayon de 0 désactive l'explosion, l'éclair ou la zone. Un composant **Zone d'effet** fait le même feu ou la même fumée n'importe où dans une scène.

## Ligne de commande

`weapon.define` remplace tout l'ensemble par le texte d'un fichier `.weapons`, qui contient tous les champs : copiez `Assets/Data/game.weapons`, modifiez-le et renvoyez-le sous la forme `{"weapons": [...]}`. Les noms dans le fichier sont `weaponClass`, `aim` (`zoom`, `seconds`, `spreadScale`, `moveScale`), `recoil` et `projectile` (`contact`, `bounciness`, `fuseSeconds`, `remote`, `liftDeg`, `flash`, `area`). `weapon.list` montre la classe et l'emplacement de chaque arme.

## Donner des armes aux objets

Ajoutez un composant **Porteur d'armes** au joueur ou à un ennemi et choisissez ses armes parmi celles définies ici dans la fenêtre Propriétés. À la mort du personnage, l'arme en main tombe au sol avec les munitions qui y restent et peut être ramassée; son **Préfabriqué au sol** la montre. Désactivez **Lâcher à la mort** pour la garder. Le joueur vise tant que son **Action de visée** est maintenue (bouton droit de la souris par défaut) : la vue grossit, les tirs se dispersent moins et il marche plus lentement. Il règle la sensibilité de la souris, du stick et de la visée sur la page **Caméra** du menu pause. Un composant **Ramassage d'arme** donne une arme et des munitions à qui le touche, et un composant **Projectile** se trouve sur le tir lancé par une arme à projectile.

## Montrer l'arme en main

Un composant **Pose d'arme** sur un humanoïde animé met ses mains sur son arme : visée, recul, rechargement, lancer, et les poings quand un joueur à la première personne n'en a pas. Pour chaque arme, ajoutez un objet enfant avec le modèle de l'arme et un composant **Arme tenue**, puis réglez son **Arme**, la prise de chaque main, la mire et le chargeur, en mètres dans l'espace du modèle (canon vers +Z). Seule l'arme en main s'affiche. Une **Arme** vide est toujours en main, pour un personnage sans Porte-armes.

Pour ce qu'un joueur à la première personne voit de lui-même, ajoutez un second humanoïde sous le joueur et activez **Première personne** dans sa Pose d'arme : seuls ses bras s'affichent, devant la caméra à la première personne du joueur. Le modèle d'arène FPS a les deux.

## Impacts de balles

Une balle laisse un trou et soulève des particules là où elle touche. La **Surface** du matériau de l'objet touché les choisit : le bois, le métal et le béton ont chacun les leurs. L'eau et les sols meubles comme le sable n'ont que des particules, comme les objets qui peuvent bouger, et les personnages n'ont ni l'un ni l'autre.

## Explosions

Chaque explosion montre un éclair, une boule de feu, des étincelles et de la fumée, à la taille de son rayon, et de la poussière de la couleur de la surface touchée. Les armes à lancer, les roquettes et les objets avec un **Rayon d'explosion** (composant Destructible) l'utilisent tous. Pour donner à une arme sa propre apparence, réglez son **Préfab d'explosion** sur un préfab avec des émetteurs de particules : ils jouent une fois, le +Y du préfab pointant hors de la surface.

## Écrire les textes

Le champ **Texte** sous une clé contient ce que le joueur lit, dans la langue actuelle du jeu. Tant qu'une clé n'a pas de texte, une ligne jaune dit que le joueur voit `!!clé!!` : écrivez le texte dans ce champ. Il est enregistré aussitôt dans `Assets/strings.properties`, ou dans `strings_fr.properties` quand le jeu est en français et que ce fichier existe. Ctrl+Z l'annule.

## En ligne de commande

Les mêmes actions existent comme opérations pour la CLI et le MCP : `weapon.list`, `weapon.define` et `weapon.rename`. `text.list` donne ces textes et ceux qui manquent, et `text.set` en écrit un.
