# ANI-38 test steps (retargeting UI is translated)

The engine has no separate "retarget map" window: retargeting shows up in two places, the **IkSetup** inspector's
humanoid bone slots and the **Video to Animation** window (target rig, smoothing, the failure when there is no rig).
All their labels and tooltips already had English and French keys except one failure message, now translated.

1. Switch the editor language to French (Editor settings).
2. Feature Showcase, select `[Animation] IK Setup (select me: IkSetup chains)`. In **IkSetup**, open a chain.
   - Check: the kind combo and the three bone slot combos show French names ("Pied gauche", ...), not `LEFT_FOOT`.
3. Open **Window > Video to Animation**. Check the **Personnage** (target rig) and **Lissage** combos and their tooltips are French.
4. With nothing selected, set **Personnage** to **Objet sélectionné**, pick any video and press **Créer l'animation** (Python and
   MediaPipe are not needed: it fails before detection).
   - Check: the red line reads "Échec : Aucun rig sur lequel recibler : choisissez le Skateur, ou sélectionnez un objet
     avec un squelette." In English: "Failed: No rig to retarget onto: ...".

Automated: `tools/herdr/build.sh test --tests "com.pafoid.skate.editor.animation.mocap.*"`.
