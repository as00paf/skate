# Changements en jeu

Les valeurs modifiées dans la fenêtre Propriétés pendant que le jeu tourne sont normalement perdues à l'arrêt, car Stop remet la scène telle qu'elle était avant le jeu. Cette fenêtre permet de conserver celles que vous avez réglées.

## Pendant le jeu

Modifiez un champ dans la fenêtre Propriétés : l'intensité d'une lumière, un paramètre de script comme `turnRate`, l'adhérence d'un véhicule. Le libellé du champ prend la couleur d'accent, et son infobulle indique qu'il a été modifié pendant le jeu. Y déplacer, tourner ou redimensionner un objet compte aussi. Seules vos modifications comptent : ce que les scripts et la physique du jeu changent en tournant n'est jamais listé.

## À l'arrêt

Si un champ modifié finit avec une valeur différente de celle de la scène, la fenêtre **Changements en jeu** s'ouvre avec une ligne par champ : l'objet, le composant, le champ, la valeur d'avant le jeu et la valeur en jeu.

Pour une position, une rotation ou une échelle, seuls les axes modifiés sont repris, avec la valeur que vous leur avez donnée. Une balle déplacée de côté pendant sa chute garde la hauteur qu'elle avait avant le jeu.

- **Conserver** écrit la valeur en jeu de cette ligne dans la scène.
- **Abandonner** la laisse tomber ; la scène garde sa valeur.
- **Tout conserver** écrit toutes les lignes restantes, en une étape.
- **Tout abandonner**, ou fermer la fenêtre, laisse tomber le reste.

Chaque Conserver est une étape annulable avec Ctrl+Z, et marque la scène comme non enregistrée. Un paramètre de script est listé sous son propre nom : vous pouvez conserver `drag` et abandonner `turnRate`. Les objets créés par le jeu pendant qu'il tournait n'ont pas de ligne : ils n'existent pas dans la scène. Réinitialiser (revenir au début sans arrêter) oublie les modifications faites avant.

## Fenêtres liées

- [Propriétés](properties.md) : là où l'on modifie les champs, en jeu aussi.
- [Vue du jeu](game_viewport.md) : Jouer, Pause, Stop et Réinitialiser.
- [Historique des commandes](command_history.md) : chaque Conserver est une entrée annulable.
