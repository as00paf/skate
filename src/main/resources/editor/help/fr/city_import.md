# Ville depuis OpenStreetMap

Ville depuis OpenStreetMap construit une ville en 3D à partir de vraies données cartographiques : bâtiments, routes et chemins, parcs et eau, et un plan de sol. C'est un moyen rapide d'avoir un vrai plan de rues où rider.

## Ce que c'est

Vous choisissez une zone sur une carte. L'éditeur télécharge une fois les données OpenStreetMap de cette zone (un instantané), puis construit la ville : des modèles découpés en blocs, des matériaux que vous pouvez modifier, des collisions et un préfabriqué. Le préfabriqué est ajouté à la scène ouverte.

Les données sont © les contributeurs d'OpenStreetMap, sous licence ODbL. L'éditeur l'inscrit dans les crédits du projet, que le jeu exporté inclut.

## Comment l'utiliser

1. Ouvrez un projet et choisissez **Fichier > Importer une ville d'OpenStreetMap...**.
2. Choisissez la zone, de l'une de ces façons :
   - Collez un lien openstreetmap.org ou des coordonnées comme `48.8566, 2.3522` dans **Où** et appuyez sur **Aller**.
   - Tapez un lieu dans la recherche et appuyez sur **Rechercher**, puis cliquez sur un résultat.
   - Cochez **Sélectionner une zone** et glissez sur la carte. Glissez les coins ou les bords de la zone pour la redimensionner, et son intérieur pour la déplacer.
   - Cliquez sur une **Taille** pour placer un carré de cette taille au centre de la carte.
   - Cliquez sur **Utiliser l'exemple** pour une zone de Barcelone fournie, sans réseau.
3. Cliquez sur **Récupérer**. La carte montre alors les bâtiments, routes et parcs trouvés, et la grille des blocs.
4. Choisissez ce qu'il faut **Inclure**, combien **Simplifier**, et quelles parties ont des **Collisions**. La ligne en dessous indique les blocs et les triangles.
5. Cliquez sur **Générer**. La ville est écrite dans le projet et ajoutée à la scène. **Édition > Annuler** la retire de la scène ; ses fichiers restent dans le projet.

Déplacer la carte : glissez-la, zoomez avec la molette, double-cliquez pour zoomer, ou utilisez les flèches.

Une zone fait au plus 4 km². Si le projet utilise le moteur physique Simple, les collisions sont des boîtes et donc approximatives. Si vous changez de moteur physique plus tard, la fenêtre liste les villes à **Régénérer** : cela fonctionne hors ligne à partir de leurs données enregistrées.

Une ville générée reste dans l'onglet **Données** du [Navigateur de ressources](asset_browser.md). **Ouvrir dans la fenêtre Ville** y rappelle sa zone, son nom et ses options : **Générer** la reconstruit alors, sans l'ajouter de nouveau à la scène. Le Navigateur de ressources affiche aussi **Obsolète** sur une ville construite pour un autre moteur physique, avec **Régénérer la ville** dans son menu.

Les tuiles de la carte viennent d'OpenFreeMap. Vous pouvez utiliser votre propre fournisseur de tuiles, changer de serveur Overpass ou vider le cache de la carte dans les [Préférences de l'éditeur](editor_settings.md), page **Carte**.

## Fenêtres liées

- [Navigateur de ressources](asset_browser.md) : les modèles, matériaux et préfabriqué générés, et les données enregistrées de chaque ville à ouvrir ou régénérer.
- [Préférences de l'éditeur](editor_settings.md) : tuiles de la carte, serveur Overpass, cache de la carte.
