# Boutique de ressources

La Boutique de ressources apporte du contenu 3D gratuit dans votre projet : modèles, textures, matériaux et images d'environnement. Inutile de fabriquer vous-même chaque rocher et chaque mur.

## Ce que c'est

La boutique réunit plusieurs bibliothèques gratuites :

- **Poly Haven** et **ambientCG** : l'éditeur télécharge les fichiers pour vous.
- **Kenney** et **Quaternius** : des packs sélectionnés. Vous téléchargez le zip sur leur site, et l'éditeur l'importe.
- **NVIDIA SimReady** : des objets réalistes de NVIDIA, au format USD. L'éditeur les convertit en glTF avec Blender à l'import, il vous faut donc Blender 4.2 ou plus récent (son chemin est dans les [Paramètres de l'éditeur](editor_settings.md)). Certains matériaux peuvent paraître plus simples que dans les aperçus de NVIDIA.

Gratuit ne veut pas toujours dire « sans conditions ». Chaque élément a une **licence** qui dit comment vous pouvez l'utiliser et si vous devez citer l'auteur. La boutique note la licence et l'auteur de tout ce que vous importez dans la liste d'**attributions** du projet.

## Comment l'utiliser

1. Ouvrez l'onglet **Parcourir**. Choisissez une **Source** et un **Type**, puis tapez un mot dans le champ de recherche et appuyez sur **Entrée**.
2. Cliquez sur un élément pour voir son aperçu, son auteur et sa licence.
3. Cliquez sur **Importer**. Les fichiers vont dans leur dossier de type : un modèle dans `Assets/Models/<élément>/`, les cartes d'un jeu de textures dans `Assets/Textures/<élément>/` avec son matériau dans `Assets/Materials/<élément>.skmat`, une texture seule ou un HDRI dans `Assets/Textures/<élément>.<ext>`. Ils apparaissent dans le [Navigateur de ressources](asset_browser.md). **Ctrl+Z** retire l'import.
4. Pour Kenney et Quaternius, ouvrez la page du pack, téléchargez le zip, puis utilisez **Importer un pack téléchargé...** et choisissez le zip.
5. Ouvrez l'onglet **Attributions** pour voir ce que votre jeu doit citer. Copiez-le dans les crédits de votre jeu avant de le publier.

## Fenêtres liées

- [Navigateur de ressources](asset_browser.md) : utiliser ce que vous avez importé.
- [Projet](project.md) : les fichiers importés dans `Assets/Models`, `Assets/Textures` et `Assets/Materials`.
