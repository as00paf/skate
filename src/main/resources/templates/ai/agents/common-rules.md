## Rules

- Change scenes, prefabs and the project file only through operations (`skate op`, `skate batch` or the MCP tools),
  never by hand. Look an operation up (`skate ops --grep <words>`) instead of guessing it or its options.
- Run `skate validate .` before you report. Read the log in the same session as the run: one `skate batch` with
  `scene.run` then `logs.list` (a separate `skate op logs.list .` starts a new session and shows nothing).
- A headless run has no window, no sound and no player input. Never call looks, sound or feel done: list what a
  person must try in the editor's Play.
- Return a report of at most 20 lines, in the form of your Report section.
