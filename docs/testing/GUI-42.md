# GUI-42: Game UI text input (human test)

What changed:

- A new UI widget, **Text Input** (`UITextInputComponent`): a one-line field the player types into (a name, a
  code). `entity.createUi --kind TEXT_INPUT` and the editor's Create UI menu (**Text Input**) make one.
  Fields: `text` (what the player typed, not a string key), `placeholderKey` (the hint while it is empty, default
  `ui.default.text_input` = "Type here"), `maxLength` (default 24), `fontSize` and colours.
- Keyboard: with the focus (click it, or Tab / arrows to it) it takes typed text (any keyboard layout, accents
  too) and Backspace (held Backspace repeats). Enter submits.
- Gamepad: A on the focused field opens an **on-screen keyboard** at the bottom of the screen: letters, digits,
  `- _ . '`, then **a / A** (case), **Space**, **Delete**, **Done**. The d-pad (or left stick) moves the
  highlighted key, A presses it, B closes the keyboard (the text stays, nothing is submitted), Start or **Done**
  closes it and submits. The focus stays on the field while it is open.
- Mouse/touch: a second click (tap) on the field opens the same keyboard; clicking a key presses it; clicking away
  from the keyboard and the field closes it.
- Scripts: `getComponent(ScriptUiTextInput::class)` (Lua / TypeScript: `getComponent("UiTextInput")`) reads and
  writes `text`, and reads `maxLength` and `keyboardOpen`. Each submit sends the event `ui.text_submitted`
  (`ScriptUiTextSubmit`: `entity`, `text`).
- The Feature Showcase's widget panel (bottom right of the overlay) has a text input above the list.

## Steps

1. Create a new project (Empty template), open **MainScene**.
2. Hierarchy, right click, **Create UI**: hover **Text Input** (its tooltip explains it) and click it. A `Canvas`
   with a `Text Input` appears in the middle of the Game view, showing "Type here" in grey. Rename it `NameInput`.
   Select it: the **UI Text Input** section shows Text, Placeholder key, Max length, Font size and the colours,
   each with a tooltip. Set **Max length** to 8.
3. Add a script `Assets/Scripts/NameEntry.kts` on the Canvas:

   ```kotlin
   onCreate { ctx ->
       ctx.events.on("ui.text_submitted") { e ->
           val s = e as ScriptUiTextSubmit
           ctx.log.info("submitted ${s.entity.name}: ${s.text}")
       }
   }
   onUpdate { ctx, _ ->
       if (ctx.input.isKeyPressed(Keys.RIGHT_CONTROL)) {
           val field = ctx.scene.find("NameInput")?.getComponent(ScriptUiTextInput::class)
           ctx.log.info("field reads '${field?.text}' (keyboard open: ${field?.keyboardOpen})")
       }
   }
   ```

   Put `import com.pafoid.skate.engine.input.Keys` on the first line.
4. Press Play. Click the field once: a caret shows at the start of the field (the yellow focus outline only shows
   after keyboard or gamepad navigation, like on buttons). Type `Héloïse12`: only the first 8
   characters (`Héloïse1`) go in. Press Backspace twice, hold it: characters go one by one, then repeat. Type `Ann`.
   Press Enter: the Console logs `submitted NameInput: <text>`. Press Right Ctrl: it logs the same text.
5. Click the field a second time: the on-screen keyboard opens at the bottom (dark panel, keys, **A** highlighted).
   Click **a / A**, then click `b`: a lowercase `b` is typed. Click **Done**: the keyboard closes and the Console
   logs the submit. Open it again and click somewhere empty in the Game view: it closes, nothing is logged.
6. Resize the Game view to a narrow window: the keyboard shrinks to the window width and stays at the bottom.
7. With a gamepad: d-pad to the field (or click it once), press A: the keyboard opens. Move with the d-pad (left/
   right wrap in a row, down from the digits reaches the bottom row, down from the bottom row wraps to the top), press
   A on letters, **Delete** erases, **Space** types a space. Press B: the keyboard closes, the text stays, nothing is
   logged. Open it again and press Start: it closes and the submit is logged (the pause menu does not open).
8. Feature Showcase: create a project from the Feature Showcase template, Play, and find the text input at the top
   of the bottom-right widget panel, above the list. Repeat 4 and 5 there (without the script, nothing is logged).
9. Switch the game to French (`skate op project.setGameLanguage . --locale fr` in the project folder, then Play
   again): the hint reads "Saisir ici", and the keys read Espace, Effacer, OK.

Run by the agent: unit tests `UiTextInputModelTest` (text edits counting code points, keyboard grid navigation and
wrapping, keys, panel and key geometry, factory), `UiTextInputSystemTest` (typing and Backspace to the focused field,
Enter submits, gamepad A opens the keyboard, directions move its cursor and not the focus, B closes without
submitting or backing out of a dialog, Start and Done submit, Enter while open submits, second click opens it, a click
on a key types it, a click away closes it, hover does not steal the focus, the keyboard closes when the focus moves or
the field hides, reset on Stop, the reader source carries typed text, Backspace and the scheme), `UiTextInputRenderTest`
(placeholder vs typed text, every key label), `ScriptUiTextInputFacadeTest`, `ScriptUiTextInputTest` (Kotlin, Lua and
TypeScript scripts set a default, then read both a keyboard submit and an on-screen-keyboard submit),
`FeatureShowcaseTest`, `ShowcaseCoverageTest`, and the regenerated kit/API docs (`AiKitSyncTest`, `ScriptingApiDocTest`).
Steps 1 to 9 in the running editor were not run by the agent (it cannot type into a window); step 7 needs a gamepad.
