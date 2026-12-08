# GUI-18 test steps: inventory and equipment screen

The player's inventory screen opens in Play (editor and exported game) with **B** on the keyboard or **d-pad down** on a
gamepad. It shows the equipment slots (Head, Eyes, Neck, Torso, Legs, Feet, Hands) above the inventory grid (16 slots for
the skater). Moving an item takes two clicks: the first click on a filled slot holds its item (the slot turns orange),
the second click places it:

| Held item from | Second click on | Result |
|---|---|---|
| inventory slot | another inventory slot | moved there (swapped with what was there; same stackable items merge) |
| inventory slot | its own equipment slot | equipped; what was worn there goes back to the inventory slot |
| inventory slot | another equipment slot | refused: the status line (orange) says why, and the item stays held |
| equipment slot | inventory slot | taken off, into that slot when it is empty (else the first free slot) |
| any | the same slot | put back |

Esc (gamepad B) first lets go of a held item, then closes the screen; **Close** closes it too. The game is frozen while
the screen is open. Hovering or focusing a slot shows the item's name (and count) and its durability below the grid.

1. `.\gradlew.bat run`, create a new Feature Showcase project (File > New Project > Feature Showcase) and press Play.
2. Press **B**: the screen opens and the game freezes. Head shows "Hat" and Eyes shows "Glasses" (the skater wears both);
   the other equipment slots show their names; the 16 inventory slots are empty.
3. Mouse: click **Hat** (Head), then the 4th inventory slot: Head now reads "Head" and the hat is in that slot.
4. Click the hat in the inventory, then the 1st slot: it moves there. Click it again, then the 1st slot again: it stays
   (put back).
5. Click the hat, then **Eyes**: the status line says "This item is worn in another slot." and the hat stays orange.
   Click **Head**: the hat is worn again and the status line clears.
6. Click **Glasses** (Eyes), then any empty slot, then click the glasses again and **Eyes**: unequipped and equipped back.
7. Hover each filled slot: the line under the grid shows its name ("Hat", "Glasses").
8. Press **Esc** twice with an item held: the first press lets go of it, the second closes the screen; the game resumes
   and the skater wears what Head and Eyes show.
9. Gamepad: press **d-pad down** to open the screen. The focus (yellow outline) starts on Head. Press **A**: Head turns
   orange. Press down (left stick or d-pad) to the 1st inventory slot and **A**: the hat moves there. Press **A** on it,
   up to Head, **A**: worn again. Move to **Close** and press **A**, or press **B** to close.
10. Switch the game language to French (pause menu > Language) and open the screen again: "Inventaire", "Équipement",
    "Tête", "Yeux", "Fermer".
11. Esc with the screen closed still opens the pause menu, and B does nothing while the pause menu is open.

Items with stacks or durability are not on the skater yet. The count ("x3") and the green durability bar on a slot, and
"Durability: 4 / 10" on the details line, are covered by `InventoryScreenSystemTest`.
