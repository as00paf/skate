# GUI-57: Manual test steps (camera and customization screens)

The pause menu's **Camera** and **Customize** rows open two screens. Each has its own title and sits on the left with
a light dim, so the skater stays visible while you change it.

| Input | Keyboard and mouse | Gamepad |
|---|---|---|
| Move between rows | Up / Down | D-pad or left stick |
| Next / previous value | Right / Left, or click a row's `>` / `<` | D-pad or left stick right / left |
| Next value, or press a button row | Enter, or click the row | A |
| Back to the pause menu | Escape, or the **Back** row | B or Start, or the **Back** row |

## 1. Camera screen

1. Create a new project from the **Skate** template (the pause menu is already in MainScene) and press **Play**.
2. Walk to the board if needed and mount it (**E**, gamepad **Y**). Press **H** to hide the *How to play* panel, which
   otherwise covers part of the board.
3. Press **Escape** (gamepad **Start**). The whole menu is on screen, from the **Paused** title to the volume slider.
4. Move down to **Camera** and confirm. The panel moves to the left, titled **Camera**, with **Camera distance**
   selected and an arrow at each end of the four setting rows.
5. Press **Left**: it reads **Camera distance: Near** and the camera moves in at once. Press **Right** twice: **Far**,
   and the camera pulls back.
6. Change height, field of view and invert the same way. With the mouse, click a row's `<` for the previous value and
   anywhere else on it for the next.
7. Move to **Reset to defaults** and confirm: the four rows return to Normal, Normal, Default and Off.
8. Press **Escape** (gamepad **B**): the pause menu is back in the centre with **Camera** selected.

## 2. Customize screen

1. Move down to **Customize** and confirm. The screen has six rows, **Reset to defaults** and **Back**.
2. On **Jacket**, press **Right** once: **Jacket: None**, and the orange jacket gives way to the black hoodie.
3. On **Wheels**, press **Left** once: **Wheels: Blue**, and the wheels turn blue. Set **Deck art** to **Blue** and
   **Trucks** to **Gold**.
4. Go back, resume and ollie (**Space**): the deck's underside is blue and the trucks are gold.
5. Stop and press **Play** again: the choices are kept.
6. Pause, open **Customize**, confirm **Reset to defaults**: the jacket and the board's own colours return. The camera
   settings do not change.

## 3. French

In the pause menu, choose **Language**. The screens read **Caméra** and **Personnaliser**, with **Réinitialiser** and
**Retour**, and no row's text is cut off.

## Known limits

- **Hat** changes the equipped item, but you see no difference on the skater: the bundled hat is a small placeholder
  cylinder inside the head, and the model has its own cap and headphones.
- The camera stays behind the skater, so **Glasses** cannot be seen from the screen.
- The deck art is on the underside, so it shows only when the board leaves the ground.

## Run by the agent

- Editor Play in a real window, on a new Skate project, driven by `docs/testing/GUI-57-screens.jsonl`:
  `tools/herdr/build.sh run editor --project <skate project> --play --input docs/testing/GUI-57-screens.jsonl --seconds 45 --shot 14 --shot 20 --shot 28 --shot 32`.
- `MainSceneSettingsScreensTest`: a new project's MainScene, with navigation input only: camera, outfit and board
  change, are saved, and Reset affects one screen.
- `PauseMenuPageTest`, `UiStepperRenderTest`: stepping, arrow clicks, Reset, docking, fitting tall menus on four screen
  shapes, arrows and long labels.

## Not run by the agent

A physical gamepad, and mouse clicks in a real window (both are covered through simulated input).
