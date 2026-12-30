# Compétences

La fenêtre Compétences modifie les arbres de compétences du jeu, enregistrés dans `Assets/Data/game.skills` (un fichier par jeu). Ouvrez-la depuis **Vue > Fenêtres > Projet > Compétences**.

## Construire un arbre

**Ajouter un arbre** crée un arbre ; chaque arbre est un onglet. **Ajouter une compétence** en place une dans la première case vide, et un double-clic sur une case vide en place une à cet endroit. **Glissez** une compétence pour la déplacer ; déposée sur une autre, les deux échangent leur place. Cliquez sur une compétence pour la modifier dans l'onglet **Compétence** :

- **Identifiant :** le nom que les scripts utilisent. Quand vous le changez, les compétences qui l'exigent ou l'excluent suivent, ainsi que les composants **Compétences** des scènes et des prefabs. Les scripts ne suivent pas : la Console nomme ceux qui utilisent encore l'ancien identifiant. Arrêtez d'abord le jeu.
- **Pour la débloquer :** ses rangs, son coût en points de compétence, et le niveau, les quêtes et les compétences qu'elle exige d'abord. Une flèche va d'une compétence exigée vers celle qui en a besoin. Une ligne rouge relie deux compétences qui s'excluent.
- **Bonus permanents :** des changements aux stats du personnage, une fois par rang. L'objet doit avoir un composant **Stats** avec cette stat. Le moteur lit lui-même les stats `moveSpeed` et `jumpHeight` ; déclarez-les avec une base de 1.
- **À l'utilisation :** cochez **Compétence active** pour une compétence que le joueur déclenche. Chaque utilisation peut coûter une stat et donner des bonus pour un temps. L'effet lui-même, comme une ruée, est un script qui écoute `skill.activated`.

L'onglet **Arbre** renomme ou supprime l'arbre. L'onglet **Niveaux** règle la courbe d'XP, les points et si les joueurs peuvent reprendre leurs compétences. Chaque modification est **une étape que vous pouvez annuler** avec Ctrl+Z. Une modification que le jeu ne pourrait pas utiliser (identifiant répété, prérequis circulaires) est refusée et la raison s'affiche en haut de la fenêtre.

## Essayer l'arbre

L'onglet **Progression** donne de l'XP, des points ou un rang gratuit à un profil, débloque et rembourse la compétence sélectionnée, et réinitialise le profil. Les couleurs de la grille suivent ce profil. Ces actions sont aussi annulables.

## Donner des compétences à un personnage

Ajoutez un composant **Compétences** à l'objet. Ses emplacements choisissent la compétence active de chaque commande, et **Compétences de départ** liste celles qu'il a dès le début.

## Écrire les textes

Le champ **Texte** sous une clé contient ce que le joueur lit, dans la langue actuelle du jeu. Tant qu'une clé n'a pas de texte, une ligne jaune dit que le joueur voit `!!clé!!` : écrivez le texte dans ce champ. Il est enregistré aussitôt dans `Assets/strings.properties`, ou dans `strings_fr.properties` quand le jeu est en français et que ce fichier existe. Ctrl+Z l'annule.

## En ligne de commande

Les mêmes actions existent comme opérations pour la CLI et le MCP : `skills.list`, `skills.define`, `skills.rename`, `skills.unlock`, `skills.refund`, `skills.reset` et `skills.grant`. `text.list` donne ces textes et ceux qui manquent, et `text.set` en écrit un.
