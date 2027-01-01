# GUI-33: project string tables in Play and in exported games

A new Marble Run or Falling Blocks project writes its HUD text to `Assets/strings.properties`. Before this change the editor
never loaded that table, so the HUD showed placeholders such as `!!marble.level!!` in Play and in an exported game.
The editor now loads it when the project opens (over the engine's game text), and an export packs it next to the
engine's tables. Translations sit next to it as `strings_<language>.properties` (`strings_fr.properties`).

## Steps

1. Editor: **File > New Project**, template **Marble Run**, any name. Wait for the project to open.
2. Press **Play**. The top-left HUD reads `Level 1: ...`, `Lives  3`, `Gems  0 / ...`, `Time  0:00.0`, and the
   controls line at the bottom is plain text. No text shows `!!` around a key.
3. Press **Stop**. Create a **Falling Blocks** project the same way and press **Play**: `Score  0`, `Lines  0`, `Level  1`,
   `Best  0`, `NEXT` and the four controls lines show as text. Press `P`: `PAUSED  (P to resume)` shows.
4. Stop Play. Open the Marble Run project again (**File > Open Project**). Press Play: the Marble Run text shows, and
   no Falling Blocks text is left over.
5. Translation fallback: in the Marble Run project, create `Assets/strings_fr.properties` holding only
   `marble.lives=Vies  %s`. Close and reopen the project. Press Play, open the pause menu (`Esc`) and set
   **Language** to French. The lives line reads `Vies  3`; the other HUD lines keep their English text.
6. Export: **File > Export** the Marble Run project, then run the exported game from its `Builds` folder. The HUD
   shows the same text as in step 2 (and `Vies  3` after switching the language to French in its pause menu).
7. Repeat step 6 with the Falling Blocks project.

## Notes

- Text edited in `Assets/strings.properties` while the project is open shows after the project is reopened.
- A key defined both by the project and by the engine's game tables takes the project's text.
