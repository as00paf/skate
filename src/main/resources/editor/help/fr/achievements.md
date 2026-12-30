# Succès

La fenêtre Succès modifie les succès du jeu, enregistrés dans `Assets/Data/game.achievements` (un fichier par jeu). Ouvrez-la depuis **Vue > Fenêtres > Projet > Succès**.

## Modifier les succès

**Ajouter un succès** en ajoute un. Ouvrez-le pour régler :

- **Id** : le nom utilisé par les scripts. Changez-le aussi dans les scripts quand vous le renommez.
- **Clé du titre** et **Clé de la description** : des clés des textes du jeu. Le texte de chacune est dessous.
- **Objectif** : la progression qui le débloque ; 1 pour un succès débloqué d'un coup.
- **Compteur** : le nom d'un compteur dont le total est la progression, s'il y en a un.
- **Points**, **Icône** et **Caché** : sa valeur, l'image de son message de déblocage, et si les listes cachent son texte tant qu'il n'est pas débloqué.
- **Succès Steam** : le nom Steam qui se débloque avec lui. Ajoutez les noms dans **Paramètres du projet > Steam**, comme dans Steamworks.

**Monter**, **Descendre** et **Supprimer** réordonnent et suppriment les succès. Chaque modification est **une étape que vous pouvez annuler** avec Ctrl+Z.

## Débloquer depuis un script

`ctx.achievements.unlock("id")` débloque un succès d'un coup. `ctx.achievements.report("id")` ajoute 1 à sa progression. `ctx.achievements.goal("id")` lit son but.

## Essayer un succès

**Débloquer** le débloque comme le ferait le code du jeu, et **Réinitialiser** efface sa progression. **Tout réinitialiser** réinitialise tous les succès. Ces actions s'annulent aussi. La fenêtre et la **lecture** partagent cette progression : réinitialisez un succès pour le débloquer de nouveau à la lecture suivante. Elle dure jusqu'à la fermeture de l'éditeur et n'est pas enregistrée dans le projet. Quand Steam est lancé, le succès Steam lié change aussi sur votre compte.

## Écrire les textes

Le champ **Texte** sous une clé contient ce que le joueur lit, dans la langue actuelle du jeu. Tant qu'une clé n'a pas de texte, une ligne jaune dit que le joueur voit `!!clé!!` : écrivez le texte dans ce champ. Il est enregistré aussitôt dans `Assets/strings.properties`, ou dans `strings_fr.properties` quand le jeu est en français et que ce fichier existe. Ctrl+Z l'annule.

## En ligne de commande

Les mêmes actions existent comme opérations pour la CLI et le MCP : `achievements.list`, `achievements.define`, `achievements.unlock` et `achievements.reset`. `text.list` donne ces textes et ceux qui manquent, et `text.set` en écrit un.
