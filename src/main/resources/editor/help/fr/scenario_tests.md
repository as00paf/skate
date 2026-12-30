# Tests

La fenêtre Tests liste les scénarios de votre projet et les lance sans figer l'éditeur. Un scénario est un fichier `*.scenario.json` du dossier `Scenarios` du projet : il joue une scène pendant quelques images avec des entrées, puis vérifie ce qui s'est passé.

## Ce qu'elle montre

- **La liste** : chaque scénario avec son résultat, **PASS** ou **FAIL**, ou **SKIP** pour un scénario que cette fenêtre ne peut pas vérifier : il demande une fenêtre de jeu, ou il compare des images. Son détail donne la raison.
- **Le détail** du scénario sélectionné : chaque attente avec sa ligne dans le fichier et la raison de l'échec.
- **La planche de comparaison** : pour un scénario dont des images attendues ont échoué, la référence, la capture et la différence côte à côte. Seul `skate test` capture et compare les images ; la fenêtre montre la planche du dernier lancement.

## Comment l'utiliser

1. Appuyez sur **Alt+F9**, ou ouvrez Tests depuis le menu Affichage.
2. Cliquez sur **Tout lancer**, ou sélectionnez un scénario et cliquez sur **Lancer**.
3. Cliquez sur un scénario pour lire son résultat.
4. Si une image modifiée est voulue, lancez `skate test --update-baselines` pour l'accepter.

## Fenêtres liées

- [Console](console.md) : le journal du lancement du scénario.
- [Projet](project.md) : où se trouve le dossier Scenarios.
