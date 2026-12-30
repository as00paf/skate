# GPL-36: item file inspector

Selecting a `*.item.json` file shows the item in the Properties window: id, name key, icon, max stack, wears out /
max durability, tags, stats, and the equipment section (equippable, slot, model, skinned, hidden parts, offset,
rotation, scale), each with a tooltip in English and French. **Revert** drops the edits; **Apply** saves the file
(Ctrl+Z restores it). Apply is greyed out while the item has a problem (no id, a stat without a name, an equippable
item without a slot), and the problem is shown in orange. Items load when the game starts.

A new Feature Showcase project has `Assets/Items/hat.item.json`, the project's copy of the hat the `[Items] Mannequin`
wears. It has its own id, so both hats exist (SMP-84).

## Steps

1. Create a new **Feature Showcase** project. In the Asset Browser, open `Items` and select `hat.item.json`.
   - Expected: the Properties window shows the hat: Id `showcase.hat`, Name Key `item.skate.hat`, Tags `headwear`,
     `cosmetic`, Equippable on, Slot `HEAD`, Model `engine:Models/skate_cap.glb`, Offset Y 0, Scale 1 / 1 / 1,
     Hidden Parts `headwear`. Hover any label: a tooltip.
2. Set **Scale** Y to **2** and **Offset** Y to **0.15**. Click **Apply**.
   - Expected: Revert and Apply grey out (nothing left to apply).
3. Press **Play** and look at `[Items] Mannequin` in the Items area.
   - Expected: the cap is twice as tall and sits higher on the head. Press **Stop**.
4. Press **Ctrl+Z**.
   - Expected: the file is back to the shipped values (select another file and the hat again: Scale Y 1).
5. Clear **Id**.
   - Expected: an orange line "The item needs an id." and Apply is greyed out. Click **Revert**: the id is back.
6. Click **Add Stat**, rename it `grip`, set it to 2; turn **Wears Out** on (Max Durability 100); Apply. Open the file
   in a text editor.
   - Expected: `"stats": { "grip": 2.0 }` and `"maxDurability": 100`.
7. Switch the editor to French and select the hat again.
   - Expected: every label and tooltip is in French.
