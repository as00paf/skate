# Configuration IK

La **cinématique inverse** (IK) plie les bras, les jambes, la colonne et la tête d'un personnage animé pour qu'ils atteignent un objet de la scène : des pieds qui restent sur un sol inégal, une tête qui suit une cible, des mains qui saisissent un rebord. L'animation continue de jouer ; l'IK la corrige par-dessus.

## Ce que c'est

Le composant **Configuration IK** contient une liste de **chaînes**. Chaque chaîne bouge quelques os du squelette du personnage :

- Une chaîne **membre** plie un bras ou une jambe (os supérieur, os inférieur, os de bout) pour que la main ou le pied atteigne sa cible.
- Une chaîne **regard** tourne la tête vers une cible, jusqu'à un angle maximal.
- Une chaîne **bassin** déplace un peu les hanches, pour que les membres atteignent plus loin.
- Une **chaîne** plie les os entre un os de début et un os de fin, comme la colonne.

Une chaîne atteint l'objet nommé dans sa **Cible** (cherché d'abord parmi les enfants du personnage, puis dans la scène), ou un **objectif** que le gameplay ou un script règle pendant le jeu. Un objectif l'emporte sur la cible tant qu'il est réglé.

Les os viennent des **emplacements humanoïdes** (Cuisse gauche, Tête...), donc les mêmes chaînes conviennent à tout squelette humanoïde. Pour les autres squelettes, choisissez les noms d'os dans le squelette.

## Comment l'utiliser

1. Sélectionnez un personnage qui a un **Squelette** et un **Animateur**, puis cliquez sur **Ajouter un composant** dans [Propriétés](properties.md) et ajoutez **Configuration IK**.
2. La carte propose ce que le personnage doit faire. Cliquez sur **Pieds au sol**, **Regarder une cible** ou **Mains sur un objet** : chacun ajoute ses chaînes. Cliquez-en plusieurs pour les combiner. Ou choisissez un **Préréglage** pour tout le corps (Marcheur humanoïde, Skateur, Franchissement), qui remplace les chaînes.
3. Ouvrez **Avancé**, ouvrez une chaîne, et cliquez sur **Créer une cible ici** : l'objet cible est ajouté en enfant du personnage, au bout de la chaîne. Déplacez-le dans la scène.
4. Activez **Aperçu IK** pour voir les membres suivre leurs cibles sans lancer le jeu.
5. Dans **Avancé**, changez le poids de chaque chaîne (0 : désactivée, 1 : complète), son temps de montée, et pour une chaîne regard l'angle maximal.

**Chaînes non configurées** liste les chaînes que ce squelette ne peut pas résoudre, par exemple à cause d'un os manquant. Chaque changement peut être annulé avec **Ctrl+Z**.

## Fenêtres liées

- [Animator](animator.md) : les poids IK d'un état règlent l'effet de chaque chaîne dans cet état.
- [Propriétés](properties.md) : où la Configuration IK se modifie.
