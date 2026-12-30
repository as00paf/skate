# Monnaies

La fenêtre Monnaies modifie les monnaies du jeu, enregistrées dans `Assets/Data/game.currencies` (un fichier par jeu). Ouvrez-la depuis **Vue > Fenêtres > Projet > Monnaies**.

## Modifier les monnaies

**Ajouter une monnaie** en crée une. Ouvrez une monnaie pour régler son **Id**, les clés de son nom et de son symbole (clés de textes, traduites par votre jeu), son solde **Initial**, **Min** et **Max**, ses **Décimales** et si elle est **Persistante** (conservée dans les sauvegardes). **Monter**, **Descendre** et **Supprimer** réorganisent et suppriment les monnaies. Chaque modification est **une étape que vous pouvez annuler** avec Ctrl+Z. Une valeur inutilisable n'est pas enregistrée : une ligne jaune sous le champ dit pourquoi, jusqu'à votre prochaine modification valide. Sont refusés un id vide ou répété, un montant qui n'est pas un nombre entier, un solde initial hors du min et du max, et des décimales hors de 0 à 9.

Les prix des boutiques et les composants **Portefeuille** des scènes et des prefabs suivent le changement de l'**Id**. Les scripts non : la console nomme ceux qui utilisent encore l'ancien id.

## Essayer un solde

**+10**, **-10** et **Réinitialiser** changent le solde du joueur comme le ferait le code du jeu ; **Tout réinitialiser** remet chaque solde à sa valeur initiale. Ces actions sont aussi annulables.

## Portefeuilles

Un composant **Portefeuille** sur un objet, comme un marchand ou un coffre, contient le solde de cet objet pour chaque monnaie. Modifiez-le dans la fenêtre Propriétés.

## En ligne de commande

Les mêmes actions existent comme opérations pour la CLI et le MCP : `currency.list`, `currency.define`, `currency.rename`, `currency.add`, `currency.spend`, `currency.set` et `currency.reset`.
