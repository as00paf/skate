# TLG-64: brief instructions (goal and controls) in every template's game UI

Every game template now shows a **How to play** panel when Play starts: one line with the goal, then one line per
control. Each control line names the current bindings, so it shows keyboard keys while you play with the keyboard and
gamepad buttons once you touch the gamepad. It also follows a rebind and the game language. The panel hides after
12 seconds. **H** (gamepad **right stick click**) shows or hides it at any time.

Use a gamepad with the Xbox layout. Projects made before this change have no panel, so create new ones.

## Steps

1. In the editor, **File > New Project**, template **Marble Run**. Press **Play** with the keyboard, without touching
   the gamepad. Bottom right, a dark panel reads:
   - **How to play**
   - *Roll to the yellow goal: collect gems, avoid the red traps*
   - `W / S / Up Arrow / Down Arrow   roll forward / back`
   - `D / A / Right Arrow / Left Arrow   roll left / right`
   - `Space   jump`, `R   restart from level 1`, `Esc   pause menu`, `H   show or hide these instructions`
2. Move a gamepad stick or press a button. Within a frame the lines change to the gamepad's names, for example
   `Left Stick Up / D-pad Up / D-pad Down   roll forward / back`, `A   jump`, `Y   restart from level 1`,
   `Start   pause menu`, `Right Stick Click   show or hide these instructions`. Press a key: the keyboard names come back.
3. Wait about 12 seconds: the panel disappears. Press **H**: it is back, and now it stays. Press the gamepad's right
   stick: it hides again.
4. Press **Esc**, then **Language** to switch to French, and close the menu. Press **H**: the panel reads
   **Comment jouer**, *Roulez jusqu'au but jaune : gemmes oui, pièges rouges non*, `Espace   sauter`, and so on.
   Switch back to English.
5. Stop Play. Open **Key Bindings** (Project Settings > Input) and rebind `marble.jump`'s keyboard slot to **J**. Press
   Play: the jump line reads `J   jump`. The game-over hint (*Press R to play again*) also follows `marble.restart`.
6. Repeat step 1 (keyboard), step 2 (gamepad) and step 3 (hide, H) with a new project from each other template.
   Check that the goal and lines match:
   - **Falling Blocks**: *Fill rows to clear them; keep the stack below the top*. Lines: move (`Left Arrow / Right Arrow`,
     pad `D-pad Left / D-pad Right`), rotate, rotate back, soft drop, hard drop, pause (`P`, pad `Back`), restart. The
     old controls text under the score is gone. The pause text reads *PAUSED (P to resume)*, and *(Back to resume)* on
     the gamepad.
   - **Big Island**: *Fly over the island; break or throw the plateau's crates*. The fly and look lines are fixed text
     (`W A S D,  E / Q,  Shift`, `Right mouse (hold)`): the free-fly camera reads those keys directly. Then break (`B`,
     pad `X`), throw (`T`, pad `Y`), save (`F6`), load (`F9`). The old controls line at the top is gone. Aim at a crate:
     the aim line reads *Crate … m away:  B break,  T throw* (`X` / `Y` on the gamepad).
   - **Parkour**: *Try each station's move and reach the yellow pad*. Lines: move, shimmy (`W / S / D / A`), run
     (`Left Shift`), jump, vault, grab, climb (`Space`, pad `A`), let go (`Left Ctrl`, pad `LB`), restart (`R`, pad
     `Y`).
   - **Racing**: *Drive three laps through the yellow gates, fast*. Lines: throttle, brake, reverse
     (`W / S / Up Arrow / Down Arrow`, pad `RT / LT`), steer, hand brake (`Space`, pad `B`), restart (`R`, pad `Y`).
   - **Skate Game** (scene `MainScene`): *Skate the park, land tricks, pick up the hat and glasses*. Lines: push (`W`),
     steer (`A / D`), brake (`S`), ollie (`Space`), flip trick (`J`), manual (`Left Ctrl`). With the default *Flick it*
     scheme, ollie and flips are right-stick flicks on the gamepad, with no button. So on the gamepad those two lines
     keep the keyboard keys.
   - **Feature Showcase**: the panel is at the **top centre**, right of the area list. *Visit the labelled areas, one
     per engine feature*. Lines: fly to an area (`Area list (click)`), fly and look (fixed text), drive the car
     (`I / K / L / J`), brake the car (`N`). The car keys are keyboard only, so they stay the same on the gamepad.
7. Every panel ends with `Esc   pause menu` (pad `Start`) and `H   show or hide these instructions` (pad
   `Right Stick Click`). No line may show `{action:…}` text.

## Notes

- Built by `TemplateInstructions` and added by `ProjectCreator` to the first scene of the template: canvas
  `Instructions`, panel `InstructionsPanel`, script `Assets/Scripts/instructions.kts` on `InstructionsController`.
  Text is in `Assets/strings.properties` and `Assets/strings_fr.properties` (`instructions.*`). The toggle is the
  project action `instructions.toggle`.
- Headless checks: `TemplateInstructionsTest` creates each template's project and reads back the written scene,
  strings and actions. It expands every line for the keyboard and the gamepad, in English and in French. Each line
  must name its actions' bindings, and none may keep a placeholder. `MarbleRunPlayTest` runs the real script: the panel
  hides after a few seconds, H shows it, and the right stick click hides it.
