# Poupée de chiffon

Un **ragdoll** change un personnage en corps physiques reliés à ses os, pour qu'il tombe, roule et s'affaisse comme un corps au lieu de jouer une animation.

## Ce que c'est

Le composant **Poupée de chiffon** (ragdoll) a besoin d'un **Squelette** sur le même objet. Pendant le jeu, le personnage reste animé jusqu'à ce qu'il devienne inerte :

- après **Ragdoll après (s)** secondes de jeu, si cette valeur est positive ou nulle ;
- ou quand un script appelle `goLimp()` (la physique pilote les os), `power()` (inerte, avec des moteurs d'articulation qui tirent vers la pose de l'animation) ou `recover()` (retour à l'animation).

Sans profil, le ragdoll est **automatique** : ses corps et articulations sont construits à partir du squelette au lancement du jeu. Un **profil** liste chaque corps (son os, sa forme et sa taille) et chaque articulation (ses limites), pour que vous puissiez les régler.

## Comment l'utiliser

1. Sélectionnez un personnage avec un **Squelette**, cliquez sur **Ajouter un composant** dans [Propriétés](properties.md) et ajoutez **Poupée de chiffon**. Il fonctionne déjà, en automatique.
2. Pour le régler, cliquez sur **Partir du squelette** sur la carte : la disposition automatique devient le profil, prête à modifier. Ou choisissez une **Ressource de profil** `.ragdoll.json` du dossier Data.
3. Réglez **Masse totale** (kg) et **Force des moteurs** (la force avec laquelle un ragdoll motorisé tire vers sa pose).
4. Ouvrez **Avancé > Corps et articulations** pour modifier chaque corps et articulation.
5. Cliquez sur **Enregistrer le profil** pour écrire le profil dans un fichier `.ragdoll.json` que d'autres personnages peuvent utiliser. **Automatique** revient à la disposition automatique.

Chaque changement peut être annulé avec **Ctrl+Z**.

## Fenêtres liées

- [Propriétés](properties.md) : où la Poupée de chiffon se modifie.
