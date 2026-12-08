# GPL-65: B and F act only on the character under control

With several characters in a scene, the equip screen (**B**) opened on the first character with an inventory, and
**F** (interact) worked for every character in reach of a pickup. Now both act only on the character you control:
the one whose Input State source is **Local** (Take Control sets it; a player with no Input State counts as
controlled). The others get no "Pick up" prompt either. Walking into an auto pickup still works for any character.

## Steps

1. Open the **Feature Showcase** sample and press **Play**. Go to the **Items** area.
2. Without taking control of anything, press **B**.
   - Expected: the equip screen does not open on the `[Items] Player` (no jacket in it). Close it if another
     character's screen opens.
3. Go next to `[Items] Player (T, then F picks up, B opens the equip screen)` and press **T** to control it. Press **B**.
   - Expected: the equip screen opens with that player's items (the jacket). Close it.
4. Walk it up its lane to the hat. The HUD shows "Pick up". Press **F**.
   - Expected: the hat goes into that player's inventory (B shows it), and into no other character's.
5. Press **T** to give control back. Go to the **Surfaces** area, press **T** next to `[Surfaces] Skater` and press
   **B**.
   - Expected: the screen shows the skater's items, without the Items player's jacket and hat.

Headless tests: `ControlledCharacterTest` (two characters: only the controlled one opens its equip screen,
interacts and gets a focus; giving back control clears the prompt).
