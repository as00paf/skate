# Armes

La fenêtre Armes modifie les armes du jeu, enregistrées dans `Assets/Data/game.weapons` (un fichier par jeu). Ouvrez-la depuis **Vue > Fenêtres > Projet > Armes**.

## Modifier les armes

**Ajouter une arme** en crée une. Ouvrez une arme pour régler son **Id**, son **Type** (le tir instantané touche tout de suite le long d'un rayon, le projectile lance un tir qui vole), ses **Dégâts**, son **Mode de tir** et sa **Cadence**, ses **Plombs** et sa **Dispersion** (un fusil à pompe), sa **Portée** et l'atténuation des dégâts, ainsi que son chargeur, son objet de munition et son rechargement. Une arme à projectile affiche aussi le préfabriqué, la vitesse, la gravité, la durée de vie et l'explosion du projectile : son rayon, ses dégâts et sa poussée. Une explosion blesse les personnages, brise les objets et pousse les corps qu'aucun mur n'abrite, et blesse son tireur à moitié. Le **Recul** est le nombre de degrés dont chaque tir lève la vue à la première personne. **Monter**, **Descendre** et **Supprimer** réorganisent et suppriment les armes. Chaque modification est **une étape que vous pouvez annuler** avec Ctrl+Z. Un ensemble invalide (identifiants vides ou répétés, cadence, chargeur ou dégâts à 0 ou moins, objet de munition inconnu) est refusé et la raison est écrite dans la console.

## Donner des armes aux objets

Ajoutez un composant **Porteur d'armes** au joueur ou à un ennemi et choisissez ses armes parmi celles définies ici dans la fenêtre Propriétés. À la mort du personnage, l'arme en main tombe au sol avec les munitions qui y restent et peut être ramassée; son **Préfabriqué au sol** la montre. Désactivez **Lâcher à la mort** pour la garder. Le joueur vise tant que son **Action de visée** est maintenue (bouton droit de la souris par défaut) : la vue grossit, les tirs se dispersent moins et il marche plus lentement. Il règle la sensibilité de la souris, du stick et de la visée sur la page **Caméra** du menu pause. Un composant **Ramassage d'arme** donne une arme et des munitions à qui le touche, et un composant **Projectile** se trouve sur le tir lancé par une arme à projectile.

## En ligne de commande

Les mêmes actions existent comme opérations pour la CLI et le MCP : `weapon.list` et `weapon.define`.
