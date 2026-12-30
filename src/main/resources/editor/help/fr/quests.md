# Quêtes

La fenêtre Quêtes modifie les quêtes du jeu, enregistrées dans `Assets/Data/game.quests` (un fichier par jeu). Ouvrez-la depuis **Vue > Fenêtres > Projet > Quêtes**.

## Modifier les quêtes

**Ajouter une quête** en crée une. Ouvrez une quête pour régler son **Id** (son nom dans les scripts), les clés de son titre et de sa description (clés de textes, traduites par votre jeu), les quêtes qu'elle **exige** (identifiants séparés par des virgules), et si elle est **Dans l'ordre**, en **Démarrage auto** ou **Masquée**. **Ajouter un objectif** crée un objectif avec son propre id, un but chiffré, un nom de compteur facultatif qui alimente sa progression, et les options **Facultatif** ou **Masquée**. **Monter**, **Descendre** et **Supprimer** réorganisent et suppriment les quêtes. Chaque modification est **une étape que vous pouvez annuler** avec Ctrl+Z. Une valeur inutilisable n'est pas enregistrée : une ligne jaune sous le champ dit pourquoi, jusqu'à votre prochaine modification valide. Sont refusés un id vide ou répété, un but ou une récompense inférieurs à 1, et des prérequis inconnus ou circulaires.

Les quêtes et les compétences qui exigent une quête suivent le changement de son **Id**. Les scripts non : la console nomme ceux qui utilisent encore l'ancien id. Il en est de même pour les ids des objectifs. Arrêtez le jeu avant de changer un id.

## Récompenses

**Ajouter une récompense** ajoute ce que la quête donne quand elle est terminée. Le moteur donne lui-même les **Points de compétence** et l'**XP**, aux compétences du joueur ou au **Profil de compétences** indiqué. **Autre** est pour le code de votre dossier `Code` : donnez-lui un type, un id et une quantité, et lisez-les dans l'événement `QuestCompleted`.

## Essayer une quête

Pendant l'édition, **Démarrer**, **Terminer l'objectif**, **Échouer** et **Réinitialiser** changent l'état de la quête comme le ferait le code du jeu, pour vérifier le déroulement. **Tout réinitialiser** efface toutes les quêtes. Ces actions sont aussi annulables.

## Écrire les textes

Le champ **Texte** sous une clé contient ce que le joueur lit, dans la langue actuelle du jeu. Tant qu'une clé n'a pas de texte, une ligne jaune dit que le joueur voit `!!clé!!` : écrivez le texte dans ce champ. Il est enregistré aussitôt dans `Assets/strings.properties`, ou dans `strings_fr.properties` quand le jeu est en français et que ce fichier existe. Ctrl+Z l'annule.

## En ligne de commande

Les mêmes actions existent comme opérations pour la CLI et le MCP : `quests.list`, `quests.define`, `quests.rename`, `quests.start`, `quests.complete`, `quests.fail` et `quests.reset`. `text.list` donne ces textes et ceux qui manquent, et `text.set` en écrit un.
