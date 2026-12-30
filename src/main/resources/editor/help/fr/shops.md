# Boutiques

La fenêtre Boutiques modifie les boutiques du jeu, enregistrées dans `Assets/Data/game.shops` (un fichier par jeu). Ouvrez-la depuis **Vue > Fenêtres > Projet > Boutiques**.

**Ajouter une boutique** en crée une, dont vous pouvez changer l'**Id**, et **Ajouter une entrée** un objet à vendre. Une entrée a un identifiant d'objet, un **Prix** écrit `coin=5, gem=1` (identifiants de la fenêtre Monnaies), avec chacun une flèche qui liste ce que contient le projet, un **Stock** (-1 pour illimité) et une part de **Rachat**, de 0 à 1, du prix rendue quand le joueur vend l'objet. **Monter**, **Descendre** et **Supprimer** réorganisent et suppriment les boutiques. Chaque modification est **une étape que vous pouvez annuler** avec Ctrl+Z. Une valeur inutilisable n'est pas enregistrée : une ligne jaune sous le champ dit pourquoi, jusqu'à votre prochaine modification valide. Sont refusés un id répété, un objet ou une monnaie qui n'existe pas, un prix vide ou négatif, un stock inférieur à -1 et un rachat hors de 0 à 1. Une entrée dont l'objet ou la monnaie a été supprimé ensuite a aussi une ligne jaune.

Une boutique a besoin d'une monnaie avant qu'**Ajouter une entrée** fonctionne. En ligne de commande aussi, définissez les monnaies avant les boutiques.

Les widgets de boutique des scènes et des prefabs suivent le changement de l'**Id** d'une boutique. Les scripts non : la console nomme ceux qui utilisent encore l'ancien id.

## Écrire les textes

Le champ **Texte** sous une clé contient ce que le joueur lit, dans la langue actuelle du jeu. Tant qu'une clé n'a pas de texte, une ligne jaune dit que le joueur voit `!!clé!!` : écrivez le texte dans ce champ. Il est enregistré aussitôt dans `Assets/strings.properties`, ou dans `strings_fr.properties` quand le jeu est en français et que ce fichier existe. Ctrl+Z l'annule.

## En ligne de commande

Les mêmes actions existent comme opérations pour la CLI et le MCP : `shop.list`, `shop.define` et `shop.rename`. `text.list` donne ces textes et ceux qui manquent, et `text.set` en écrit un.
