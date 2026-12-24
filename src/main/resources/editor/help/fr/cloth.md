# Tissu

Le **tissu** fait bouger les drapeaux, les bannières et les vêtements avec le vent et avec l'objet auquel ils sont suspendus.

## Ce que c'est

Il y a deux façons de l'utiliser :

- Un **vêtement** : un objet d'équipement dont le modèle est lié aux os du porteur, comme une veste ou une cape. Un drapeau qui a son propre modèle se fait de la même façon : le modèle est lié à un os de son mât, et le mât le porte (voir **[Nature] Flag** dans le Feature Showcase). Les réglages du tissu sont dans son fichier `.item.json`. La partie du modèle sous la **coupe** (un os et un décalage) bouge comme du tissu, le reste suit les os.
- Une **nappe** : le composant **Tissu** sur un objet. Elle pend du bord supérieur de l'objet et s'affiche d'elle-même, pour un drapeau, une bannière ou un rideau sans modèle (voir **[Nature] Banner** dans le Feature Showcase).

Les deux sont animés par le vent du composant **Environnement** de la scène et par leur propre vitesse.

## Comment faire une nappe

1. Sélectionnez un objet, cliquez sur **Ajouter un composant** dans [Propriétés](properties.md) et ajoutez **Tissu**.
2. Cliquez sur le préréglage **Drapeau** ou **Cape**, puis réglez **Largeur** et **Hauteur** en mètres.
3. Activez **Simuler dans l'éditeur** pour le voir bouger sans lancer le jeu.
4. Ajustez **Traînée**, **Échelle du vent**, **Amortissement** et **Masse**. Les autres réglages sont sous **Avancé**.

Pour donner une couleur ou une image à la nappe, ajoutez un **Rendu de maillage** à l'objet, laissez son modèle vide et cliquez sur **Remplacer le matériau**. Le haut de l'image est le bord auquel la nappe est suspendue. Les deux faces sont éclairées ; l'image est inversée au dos. Le Rendu de maillage règle aussi si la nappe projette une ombre.

Pour suspendre la nappe par un autre bord, comme un drapeau à son mât, tournez l'objet : 90° sur Z met le bord fixé à la verticale.

Si vous changez l'échelle de l'objet, cliquez sur **Reconstruire le tissu** pour que le tissu prenne sa nouvelle taille.

## Comment faire un vêtement

1. Sélectionnez le fichier de l'objet dans la fenêtre [Projet](project.md). Dans [Propriétés](properties.md), activez **Déformé**, puis **Simulé** sous **Tissu**.
2. Cliquez sur un préréglage : **Veste**, **Chemise**, **Cape**, **Jupe** ou **Drapeau**.
3. Déplacez la coupe avec **Libre sous l'os** et **Décalage libre**, et réglez jusqu'où l'ourlet peut bouger avec **Distance max. en bas**.
4. Cliquez sur **Vérifier le tissu**. Le tissu est construit et ses problèmes sont listés, par exemple aucun sommet sous la coupe, ou plus d'os que certains téléphones ne peuvent afficher.
5. Cliquez sur **Appliquer**. Les personnages qui portent l'objet le remettent.

Pour l'observer, sélectionnez le personnage : **Tissus portés**, sous son composant d'équipement, propose **Simuler dans l'éditeur** et **Reconstruire le tissu** pour chaque vêtement. Cet aperçu n'est pas enregistré.

## Ce que montre la vue

Quand l'objet, ou le personnage qui porte le vêtement, est sélectionné en mode édition :

| Couleur | Signification |
|---|---|
| Marques et ligne orange | Particules fixées : le bord auquel le tissu est suspendu, où un vêtement est coupé |
| Marques bleues | Particules libres |
| Lignes blanches | Les fils du tissu |
| Cercles verts | La distance dont chaque particule peut s'écarter de sa place de repos. Absents quand elle dépasse le quart de la taille du tissu |
| Capsules violettes | Les parties du corps qui repoussent le tissu |

## Fenêtres liées

- [Propriétés](properties.md) : où le tissu se modifie.
- [Projet](project.md) : où sont les fichiers d'objet.
