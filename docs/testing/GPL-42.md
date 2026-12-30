# GPL-42: Health, inventory and equipment inspector

Three fields that the Properties window did not draw now have editors. Each change is one undo step (Ctrl+Z).

- **Health › Resistances**: one row per damage type. Each row has a slider from 0 to 0.9 (the share of that damage
  blocked) and a **−** button that removes it. **Add Resistance** lists the damage types that have no resistance
  yet: the engine's own (`physical`, `impact`) and those from the project's `*.damage.json` files (GPL-45).
- **Inventory › Slots**: one row per slot (Capacity of them). Each row has an item picker: **Empty**, or any item
  of the engine or the project. The list is read again each time it opens, so new item files show up. A stackable
  item also gets **Count** (1 to its Max Stack). An item that wears out also gets **Durability** (0 to its Max
  Durability). An item that no longer exists shows as `<id> (missing)` and can be replaced.
- **Equipment › Equipped**: one row per slot of the character's skeleton config (HEAD, EYES, NECK, TORSO, LEGS,
  FEET, HANDS), then any other slot something is worn in. Each picker offers **Nothing** and only the items made for
  that slot.

Every row and button has a tooltip, in English and French.

## Steps

1. Open **FeatureShowcase**, go to the **Items** area and select **[Items] Mannequin**.
   - **Health**: Max, Health and Dead as before, then **Resistances (0)** and **Add Resistance**.
   - **Inventory**: Capacity 4, then **Slot 1** to **Slot 4**. Slot 1 holds `skate.glasses`; the others are
     **Empty**.
   - **Equipment**: HEAD `showcase.hat`, EYES `skate.glasses`, TORSO `skate.jacket`, the other slots **Nothing**.
2. Open **Add Resistance** and pick `fire`.
   - Expected: a `fire` row at 0. Drag it to 0.5, then press Ctrl+Z twice: the value goes back to 0, then the row
     goes away. Ctrl+Y brings both back.
3. On **Slot 2**, pick `showcase.hat`, then pick **Empty** on Slot 1. Change **Capacity** to 2.
   - Expected: each step undoes on its own. Capacity cannot go below 0 or above 256.
4. In **Equipment**, open the **NECK** picker.
   - Expected: only **Nothing** (no bundled item is made for NECK). The **HEAD** picker offers `skate.hat` and `showcase.hat`, and
     **TORSO** offers `skate.jacket`.
5. Set HEAD to **Nothing** and press **Play**.
   - Expected: the Mannequin has no hat. Stop, then press Ctrl+Z: the hat is back in HEAD, and on the Mannequin on
     the next Play. Worn items show on the character when Play starts.
6. Select **[Items] Chest**: its eight slots show the hats (Count 2) and the glasses.
7. Save the scene, reopen it: the edits are kept.
8. Switch the editor to French: every new label and tooltip is translated.
