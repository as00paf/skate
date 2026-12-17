# TLG-15: items, pickups, a damage target and the equip screen in the Feature Showcase (GPL-24 §8)

The Feature Showcase's **Items** area (far row, right of Terrain) now has a player to walk. New objects:

- **`[Items] Player (T, then F picks up, B opens the equip screen)`**: a character built from engine components only
  (Character Body, Player Controller, Take Control). It carries the jacket in a 6-slot inventory and wears nothing.
  **`[Items] Player camera`** follows it while you control it.
- **`[Items] Pickup: hat (F)`**: a small red disc on the floor in front of the player. Press F to pick it up.
- **`[Items] Pickup: glasses (walk into them)`**: a small black bar further on. You pick it up when you touch it.
- **`PromptText`** in the overlay (bottom centre): it shows "Pick up" while the player is within reach of the hat.

The area also keeps what was already there:

- `[Items] Mannequin`, wearing a hat, glasses and the jacket, with Health at 65 / 100.
- The GPL-28 combat demo: the turret shoots fire bolts at the Mannequin every 2 s, and the hammer and the mine break
  their target crates.
- `[Items] Chest`, an `InventoryComponent` holding two hats and a pair of glasses. It is now also **Interactable**
  (action `open`, prompt "Open", reach 2 m; GPL-64, GUI-29): F beside it opens the container screen.

The showcase car's **Brake** moved from B to **N**, because B opens the equip screen.

Only **new** showcase projects get these changes. An existing project keeps its scene and its actions (rule 8).

## Steps (editor)

1. `.\gradlew.bat run`, then **File > New Project** with the **Feature Showcase** template. Open the
   `FeatureShowcase` scene.
2. Check the overlay legend (top left).
   - Expected: the Items button reads **Items: far row (pickups, chest, equip screen, combat)**.
   - Expected: the Vehicle button ends with **N brake**.
3. Press **Play**, then click the **Items** legend button.
   - Expected: the camera flies to the Items pad. The player stands at the left. The red hat and the black glasses lie on
     the floor between it and the camera, and the turret fires at the Mannequin.
4. Press **T**.
   - Expected: the view snaps behind the player (its follow camera).
5. Walk the player to the red hat with **WASD**.
   - Expected: about 1.5 m from the hat, **Pick up** appears at the bottom centre of the screen.
6. Press **F**.
   - Expected: the hat disappears and **Pick up** goes away.
7. Walk on into the black glasses.
   - Expected: they disappear when the player touches them. No key is needed.
8. Press **B**.
   - Expected: the equip screen opens and the game freezes. The top row holds the equipment slots (HEAD, EYES,
     TORSO, among others). The grid holds the jacket, the hat and the glasses.
9. On the equip screen:
   1. Click the jacket, then the **TORSO** slot.
   2. Click the hat, then the **EYES** slot.
      - Expected: the status line says "This item is worn in another slot.", and the hat stays held.
   3. Click **HEAD** to equip the hat.
   4. Click the glasses, then **EYES**.
   5. Hover a slot.
      - Expected: the details line shows the item's name.
10. Press **Esc** (or **Close**).
    - Expected: the screen closes and the game resumes. The player wears the orange jacket, the hat and the glasses.
11. Press **B** again, click the hat in **HEAD**, then click an empty grid slot. Close the screen.
    - Expected: the hat comes off the player's head and is back in the inventory.
12. Walk the player to the brown chest, right of the Mannequin. Go round the Mannequin on the camera's side.
    - Expected: within about 2 m of the chest, **Open** appears at the bottom centre of the screen.
13. Press **F**.
    - Expected: the container screen opens. The player's items are on the left and the chest's on the right (a stack of
      two hats and the glasses). The game keeps running: the turret still fires.
14. Click the glasses on the chest's side.
    - Expected: they move to the player's side.
15. Click the hat on the player's side.
    - Expected: it moves into the chest.
16. Walk the player away from the chest with **WASD**.
    - Expected: past about 2 m the screen closes by itself. Walk back, press **F** again, then close it with **Esc**.
17. Press **T** to give control back, then press **B**, and press **F** near the chest.
    - Expected: neither the equip screen nor the container screen opens. B and F act only on the character you control.
18. Select `[Items] Mannequin` and watch **Health** in Properties.
    - Expected: it drops by a few points about every 2 s while the turret's bolts hit it.
19. The target crates:
    - Expected: the crate in front of the hammer and the crate on the mine break into pieces after a few hits.
20. Press **Stop**.
    - Expected: the player, the hat and the glasses are back where they started. The player wears nothing and carries
      only the jacket, and the chest holds two hats and the glasses again.

## Steps (export)

21. **File > Export Project** (defaults), run the exported game and repeat steps 3 to 19.
    - Expected: the same as in Play.

## Automated

`.\gradlew.bat :test --tests "com.pafoid.skate.game.samples.*"`:

- `FeatureShowcaseItemsTest` (no window; the engine's own `InventorySystem`, `InteractionSystem`,
  `InventoryScreenSystem` and `ContainerScreenSystem`):
  - The player has its components: Player Controller, Character Body, Take Control with its camera, and the jacket in
    its inventory. The pickups are set up as described above.
  - The lane from the player to the glasses is on the pad and clear of every collider, and the hat starts out of reach.
  - Walking up the lane:
    - The hat is offered with the "Pick up" prompt, and F takes it.
    - The glasses are taken on contact.
    - The equip screen opens on the Items player (not the Surfaces skater). Its clicks put the jacket, hat and glasses
      on TORSO, HEAD and EYES.
  - The overlay has `PromptText`, empty at the start.
  - The chest is an `open` interactable with a 2 m reach, the walk to it is clear, and picking the hat up never offers
    it.
  - At the chest:
    - F shows "Open" and opens the container screen with the player and the chest.
    - A click moves the chest's glasses to the player.
    - Walking out of reach closes the screen.
- `FeatureShowcaseSmokeTest.Showcase_Coverage_NewDemosLoadFromTheSavedScene`: after a created project's scene is saved
  and loaded, it still has the player, the pickups, the prompt and the chest's `open` interactable, which are what an
  export ships.
- `FeatureShowcaseCombatTest`: the turret hurts the Mannequin, and the hammer and the mine break their crates (GPL-28).
- The Feature Showcase's `Scenarios/areas/vehicle-brake.scenario.json` (`skate test <project>`): `showcase.brake` (N)
  stops the car well short of where coasting would take it.
