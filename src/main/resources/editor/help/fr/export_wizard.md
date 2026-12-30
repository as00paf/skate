# Exporter le projet

Exporter le projet construit une copie de votre jeu que d'autres peuvent jouer sans l'éditeur. C'est l'étape entre « ça marche chez moi » et « je l'envoie à un ami ».

## Ce que c'est

L'export rassemble les scènes et ressources dont votre jeu a besoin, les met dans un seul fichier (`game.bin` avec un `manifest.json`) et, pour un build Windows, ajoute le programme du jeu sous forme d'un `.exe` au nom de votre projet. Le `.exe` a l'icône du projet et contient son propre Java : les joueurs n'ont rien à installer. Le résultat va dans un dossier de sortie que vous choisissez.

Il y a cinq cibles :

- **Build Windows** : un dossier de jeu complet que vous pouvez zipper et partager. Il a besoin du programme du jeu (le **jar du jeu**). Si la fenêtre ne le trouve pas, lancez `gradlew gameJar` dans le dossier du code source du moteur ou choisissez un jar vous-même.
- **Build Linux** : le programme du jeu pour Linux et `run-game.sh`, qui le démarre. Les joueurs ont besoin de Java 17 ou plus récent.
- **Build macOS** : la même chose pour macOS (Intel et Apple silicon). Les joueurs ont besoin de Java 17 ou plus récent.
- **Android** : un APK à installer sur un appareil, ou un App Bundle pour Google Play. Il a besoin du SDK Android et du modèle de lecteur Android du moteur ; l'identifiant du paquet et le keystore de signature sont dans les [Paramètres du projet](project_settings.md) > **Android**.
- **Pack de ressources seul** : seulement `game.bin` et `manifest.json`, pour un programme de jeu existant.

## Comment l'utiliser

1. Enregistrez votre travail et choisissez **Fichier > Exporter le projet**, ou cliquez sur le bouton **Exporter** en haut à droite de l'éditeur, à gauche de l'engrenage des paramètres.
2. Choisissez la **Cible**.
3. Cochez les **Scènes** à inclure. La scène de démarrage est toujours incluse.
4. Réglez les options :
   - **Compresser les ressources** rend le build plus petit mais un peu plus lent à charger.
   - **Ressources référencées seulement** laisse de côté les fichiers qu'aucune scène, aucun préfab ni aucun réglage n'utilise.
   - **Inclure l'export vidéo** (Windows, Linux et macOS) livre le programme FFmpeg et sa licence, pour que les joueurs enregistrent leurs replays en vidéos MP4. Sans lui, leurs vidéos sont de gros fichiers `.avi`. Si l'éditeur ne trouve pas de build FFmpeg, l'export indique où il a cherché.
5. Choisissez le **Dossier de sortie**, ou cliquez sur **Par défaut**. Ne choisissez pas le dossier du projet lui-même.
6. Cliquez sur **Exporter** et attendez la fin des étapes : enregistrement, collecte, empaquetage, vérification et copie. **Annuler** (ou Échap) arrête l'export ; un export précédent dans le même dossier fonctionne toujours.
7. Une fois fini, cliquez sur **Ouvrir le dossier** pour voir le résultat. Double-cliquez sur le `.exe` pour jouer. Un build Debug contient aussi `run-debug.bat`, qui garde la console ouverte si le jeu plante.

Le `.exe` est créé avec `jpackage`, fourni avec un JDK 17 ou plus récent. Si l'éditeur tourne sur un Java qui ne l'a pas, faites pointer `JAVA_HOME` vers un JDK : en attendant, l'export affiche un avertissement et écrit `run-game.bat` à la place, ce qui demande Java sur la machine du joueur.

Le jeu démarre avec le moteur graphique choisi dans les [Paramètres du projet](project_settings.md). Vulkan est expérimental : testez le jeu exporté avant de le partager.

Si l'export échoue, la fenêtre explique pourquoi et quoi faire. **Retour aux options** permet de changer un réglage et de réessayer.

## Fenêtres liées

- [Paramètres du projet](project_settings.md) : scène de démarrage, moteur graphique et qualité.
- [Shell](shell.md) : vérifier ou empaqueter le projet avec la CLI Skate.
- [Console](console.md) : les détails d'un export qui a échoué.
