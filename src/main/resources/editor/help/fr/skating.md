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

Pour faire skater un autre personnage, sélectionnez-le dans la [Hiérarchie de la scène](hierarchy.md) et utilisez **Ajouter un composant** dans les [Propriétés](properties.md). Les composants de skate sont dans le groupe **Jouabilité** :

- **État du skate** : la machine à états de la glisse et ses réglages (Poussée, Glisse, Air, Grind, Manual, Chute, Figures...) ;
- **Combo de skate** : enchaîne les figures en combos ;
- **Entrée des figures de skate** : lit le stick et les boutons des figures.

Le moteur ne fait skater un objet que s'il a ces trois composants, plus **Contrôleur de joueur**, **État des entrées**, **État au sol** et un **Corps rigide**. S'il en manque un, l'objet ne skate pas et rien ne casse.

## Commandes et menu pause

Le clavier joue de la même façon avec tous les schémas de commandes : **W** pousse, **S** freine, **A** et **D** tournent, **Espace** fait un ollie et **J** un flip (touches nommées selon le clavier américain : sur AZERTY, **W** et **A** sont les touches **Z** et **Q**). À la manette, le menu pause (**Échap**) propose **Commandes** (Flick-it, Pieds ou Boutons) et **Entrée** (Auto, Clavier ou Manette). Ces deux lignes n'apparaissent que si la scène contient un skateur ; le choix est enregistré et repris à la partie suivante.

## Réglages

Sélectionnez le skateur et ouvrez les sections de **État du skate** dans les [Propriétés](properties.md) : chaque valeur a une infobulle. Modifiez des valeurs en jouant pour sentir la différence, puis arrêtez et fixez-les pour de bon : les changements faits pendant le jeu ne sont pas gardés.

## Votre propre affichage du score

Le moteur n'a pas d'interface de skate : votre jeu affiche les figures et les scores à sa façon. Quand une figure est réussie, le moteur publie l'événement `trick.completed` avec le nom de la figure, son score et son style.
