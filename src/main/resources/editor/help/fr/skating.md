# Skate

Le skate est intégré au moteur, comme la nage. Tous les projets peuvent s'en servir : inutile de partir du modèle Skate ou d'ajouter un module. Ses systèmes ne travaillent que si la scène contient un skateur, donc un jeu sans skate ne paie rien pour lui.

## Ajouter un skateur à la scène

Le plus rapide est d'utiliser les prefabs tout prêts :

1. Ouvrez le [Navigateur de ressources](asset_browser.md) et son onglet **Prefabs**.
2. Dans le groupe **Joueur**, cliquez sur **Skateur**. Un skateur apparaît dans la scène.
3. Cliquez sur **Planche** pour ajouter une planche à côté.
4. Appuyez sur **F5** pour jouer. Approchez-vous de la planche et appuyez sur **E** (manette : **Y**) pour monter dessus.

Le prefab Skateur a déjà tout ce qu'il lui faut : un modèle, des animations, la physique, la nage et les composants de skate.

## Faire skater votre propre personnage

Pour faire skater un autre personnage, sélectionnez-le dans la [Hiérarchie](hierarchy.md) et utilisez **Ajouter un composant** dans les [Propriétés](properties.md). Les composants de skate sont dans le groupe **Jouabilité** :

- **État du skate** : la machine à états de la glisse et ses réglages (Poussée, Glisse, Air, Grind, Manual, Chute, Figures...) ;
- **Combo de skate** : enchaîne les figures en combos ;
- **Entrée des figures de skate** : lit le stick et les boutons des figures.

Le moteur ne fait skater un objet que s'il a ces trois composants, plus **Contrôleur de joueur**, **État des entrées**, **État au sol** et un **Corps rigide**. S'il en manque un, l'objet ne skate pas et rien ne casse.

## Commandes

Sur la planche, seule une **manette** joue, avec les commandes de Skate d'EA : **A** et **X** poussent du pied gauche et du pied droit, le stick gauche tourne et **B** freine. Tirez le stick droit vers vous pour vous accroupir, puis lancez-le : en haut pour un ollie, en haut à droite pour un kickflip, en haut à gauche pour un heelflip, le long du bord vers un côté pour un shove-it. À moitié en arrière ou en avant, c'est un manual. En l'air, maintenez **LT** ou **RT** pour attraper la planche de la main gauche ou droite, ou les deux : plus vous tenez longtemps, plus vous marquez de points, mais lâchez-la avant d'atterrir. Pour un skateur goofy, la gauche et la droite du stick droit sont inversées. À pied, dans les menus et pour la caméra, le clavier et la souris marchent aussi.

Un joueur sans manette peut marcher. Le modèle Skate affiche un message quand il monte sur la planche. Changez les boutons dans **Raccourcis clavier**, catégorie Skate.

## Réglages

Sélectionnez le skateur et ouvrez les sections de **État du skate** dans les [Propriétés](properties.md) : chaque valeur a une infobulle. Modifiez des valeurs en jouant pour sentir la différence, puis arrêtez et fixez-les pour de bon : les changements faits pendant le jeu ne sont pas gardés.

## Votre propre affichage du score

Le moteur n'a pas d'interface de skate : votre jeu affiche les figures et les scores à sa façon. Quand une figure est réussie, le moteur publie l'événement `trick.completed` avec le nom de la figure, son score et son style.
