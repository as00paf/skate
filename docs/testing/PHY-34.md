# PHY-34: Ragdoll profile as data (manual test)

Any project made from the **Feature Showcase** template works. Open `FeatureShowcase` and use the legend to fly to the **Physics** area. Stay in edit mode until a step says Play.

## The profile section

1. In the Hierarchy, select **`[Physics] Ragdoll`** (the walking character). In the Inspector, the **Ragdoll** component shows Total Mass and Ragdoll After (s), then a **Profile** section.
2. The section says **Automatic: the Mixamo humanoid for Mixamo rigs, one body per parent bone for other rigs.** **Automatic** and **Save Profile** are greyed out.
3. Press **Play**: after 2 s the character goes limp and falls as one piece, as before this change. Stop.

## Start from the skeleton, edit, undo

1. Click **Start from Skeleton**. The hint now reads **13 bodies, 12 joints**. Open **Bodies and Joints › Bodies**: 13 entries, from **Hips** (Mass Share 0.15, Radius 0.12) to **RightForeArm**.
2. Press **Ctrl+Z**: the section is back to **Automatic**. Press **Ctrl+Y**: 13 bodies again.
3. Under **Bodies**, remove the four arm entries (**LeftArm**, **LeftForeArm**, **RightArm**, **RightForeArm**) with their **−** buttons. Under **Joints**, remove the four entries whose **Child Bone** is an arm bone. The hint reads **9 bodies, 8 joints**.
4. Under **Joints**, open the first entry (Hips → Spine) and set **Twist (°)** to 60.
5. Press **Play**. When the character goes limp, the legs, spine and head fall loose, but the arms do not flop: they keep their animated pose, carried by the chest. Stop: the profile still has 9 bodies.
6. Press **Ctrl+Z** once: the twist goes back to about 17.2.

## Save, load and go back to automatic

1. Click **Save Profile**. The **Profile Asset** row shows `Assets/Data/Physics_Ragdoll.ragdoll.json`. In the Asset Browser, the **Data** folder now holds `Physics_Ragdoll.ragdoll.json`. Opened in a text editor, it lists the 9 bodies and 8 joints.
2. Click **Automatic**: the section reads **Automatic** again and the Profile Asset is empty. Press Play: all 13 bodies fall loose again, arms included. Stop.
3. In the **Profile Asset** combo, pick `Physics_Ragdoll.ragdoll.json` (or drag the file from the Asset Browser onto the combo): **9 bodies, 8 joints** again. Ctrl+Z undoes the pick.
4. Change a value (for example Hips **Mass Share** to 0.3), click **Save Profile** again: the same file is overwritten, no new file appears.
5. Save the scene, reopen it, and select the character: the profile (9 bodies) is still there. The Profile Asset row is empty (the scene keeps the profile, not the file it came from); pick the file again before saving over it.

## No skeleton

1. Select any object without a skeleton (for example **`[Physics] Ball`**) and add a **Ragdoll** component. **Start from Skeleton** is greyed out, with the hint **Needs a Skeleton component on this object.** Delete the component again.

## French

1. Switch the editor to French: the section reads **Profil**, the buttons **Partir du squelette**, **Automatique** and **Enregistrer le profil**, and the list **Corps et articulations**.
