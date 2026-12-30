# Vidéo vers animation

Vidéo vers animation transforme la vidéo d'une personne en animation pour votre personnage. Filmez-vous en train de faire un mouvement, et le personnage pourra le refaire. C'est ce qu'on appelle la **capture de mouvement**, ou **mocap**.

## Ce que c'est

La fenêtre regarde la vidéo image par image, trouve la pose de la personne (tête, bras, jambes) et construit un **clip d'animation** pour le squelette du personnage. Tout se passe sur votre ordinateur : rien n'est envoyé en ligne.

Vous pouvez aussi importer un fichier de mocap créé par un autre programme (BVH, FBX ou glTF).

La détection de pose utilise Python avec la bibliothèque MediaPipe. Vous les installez une seule fois sur votre ordinateur. À son ouverture, la fenêtre les vérifie et affiche le résultat en haut.

## Installation (une seule fois)

Si le haut de la fenêtre indique **Prêt**, passez cette partie.

1. Installez **Python 3.10 ou plus récent** depuis https://www.python.org/downloads/. Sous Windows, cochez **Add python.exe to PATH** dans l'installateur.
2. Ouvrez un terminal (ou la fenêtre [Shell](shell.md)) et installez les deux paquets :

```
python -m pip install mediapipe opencv-python
```

3. De retour dans cette fenêtre, cliquez sur **Vérifier la configuration**. La première fois, le modèle de pose (environ 30 Mo) est aussi téléchargé. Il est conservé pour tous vos projets.

Si cela ne fonctionne pas :

- **Python est introuvable**, mais vous l'avez installé : fermez l'éditeur et ouvrez-le de nouveau, ou ouvrez **Configuration** et tapez le chemin complet de `python.exe` dans **Python**. Le `python` que Windows propose par le Microsoft Store n'est qu'un raccourci, pas un vrai Python.
- **Vous utilisez un environnement virtuel** : tapez le chemin de son `python.exe` dans **Python**, par exemple `C:\skate-mocap\Scripts\python.exe`, et installez les paquets avec ce Python.
- **Pas d'Internet sur cet ordinateur** : téléchargez `pose_landmarker_heavy.task` depuis la page MediaPipe Pose Landmarker sur un autre, copiez-le ici et choisissez-le dans **Fichier de modèle**. Sinon, laissez **Fichier de modèle** vide.
- **MediaPipe n'a pas pu ouvrir le modèle de pose** : mettez les paquets à jour avec `python -m pip install --upgrade mediapipe opencv-python`. Sous Linux, installez aussi `libgles2`.

## Comment l'utiliser

1. Vérifiez que le haut de la fenêtre indique **Prêt**. Sinon, suivez les étapes ci-dessus.
2. Cliquez sur **Choisir une vidéo...** et prenez une vidéo (mp4, mov, avi, mkv ou webm). Un plan net, en pied, avec une seule personne marche le mieux.
3. Déplacez le curseur **Image** pour vérifier que la pose détectée suit la personne.
4. Réglez les options :
   - **Personnage** : le skateur, ou l'objet sélectionné s'il a un squelette.
   - **Lissage** : enlève les tremblements. Trop de lissage peut adoucir les mouvements rapides.
   - **Déplacement de la racine** : fait avancer le personnage dans la scène comme la personne. Désactivé, le mouvement reste sur place.
   - **Bloquer les pieds** : garde les pieds plantés tant qu'ils touchent le sol.
5. Cliquez sur **Créer l'animation** et attendez. **Annuler** l'arrête.
6. Le clip est enregistré dans `Assets/Animations`. Cliquez sur **Afficher dans Projet** pour le trouver, puis faites-le glisser sur un objet qui a un **Animator**.

Si seule une petite partie du mouvement correspond aux os du personnage, la fenêtre vous prévient. Essayez une vidéo plus nette ou un autre personnage.

## Fenêtres liées

- [Navigateur de ressources](asset_browser.md) : les animations du projet.
- [Projet](project.md) : le nouveau clip dans `Assets/Animations`.
- [Propriétés](properties.md) : l'Animator qui joue le clip.
