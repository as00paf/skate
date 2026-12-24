# Paramètres de l'éditeur

Les Paramètres de l'éditeur contiennent vos préférences personnelles : l'apparence et le comportement de l'éditeur sur votre ordinateur. Ils ne changent pas le jeu et ne sont pas partagés avec les autres personnes qui travaillent sur le projet.

## Ce que c'est

La fenêtre a une liste de catégories à gauche et leurs réglages à droite :

- **Général** : la langue de l'éditeur, et l'ouverture du dernier projet au démarrage.
- **Interface** : thème (sombre, clair ou contraste élevé), échelle de l'interface, infobulles, système d'unités (métrique ou impérial), superposition de la manette, et où **Agrandir** place une fenêtre d'outil (tout l'éditeur ou par-dessus la vue du jeu).
- **Affichage** : synchro verticale, plein écran et anticrénelage (MSAA) de la fenêtre de l'éditeur. Certains demandent un redémarrage.
- **Graphismes** : qualité globale, ombres, textures et MSAA de la vue 3D de l'éditeur.
- **Vue de scène** : pas d'aimantation des gizmos, vitesse de la caméra de l'éditeur et sensibilité de la souris.
- **Éditeur de scripts** : quand la complétion du code apparaît.
- **Enregistrement auto** : enregistrer vos réglages automatiquement toutes les quelques minutes.
- **Cache d'import** : l'espace disque que chaque projet peut utiliser pour ses modèles, textures et polices importés (2 Go par défaut), la taille du cache du projet ouvert, et **Vider le cache d'import**. Le vider ne change jamais vos fichiers ; la prochaine ouverture ou le prochain export est plus lent, car il les importe de nouveau. Pour importer de nouveau un seul asset, utilisez **Réimporter** dans la fenêtre [Projet](project.md).
- **Contrôle de version** : réglages Git. Le nom et le courriel de l'auteur de vos commits (vide : le `user.name` et le `user.email` de Git), la première branche des nouveaux dépôts (`main` par défaut), les fins de ligne qu'Initialiser le dépôt écrit dans `.gitattributes`, et la **Récupération automatique**, qui récupère `origin` en arrière-plan toutes les quelques minutes (0 = désactivée).

Un champ de recherche en haut trouve un réglage par son nom. Chaque réglage a une courte description en dessous.

## Comment l'utiliser

1. Ouvrez-la avec **Paramètres > Paramètres de l'éditeur...**.
2. Cliquez sur une catégorie à gauche, ou tapez dans le champ de recherche.
3. Changez des valeurs. Une étoile et **Modifications non enregistrées** indiquent que quelque chose n'est pas encore enregistré.
4. Cliquez sur **Appliquer** pour enregistrer en gardant la fenêtre ouverte, sur **OK** pour enregistrer et fermer, ou sur **Annuler** pour jeter vos changements.
5. Utilisez **Rétablir la valeur par défaut** pour remettre un réglage comme avant.

Les raccourcis clavier ne se changent pas ici : le bouton **Raccourcis clavier** ouvre la fenêtre [Raccourcis clavier](keybindings.md).

## Fenêtres liées

- [Raccourcis clavier](keybindings.md) : raccourcis de l'éditeur et commandes du jeu.
- [Paramètres du projet](project_settings.md) : les réglages enregistrés avec le projet et utilisés par le jeu.
