# SCR-53: Scripts set button labels (`ScriptUiButton` labelKey / labelArgs) in Kotlin, Lua and TypeScript

What changed:

- `getComponent<ScriptUiButton>()` (Kotlin) / `getComponent("UiButton")` (Lua, TypeScript) on an entity with a UI
  Button returns its label: `labelKey` (the string-table key) and `labelArgs` (the strings that fill its `%s`
  placeholders; a 1-based table in Lua, an array in TypeScript). Both read and write; a write redraws the label from
  the next frame.
- An arg written `@some.key` is that key's text in the current language (GUI-46), so the label follows a language
  change made later in the Pause Menu.
- Docs: `docs/scripting-api.md` documents it; its spawn example now uses the project-relative prefab path
  `Assets/Prefabs/Snowball.prefab`.

## Covered by headless tests (run by the agent)

- `ScriptUiButtonLabelTest` (Kotlin, Lua and TypeScript): a script logs the button's key and arg count, sets
  `labelKey = "hud.picked"` and `labelArgs = ["@items.sword"]`; the UI renderer draws "Picked up Sword" in English and
  "Ramassé : Épée" after the locale switches to French.

## Steps (editor, not run by the agent)

1. New project (Empty template). Add to `Assets/strings.properties`:

   ```
   hud.equip=Equip %s
   items.sword=Sword
   ```

   and create `Assets/strings_fr.properties` with:

   ```
   hud.equip=Équiper %s
   items.sword=Épée
   ```

2. From a terminal in the project folder: `skate op project.setLanguages --languages en,fr --startup en` (reopen the
   project in the editor if it was open).
3. Right-click in the Hierarchy: **UI > Button**. Leave its **Label key** as it is.
4. Create `Assets/Scripts/EquipLabel.kts`:

   ```kotlin
   onCreate { ctx ->
       val button = ctx.scene.find("Button")!!.getComponent<ScriptUiButton>()!!
       ctx.log.info("label was ${button.labelKey}")
       button.labelKey = "hud.equip"
       button.labelArgs = listOf("@items.sword")
   }
   ```

   Select the `Canvas`, add a Script component and pick `EquipLabel.kts`.
5. Press **Play**. Expected: the button reads **Equip Sword**, the console shows `label was ...` and no error.
6. Add **UI > Pause Menu** to the scene, press Play, press Escape, click **Language** until the game is in French,
   then Resume. Expected: the button reads **Équiper Épée**. Stop.
7. Optional, same in Lua: replace the script with `Assets/Scripts/EquipLabel.lua`:

   ```lua
   function onCreate(ctx)
     local button = ctx.scene.find("Button").getComponent("UiButton")
     button.labelKey = "hud.equip"
     button.labelArgs = { "@items.sword" }
   end
   ```

   Press Play: **Equip Sword**. In TypeScript (`EquipLabel.ts`) the same lines use `labelArgs = ["@items.sword"]`.
