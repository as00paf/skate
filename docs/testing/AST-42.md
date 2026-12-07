# AST-42: exported games pack item files and their models

What changed:
- The skate demo's hat and glasses moved from classpath resources to engine assets:
  `engine:Items/skate/hat.item.json` and `glasses.item.json` (`EngineDefaults.Items`, `Assets.Items`).
- A scene or prefab with an `EquipmentComponent` or `InventoryComponent` packs those item files and the models
  they name (`engine:Models/cylinder.obj`, `engine:Models/cube.obj`).
- A project's own `Assets/Items/*.item.json` files are always packed with their models, and the exported game
  loads them from the pack.

## Human test (MainScene)

1. Open the default skate project and press Play: the Skater wears the hat and the glasses (unchanged behaviour).
2. File > Export with the default options, then start the exported game from the Builds folder.
3. In the exported game the Skater wears the same hat and glasses. Before this change both were missing from
   exported games.
4. Optional: copy `assets/Items/skate/hat.item.json` into the project's `Assets/Items/` folder, change its `scale`
   (for example `"y": 0.2`), export again and run: the exported Skater's hat is taller, because project items
   override the bundled ones by id.

Automated: `ExportedItemsTest` (pack contents with and without item components, and the exported game loading
every item and the hat mesh from the pack alone).
