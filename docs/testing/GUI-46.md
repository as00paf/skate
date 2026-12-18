# GUI-46: Button labels take args; UI text args can be string keys (human test)

What changed:

- A button (`UIButtonComponent`) has **Label args** next to **Label key**: they fill the label's `%s` placeholders in
  order, like a text's **Args**.
- In the args of a text, a button label or a list row, a value written `@some.key` is that key's text in the game's
  current language. `@@bob` shows `@bob`; any other value shows as is.
- Game code changes a label at runtime with `UIButtonComponent.setLabel(key, args)`. Scripts get it once the scripting
  facade exposes it (pending, see below); until then the steps below use the Inspector.

## Steps

1. New project (Empty template). Open `Assets/strings.properties` in a text editor and add:

   ```
   hud.equip=Equip %s
   items.sword=Sword
   ```

   Create `Assets/strings_fr.properties` with:

   ```
   hud.equip=Équiper %s
   items.sword=Épée
   ```

2. Offer both languages, from a terminal in the project folder:
   `skate op project.setLanguages --languages en,fr --startup en` (then reopen the project in the editor if it was open).
3. Right-click in the Hierarchy: **UI > Button**. Select `Canvas/Button`. In the Inspector, under **UI Button**:
   set **Label key** to `hud.equip`, then add one entry to **Label args**: `@items.sword`. Hover the field: the tooltip
   explains the `@` form.
4. Press Play: the button reads **Equip Sword**. Stop.
5. Change the arg to `@@items.sword`, press Play: the button reads **Equip @items.sword** (the escape). Change it to
   `42`: **Equip 42**. Stop and set it back to `@items.sword`.
6. Add **UI > Pause Menu** to the scene (right-click in the Hierarchy). Press Play, press Escape, click **Language**
   until the game is in French, then Resume: the button reads **Équiper Épée**. Stop.
7. Same check on a text: **UI > Text**, set **Key** `hud.equip` and **Args** `@items.sword`. In Play it reads
   **Equip Sword**, and **Équiper Épée** after switching to French.

## Not run by the agent

- The editor walk-through above (the unit test `UiButtonLabelArgsTest` covers the drawn labels in en and fr, the
  runtime `setLabel` change and the `@`/`@@` rules).
- Changing a button label from a script: needs the scripting facade (`ScriptUiButton`), requested from skate-scripting.
