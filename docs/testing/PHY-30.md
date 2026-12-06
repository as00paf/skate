# PHY-30: Collision layers in Project Settings (manual test)

Any project made from the **Feature Showcase** template works: the test uses the **`[Physics] Ball`** in the Physics area, which drops from 6 m onto the grey **Floor**. Every body, the Floor included, starts on layer 0 (**Default**).

The settings are under **Settings › Project Settings… › Collision Layers** (main menu). Each change can be undone with Ctrl+Z, and **OK** or **Apply** saves it with the project.

## Name layers

1. Open `FeatureShowcase` and open **Project Settings › Collision Layers**. The grey text at the top explains the page. **Layer names** shows one row, **Layer 0**, with an empty field whose grey hint says **Default**. **Which layers collide** shows a 1 × 1 matrix with one ticked box.
2. Click **Add layer**. A row **Layer 1** appears, named **Layer 1**. Click into its field, type `Ghost`, and press Enter or click elsewhere. The matrix now has rows `0  Default` and `1  Ghost`, with three ticked boxes (Default/Default, Ghost/Default, Ghost/Ghost). Hover a box: the tooltip names the pair, for example "Ghost collides with Default".
3. Click **Add layer** again, then click the **x** next to **Layer 2**. The row disappears again.
4. Press Ctrl+Z: Layer 2 comes back. Press Ctrl+Z again: it goes away (that undoes "Add layer").

## Pick layers on a body

1. In the Hierarchy, select **`[Physics] Ball`**. In the Inspector, under **Rigid Body 3D**, open **Collision Layer**. The list shows **Default** (ticked) and **Ghost**, and a grey line at the bottom pointing to Project Settings › Collision Layers.
2. Untick **Default** and tick **Ghost**. The closed combo now reads **Ghost**.
3. Open **Collision Mask**: it reads **Everything**, and the list shows Default and Ghost, both ticked.

## The matrix decides

1. Press **Play**. The ball drops and stops on the Floor, as before: Ghost and Default still collide. Stop.
2. In **Project Settings › Collision Layers**, untick the **Ghost / Default** box (row `1  Ghost`, first column).
3. Press **Play**. The ball falls **through** the Floor and out of sight. Stop.
4. Press Ctrl+Z until the box is ticked again, or tick it yourself. Press **Play**: the ball lands on the Floor again. Stop.
5. Optional, to check the per-body mask still works: with the box ticked, open the ball's **Collision Mask** and untick **Default**. Press **Play**: the ball falls through. Tick **Default** again.

## Translated

1. Switch the editor to French (**Settings › Editor Settings… › Language › Français**). The page is now **Couches de collision**, with **Noms des couches**, **Couches qui entrent en collision**, **Ajouter une couche** and **Couche 0** whose hint reads **Défaut**. The Inspector combos read **Défaut** / **Tout**. Switch back to English.

## Saved with the project

1. Name layer 1 `Ghost`, untick **Ghost / Default**, put the ball on **Ghost**, click **OK** and save the project (and the scene).
2. Close the project (**File › Close Project**) and open it again. **Collision Layers** still lists Ghost with the box unticked, and **Play** drops the ball through the Floor.
3. Optional: export the game. The ball falls through the Floor in the exported game too.

## Not changed

Bodies keep their layer bits when a layer is removed: removing **Ghost** with the ball still on it shows the ball's Collision Layer as **Layer 1** (unnamed), which you can untick from the same list.
