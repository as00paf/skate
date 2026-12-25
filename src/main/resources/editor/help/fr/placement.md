# Placement

La fenêtre Placement dispose beaucoup d'objets d'un coup : une rangée de portes, une clôture le long d'une route, des rochers sur une pente. Ouvrez-la depuis **Vue > Fenêtres > Scène > Placement**, ou faites un clic droit dans la vue et choisissez **Outils de placement...**. Chaque bouton agit sur les objets sélectionnés et est **une étape que vous pouvez annuler** avec Ctrl+Z.

## Dupliquer avec décalage

Pas besoin de cette fenêtre pour une simple rangée. Sélectionnez un objet et appuyez sur **Ctrl+D** : la copie apparaît à 1 m sur le côté. Déplacez ou tournez la copie là où doit aller la suivante, puis appuyez de nouveau sur **Ctrl+D** : chaque nouvelle copie va un pas plus loin. Continuez avec Ctrl+D pour prolonger la rangée.

## Réseau

Crée beaucoup de copies d'un coup, avec leurs enfants et composants.

1. Sélectionnez un ou plusieurs objets.
2. Réglez **Copies** (combien), **Décalage** (la distance d'une copie à la suivante, en mètres), **Pas de rotation** (les degrés dont tourne chaque copie) et **Pas d'échelle** (1 garde la taille ; 0,9 rend chaque copie 10 % plus petite).
3. Cliquez sur **Créer le réseau**. Les originaux et les copies restent sélectionnés, prêts pour Poser sur la surface.

## Poser sur la surface

Cliquez sur **Poser la sélection sur la surface**, ou faites un clic droit dans la vue et choisissez **Poser sur la surface**. Chaque objet sélectionné descend à la verticale jusqu'à ce que son bas repose sur le premier maillage, collisionneur boîte ou terrain en dessous ; un objet enfoncé dans le sol remonte. Sa rotation est conservée : les portes restent droites sur une pente. Un objet sans rien en dessous reste en place, et la Console indique lequel.

## Aligner sur un chemin

Répartit des objets à distances égales le long d'un chemin.

1. Sélectionnez 2 objets ou plus qui marquent le chemin (des objets vides conviennent bien), dans l'ordre du chemin : cliquez sur le premier, puis **Ctrl+clic** sur les autres.
2. Cliquez sur **Définir le chemin depuis la sélection**. La fenêtre affiche le nombre de points du chemin.
3. Sélectionnez les objets à placer, dans l'ordre, puis cliquez sur **Aligner la sélection sur le chemin**. Le premier va sur le premier point et le dernier sur le dernier.
4. Avec **Orienter le long du chemin**, chaque objet tourne autour de Y pour que son avant (+Z local) suive le chemin.

## Fenêtres liées

- [Hiérarchie de la scène](hierarchy.md) : sélectionnez des objets dans l'ordre avec Ctrl+clic.
- [Vue du jeu](game_viewport.md) : le menu du clic droit propose Poser sur la surface.
- [Historique des commandes](command_history.md) : chaque placement est une entrée que vous pouvez annuler.
