# Armes

La fenêtre Armes modifie les armes du jeu, enregistrées dans `Assets/Data/game.weapons` (un fichier par jeu). Ouvrez-la depuis **Vue > Fenêtres > Projet > Armes**.

## Modifier les armes

**Ajouter une arme** en crée une. Ouvrez une arme pour régler son **Id**, son **Type** (le tir instantané touche tout de suite le long d'un rayon, le projectile lance un tir qui vole), ses **Dégâts**, son **Mode de tir** et sa **Cadence**, ses **Plombs** et sa **Dispersion** (un fusil à pompe), sa **Portée** et l'atténuation des dégâts, ainsi que son chargeur, son objet de munition et son rechargement. Une arme à projectile affiche aussi le préfabriqué, la vitesse, la gravité, la durée de vie et l'explosion du projectile : son rayon, ses dégâts et sa poussée. Une explosion blesse les personnages, brise les objets et pousse les corps qu'aucun mur n'abrite, et blesse son tireur à moitié. Sous **Sons**, indiquez un fichier son pour le tir, le tir à vide, le rechargement, l'impact ou l'explosion; un champ vide joue le son intégré et `none` ne joue rien. Le **Recul** est le nombre de degrés dont chaque tir lève la vue à la première personne. **Monter**, **Descendre** et **Supprimer** réorganisent et suppriment les armes. Chaque modification est **une étape que vous pouvez annuler** avec Ctrl+Z. Un ensemble invalide (identifiants vides ou répétés, cadence, chargeur ou dégâts à 0 ou moins, objet de munition inconnu) est refusé et la raison est écrite dans la console.

## Classes d'armes et objets à lancer

Ces champs sont dans le fichier `.weapons` et dans `weapon.define`; la fenêtre ne les montre pas encore.

- `weaponClass` : `PISTOL`, `SMG`, `RIFLE`, `SHOTGUN`, `SNIPER`, `LAUNCHER` ou `THROWN`. En jeu, **1** prend le prochain fusil, pistolet-mitrailleur, fusil à pompe ou fusil de précision, **2** le prochain pistolet, **3** le prochain lanceur et **4** le prochain objet à lancer.
- `projectile.contact` : `DETONATE` explose au premier impact, `BOUNCE` rebondit (`bounciness`) et roule, `STICK` colle à ce qu'il touche et bouge avec.
- `projectile.fuseSeconds` le déclenche ce temps après le lancer. Avec `projectile.remote`, il attend que le joueur appuie sur l'**Action de visée** avec cette arme en main, ou qu'un script le demande au porteur. Celui qui rebondit ou colle a besoin d'une mèche ou de `remote`.
- `projectile.liftDeg` le lance ce nombre de degrés au-dessus de la visée.
- `projectile.flash` : `radius` et `seconds`. Il blanchit l'écran du joueur et aveugle les personnages IA qui regardent vers lui; les murs l'arrêtent.
- `projectile.area` : un feu, une fumée ou un gaz laissé au sol, avec `radius`, `seconds`, `growSeconds`, `damagePerSecond`, `damageType`, `blocksSight` (les personnages IA ne voient pas au travers) et `prefab` (son apparence; vide pour les flammes ou la fumée intégrées).

Un composant **Zone d'effet** fait le même feu ou la même fumée n'importe où dans une scène.

## Donner des armes aux objets

Ajoutez un composant **Porteur d'armes** au joueur ou à un ennemi et choisissez ses armes parmi celles définies ici dans la fenêtre Propriétés. À la mort du personnage, l'arme en main tombe au sol avec les munitions qui y restent et peut être ramassée; son **Préfabriqué au sol** la montre. Désactivez **Lâcher à la mort** pour la garder. Le joueur vise tant que son **Action de visée** est maintenue (bouton droit de la souris par défaut) : la vue grossit, les tirs se dispersent moins et il marche plus lentement. Il règle la sensibilité de la souris, du stick et de la visée sur la page **Caméra** du menu pause. Un composant **Ramassage d'arme** donne une arme et des munitions à qui le touche, et un composant **Projectile** se trouve sur le tir lancé par une arme à projectile.

## Montrer l'arme en main

Un composant **Pose d'arme** sur un humanoïde animé met ses mains sur son arme : visée, recul, rechargement, lancer, et les poings quand un joueur à la première personne n'en a pas. Pour chaque arme, ajoutez un objet enfant avec le modèle de l'arme et un composant **Arme tenue**, puis réglez son **Arme**, la prise de chaque main, la mire et le chargeur, en mètres dans l'espace du modèle (canon vers +Z). Seule l'arme en main s'affiche. Une **Arme** vide est toujours en main, pour un personnage sans Porte-armes.

Pour ce qu'un joueur à la première personne voit de lui-même, ajoutez un second humanoïde sous le joueur et activez **Première personne** dans sa Pose d'arme : seuls ses bras s'affichent, devant la caméra à la première personne du joueur. Le modèle d'arène FPS a les deux.

## Impacts de balles

Une balle laisse un trou et soulève des particules là où elle touche. La **Surface** du matériau de l'objet touché les choisit : le bois, le métal et le béton ont chacun les leurs. L'eau et les sols meubles comme le sable n'ont que des particules, comme les objets qui peuvent bouger, et les personnages n'ont ni l'un ni l'autre.

## Explosions

Chaque explosion montre un éclair, une boule de feu, des étincelles et de la fumée, à la taille de son rayon, et de la poussière de la couleur de la surface touchée. Les armes à lancer, les roquettes et les objets avec un **Rayon d'explosion** (composant Destructible) l'utilisent tous. Pour donner à une arme sa propre apparence, réglez son **Préfab d'explosion** sur un préfab avec des émetteurs de particules : ils jouent une fois, le +Y du préfab pointant hors de la surface.

## En ligne de commande

Les mêmes actions existent comme opérations pour la CLI et le MCP : `weapon.list` et `weapon.define`.
