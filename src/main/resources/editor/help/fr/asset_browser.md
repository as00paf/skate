# Navigateur de ressources

Le Navigateur de ressources est l'étagère des choses que vous pouvez mettre dans vos scènes : modèles 3D, textures, sons, animations et préfabs. Il les montre par type, avec un aperçu, pour que vous les trouviez sans savoir dans quel dossier ils se trouvent.

## Ce que c'est

Une **ressource** est un fichier utilisé par votre jeu. Le Navigateur de ressources liste les ressources du projet ouvert dans des onglets par type, avec un champ de recherche en haut. Contrairement à la fenêtre [Projet](project.md), il cache les fichiers qui ne sont pas des ressources, comme les fichiers de réglages.

Il y a un onglet par type : **Modèles**, **Animations**, **Textures**, **Matériaux**, **Sons**, **Scripts**, **Shaders**, **Polices**, **Données**, **Prefabs** et **Objets**. Un onglet liste chaque fichier de son type où qu'il soit dans le dossier `Assets` du projet : un fichier déplacé apparaît toujours. Les images du propre dossier d'un modèle sont cachées de **Textures**, sauf si vous cochez **Afficher les textures des modèles**. Les fichiers ajoutés avec un autre programme apparaissent quand vous revenez dans l'éditeur. Un modèle ou une texture illisible a un X comme vignette ; la [Console](console.md) dit pourquoi.

Les ressources par défaut du moteur sont listées aussi, avec un badge :

- **Moteur** : pas copiée dans le projet ; le jeu utilise le fichier du moteur.
- **Copie du moteur** : une copie dans votre projet ; le jeu utilise votre copie. **Modifiée** veut dire que vous l'avez changée, **Mise à jour disponible** que le fichier du moteur a changé depuis la copie.

Faites un clic droit sur une entrée **Moteur** et choisissez **Copier dans le projet** pour avoir votre propre copie à modifier. Faites un clic droit sur une copie **Modifiée** ou avec une **Mise à jour disponible** et choisissez **Remplacer par la version du moteur** pour revenir au fichier du moteur. Les deux s'annulent avec **Ctrl+Z**, modifications comprises ; une copie que vous avez changée depuis est gardée telle quelle. Quand des copies jamais modifiées ont une version plus récente dans le moteur, une ligne en haut du Navigateur de ressources propose **Mettre à jour** pour toutes à la fois ; les copies modifiées ne sont jamais mises à jour sans votre accord.

Un **préfab** est un objet enregistré avec tous ses composants, que vous pouvez placer encore et encore. Pour en faire un, faites un clic droit sur un objet dans la [Hiérarchie](hierarchy.md) et choisissez **Créer un prefab** : il est dans l'onglet **Prefabs**, sous **Dans ce projet**. Les copies placées restent liées au préfab et suivent ses changements.

## Comment l'utiliser

1. Choisissez un onglet, ou tapez une partie d'un nom dans le champ de recherche.
2. Faites glisser un modèle ou un préfab dans la [Vue du jeu](game_viewport.md) pour le placer dans la scène. Une texture déposée là où il n'y a pas d'objet devient un carré plat texturé.
3. Faites glisser une texture, un son ou une animation sur un objet, quel que soit l'outil actif, ou sur un champ de [Propriétés](properties.md) pour l'utiliser là. Une animation demande un objet qui a un squelette.
4. Faites un clic droit sur une ressource pour d'autres actions :
   - **Apparaître dans la scène** place un préfab dans la scène courante.
   - **Appliquer à la sélection** (sur une texture ou une animation) l'utilise sur chaque objet sélectionné qui a un modèle ou un squelette, et **Ajouter à la sélection** le fait pour un son.
   - **Ouvrir dans l'éditeur d'animation** lit un clip `.skanim`, et **Ouvrir dans l'Animator** montre un contrôleur. Un double-clic fait de même.
   - **Propriétés** (sur une texture ou un son du projet) montre ses réglages d'importation dans [Propriétés](properties.md).
   - **Afficher dans le dossier** ouvre son dossier dans l'explorateur de fichiers.
   - **Créer les données de fracture** (sur un modèle de l'onglet Modèles) enregistre les morceaux d'un modèle déjà découpé en parties, par exemple avec Cell Fracture dans Blender, dans `<modèle>.skfracture` à côté de lui. Les parties nommées « anchor » restent fixes. La [Console](console.md) liste les parties écartées ou mesurées par leur boîte englobante.
   - **Ouvrir dans la fenêtre Ville** et **Régénérer la ville** (sur une ville générée de l'onglet Données, voir plus bas).
   - **Ouvrir dans l'éditeur externe** l'ouvre dans un autre programme, comme un logiciel de dessin.
   - **Supprimer** retire le fichier lui-même, et demande d'abord quand une scène ou un autre fichier l'utilise. Les ressources du moteur n'ont pas **Supprimer**. Pour renommer ou déplacer un fichier, utilisez la fenêtre [Projet](project.md).
5. Chaque placement et chaque suppression s'annule avec **Ctrl+Z**.

### Villes générées

Une ville créée avec [Ville depuis OpenStreetMap](city_import.md) apparaît dans l'onglet **Données** par ses données de carte enregistrées, `<ville>.osm.json`, avec une icône de ville. Ses modèles, matériaux et préfab sont dans leurs propres onglets.

- Double-cliquez dessus, ou clic droit › **Ouvrir dans la fenêtre Ville**, pour ouvrir la fenêtre sur sa zone, son nom et ses options, hors ligne. **Générer** reconstruit alors cette ville ; si vous changez son nom ou sa zone, une nouvelle ville est créée.
- Clic droit › **Régénérer la ville** la reconstruit pour le moteur physique du projet, avec les options de sa dernière construction. Les scènes qui l'utilisent montrent la ville reconstruite à leur prochaine ouverture.
- **Obsolète** sous son nom signifie qu'elle a été construite pour un autre moteur physique et que ses collisions ne conviennent plus : régénérez-la.

Faites un clic droit dans un espace vide de l'onglet **Modèles** et choisissez **Importer une ville d'OpenStreetMap...** pour en créer une.

Pour obtenir de nouvelles ressources gratuites, utilisez la [Boutique de ressources](asset_store.md). Pour transformer une vidéo en animation, utilisez [Vidéo vers animation](video_to_animation.md).

## Fenêtres liées

- [Projet](project.md) : tous les fichiers du projet.
- [Boutique de ressources](asset_store.md) : télécharger des modèles, textures et autres gratuitement.
- [Ville depuis OpenStreetMap](city_import.md) : construire une ville à partir de données de carte.
- [Propriétés](properties.md) : les champs qui utilisent des ressources.
