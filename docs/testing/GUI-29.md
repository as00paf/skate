# GUI-29 test steps: container screen

Pressing **F** on a container (an object with an **Interactable** whose Action is `open` and an **Inventory**) opens a
screen with the player's items on the left ("Your items") and the container's on the right ("Contents"). One click on a
filled slot, or **A** on the gamepad, moves its whole stack to the other side. A stack whose item is already on the
other side tops up that stack first. What does not fit stays where it was, and the status line says "The container is
full." or "The inventory is full.". Hovering or focusing a slot shows the item's name and count under the grids.

The game keeps running while the screen is open: it is not a pause. The screen closes by itself when the player goes
further from the container than its **Reach (m)**. It also closes with Esc (gamepad B), the **Close** button, or when
the container is destroyed. While it is open, the keys and buttons the UI uses (arrows, Enter, Esc, d-pad, A/B) stay
in the screen. Other keys, such as WASD on the keyboard, still move the character, which is how you walk out of
range. A gamepad player closes the screen with B.

The Feature Showcase chest is not openable yet (samples, TLG). For now, make it openable in the editor:

1. `.\gradlew.bat run`, create a new Feature Showcase project (File > New Project > Feature Showcase).
2. Select **[Items] Chest** in the Hierarchy and add an **Interactable** component (Add Component). Set **Action** to
   `open`, **Prompt Key** to `prompt.open`, **Reach (m)** to `2`. The chest already has an Inventory with 2 hats and
   glasses.
3. Press Play. Press **T** to take control of the Items player, then walk (WASD) to the chest. When the HUD shows
   "Open", press **F**. The screen opens: left, the player's 6 slots ("Jacket", plus the hat and glasses if you picked
   them up on the way); right, the chest's 8 slots: "Hat" with "x2" in the corner, and "Glasses".
4. Mouse: click the chest's Hat: the hats move to your side and leave the chest. Click your Jacket: it goes into the
   chest.
5. Hover a slot: the line under the grids reads its name (and count), e.g. "Jacket".
6. Walk away from the chest with WASD while the screen is open: it closes once you are more than 2 m away. The game was
   never frozen.
7. Gamepad: walk back, press the interact button. The focus (yellow outline) starts on your first slot. Press **A** to
   put its item in the chest. Press right to go along your slots and on to the chest's side, then **A** to take one
   back. Press **B** to close.
8. Esc with the screen open closes it (it does not open the pause menu); Esc again opens the pause menu.
9. Switch the game language to French (pause menu > Language) and reopen the chest: "Conteneur", "Vos objets",
    "Contenu", "Fermer", prompt "Ouvrir".

A full side ("The container is full." / "The inventory is full.") cannot be reached with the showcase's few items;
it is covered headlessly by `ContainerScreenSystemTest` as are the other cases (F at the chest through `InteractionSystem`, transfers each way with
the mouse and the gamepad, out of range, cancel/Close/destroyed, full sides, details, strings).
