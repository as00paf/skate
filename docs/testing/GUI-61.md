# GUI-61: options page from a script, smooth large text

## 1. The options page of a title screen

1. In the editor, create a project from the **Empty** template (File › New Project) and open its scene.
2. The scene already has a **PauseMenu**. Select it in the Hierarchy and, in the Properties, untick **Opens On Pause**
   of its **Pause Menu** component.
3. Right-click in the viewport › **UI** › **Button**. It appears as **Canvas/Button**. Rename it to `OptionsButton` and set its label key to
   `pause.options`.
4. Add a Kotlin script to the **Canvas** with this content:

   ```kotlin
   onCreate { ctx ->
       ctx.events.on("ui.clicked") { click ->
           if ((click as ScriptUiClick).entity.name == "OptionsButton")
               ctx.scene.find("PauseMenu")?.getComponent(ScriptUiElement::class)?.visible = true
       }
   }
   ```

5. Press **Play**. Press **Esc**: nothing opens.
6. Click **Options**. The page is titled **Options** and shows **Back**, **Language**, **Frame rate** and **Volume**.
   Restart, Save, Load and Quit are not there.
7. Change the frame rate and move the volume. Press **Back**.
8. Click **Options** again. Each row shows once, with the values you chose. **Esc** closes the page.

A scene that keeps **Opens On Pause** ticked opens the full pause menu on Esc, as before.

## 2. Large text

1. In the same scene, right-click in the viewport › **UI** › **Text**. Set its key to `pause.options` (it reads
   **Options**), its font size to 130 and its size to 900 x 160.
2. Look at the round letters (O, p, o, s) in the Game view: their edges are smooth, without steps or lumps.
3. Set the font size to 24: the text is as sharp as before.

Why it was blocky: the font atlas holds each glyph at 48 px as distances to its outline, and those distances were whole
texels measured on a black and white glyph. Enlarged text showed these steps. The outline is now placed between texels
from the antialiased glyph. Atlas size, filtering and captures did not change. An exported game needs a new export.
