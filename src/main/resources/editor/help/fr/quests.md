# Quêtes

La fenêtre Quêtes modifie les quêtes du jeu, enregistrées dans `Assets/Data/game.quests` (un fichier par jeu). Ouvrez-la depuis **Vue > Fenêtres > Projet > Quêtes**.

## Modifier les quêtes

**Ajouter une quête** en crée une. Ouvrez une quête pour régler les clés de son titre et de sa description (clés de textes, traduites par votre jeu), les quêtes qu'elle **exige** (identifiants séparés par des virgules), et si elle est **Dans l'ordre**, en **Démarrage auto** ou **Masquée**. **Ajouter un objectif** crée un objectif avec un but chiffré, un nom de compteur facultatif qui alimente sa progression, et les options **Facultatif** ou **Masquée**. **Monter**, **Descendre** et **Supprimer** réorganisent et suppriment les quêtes. Chaque modification est **une étape que vous pouvez annuler** avec Ctrl+Z. Un ensemble invalide (identifiants vides ou répétés, but inférieur à 1, prérequis inconnus ou circulaires) est refusé et la raison est écrite dans la console.

## Essayer une quête

Pendant l'édition, **Démarrer**, **Terminer l'objectif**, **Échouer** et **Réinitialiser** changent l'état de la quête comme le ferait le code du jeu, pour vérifier le déroulement. **Tout réinitialiser** efface toutes les quêtes. Ces actions sont aussi annulables.

## En ligne de commande

Les mêmes actions existent comme opérations pour la CLI et le MCP : `quests.list`, `quests.define`, `quests.start`, `quests.complete`, `quests.fail` et `quests.reset`.
