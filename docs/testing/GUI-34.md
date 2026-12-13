# GUI-34: pause on its own action (Esc and gamepad Start)

The pause menu now opens on its own input action, `ui.pause`, bound to keyboard Esc and gamepad Start. Gamepad B
(`ui.cancel`) no longer pauses, so it is free for gameplay (the skate brake). B and Esc still back out of menus and
dialogs.

## Steps (editor Play, then an exported game)

1. Open the Skate Game (or Feature Showcase) project and press **Play** with a gamepad connected.
2. Press **Start**: the pause menu opens and the game freezes. Press **Start** again: it closes and the game resumes.
3. Press **Esc**: the pause menu opens. Press **Esc** again: it closes.
4. While riding, press **B** several times: the pause menu never opens.
5. Open the pause menu with **Start**, then press **B**: the menu closes and the game resumes.
6. Feature Showcase: click **Map** to open the full map, then press **B**: the map closes and the pause menu stays
   closed. Open the map again and press **Esc**: same result.
7. **Window > Key Bindings** (UI context): a **Pause** action lists Esc and gamepad Start. Rebind it to another
   key, press Play: that key now opens and closes the pause menu.
8. Export the Skate Game project, run the game and repeat steps 2 to 5.
