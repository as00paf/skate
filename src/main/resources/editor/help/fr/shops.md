# Boutiques

La fenêtre Boutiques modifie les boutiques du jeu, enregistrées dans `Assets/Data/game.shops` (un fichier par jeu). Ouvrez-la depuis **Vue > Fenêtres > Projet > Boutiques**.

**Ajouter une boutique** en crée une et **Ajouter une entrée** un objet à vendre. Une entrée a un identifiant d'objet, un **Prix** écrit `coin=5, gem=1` (identifiants de la fenêtre Monnaies), un **Stock** (-1 pour illimité) et une part de **Rachat**, de 0 à 1, du prix rendue quand le joueur vend l'objet. **Monter**, **Descendre** et **Supprimer** réorganisent et suppriment les boutiques. Chaque modification est **une étape que vous pouvez annuler** avec Ctrl+Z. Un ensemble invalide (identifiants répétés, prix vide ou négatif, rachat hors de 0 à 1) est refusé et la raison est écrite dans la console.

## En ligne de commande

Les mêmes actions existent comme opérations pour la CLI et le MCP : `shop.list` et `shop.define`.
