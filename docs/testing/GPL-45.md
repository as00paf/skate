# GPL-45: Item definition and damage-type editors

Items and damage types are now created and edited in the editor.

- **New Item**: right-click the empty space of the Asset Browser's **Items** tab. It creates
  `Assets/Items/NewItem.item.json` (`NewItem1`, ... when that name is taken). The item's id comes from the file name
  (`new_item`). The Project window reveals and selects the new file, so the **Properties** window shows the item
  inspector (GPL-36).
- **New Damage Types**: right-click the empty space of the **Data** tab. It creates
  `Assets/Data/DamageTypes.damage.json` with one type, `fire`, and opens it in Properties.
- **Damage-type inspector** (any `*.damage.json`):
  - It first lists the built-in types (`physical`, `impact`; read-only).
  - Then each type in the file has an **Id**, a **Name Key** and a **Description**, and a **-** button to remove it.
  - **Add Damage Type** adds one with a free id.
  - A type with no id, an id containing a space, or an id used twice shows a warning, and Apply is disabled until
    it is fixed.
  - Revert, and Apply (undoable).
- **Add Resistance** (item inspector, beside **Add Stat**): lists every damage type (built-in, plus all
  `*.damage.json` files in `Assets/Data`) that the item does not resist yet. Picking one adds the stat
  `resist.<type>` at 0. Set it to 0.3 to resist 30 % of that damage.

Every new field, button and menu item has an English and French tooltip.

## Steps (any project, e.g. a new Feature Showcase)

1. Open the **Asset Browser** › **Data** tab and right-click its empty space.
   - Expected: the menu has **New Damage Types** (after New Shader), with a tooltip.
2. Click **New Damage Types**.
   - Expected: `DamageTypes.damage.json` appears in `Assets/Data` and is selected in the Project window. Properties
     shows "Built in: physical, impact", then the type **fire** (Id `fire`, Name Key `damage.fire`).
3. Click **Add Damage Type**, then change its Id to `cold` and its Description to `Ice and snow`. Click **Apply**.
   - Expected: Revert and Apply become disabled. Select another file and come back: both types are still there.
     Ctrl+Z restores the file with only `fire`.
4. Redo (Ctrl+Y), or add `cold` again and Apply. Then change `cold` to `ice cold`.
   - Expected: a warning, "A damage type's id has a space.", and Apply is disabled. Click **Revert**.
5. Open the **Items** tab, right-click its empty space and click **New Item**.
   - Expected: `NewItem.item.json` is created in `Assets/Items` and selected. Properties shows the item inspector with
     Id `new_item`.
6. In the item's **Stats**, open **Add Resistance**.
   - Expected: it lists `physical`, `impact`, `fire` and `cold`. Pick `fire`: a stat `resist.fire` = 0 appears.
     Open the list again: `fire` is gone from it. Set the value to 0.3 and click **Apply**.
7. Right-click the empty space of another tab (for example **Models**).
   - Expected: no New Item and no New Damage Types there.

## Not covered here

- Damage types are still free-form strings at runtime: a hit or a resistance can name a type that no file
  declares. The files are the list the editor offers. Exported games do not need them.
- The Health component's resistances and the inventory and equipment lists get their editors in GPL-42. They will
  use the same list of damage types (`DamageTypes.ids`).
