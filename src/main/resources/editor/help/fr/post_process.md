# Post-traitement

Les effets de post-traitement modifient toute l'image une fois la scène dessinée : une lueur autour des lumières vives, des bords plus doux, des coins plus sombres. Cette fenêtre les règle pour tout le projet et, si vous le souhaitez, autrement pour une scène.

## Valeurs du projet et surcharges de scène

- **Valeurs du projet** : les valeurs utilisées par toutes les scènes. Elles sont enregistrées avec le projet.
- **Cette scène** permet à la scène ouverte d'utiliser sa propre valeur pour n'importe quel réglage. Cliquez sur **Ajouter une surcharge de scène**, puis cochez la case devant un réglage pour donner à la scène sa propre valeur. Les réglages non cochés suivent les valeurs du projet, même si vous les changez plus tard.

Décocher une case garde la valeur de la scène : la recocher la fait revenir. **Effacer les surcharges** décoche toutes les cases ; **Retirer la surcharge de scène** supprime les valeurs de la scène.

## Les effets

- **SSAO** assombrit les creux et les coins où la lumière est bloquée.
- **Lueur** fait briller les zones lumineuses. **Seuil** fixe la luminosité à partir de laquelle un pixel brille.
- **Tonemapping** et **Gamma** ajustent la luminosité et les couleurs. La scène applique déjà les deux : laissez-les désactivés sauf si votre scène a besoin d'une seconde passe.
- **FXAA** adoucit les bords crénelés.

## Qualité graphique

La qualité graphique du projet peut désactiver les effets coûteux : Basse désactive SSAO, Lueur et FXAA, Moyenne désactive SSAO. Elle ne change jamais vos valeurs. Un effet désactivé par la qualité l'indique sous son titre.

## Annuler

Chaque modification s'annule avec Ctrl+Z. Faire glisser un curseur compte pour une seule étape, quelle que soit la durée. Activer ou désactiver un effet dans la fenêtre [Graphe de rendu](render_graph.md) modifie les mêmes valeurs enregistrées : celle de la scène si elle la surcharge, sinon celle du projet.

## Fenêtres liées

- [Graphe de rendu](render_graph.md) : voir la passe de post-traitement et activer ou désactiver les effets.
- [Paramètres du projet](project_settings.md) : la qualité graphique.
