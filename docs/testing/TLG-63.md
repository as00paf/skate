# TLG-63: pause menu tailored to each template

Each New Project template now writes the pause menu it needs into the new project's `game.settings.json`
(`hiddenEntries` for built-in rows, `hiddenOptions` for game options). Resume and Quit always show.

| Template | Pause menu rows (top to bottom) |
|---|---|
| Empty | Resume, Restart, Save / Load, Language, Frame rate, Quit, Volume |
| Skate Game | Resume, Restart, Save / Load, Language, Frame rate, Control scheme, Input device, Control hints, Quit, Volume |
| Feature Showcase | same as Skate Game |
| Falling Blocks | Resume, Restart, Language, Quit, Volume |
| Marble Run | Resume, Restart, Language, Frame rate, Quit, Volume |
| Big Island | Resume, Restart, Language, Frame rate, Quit |
| Parkour | Resume, Restart, Language, Frame rate, Quit, Volume |
| Racing | Resume, Restart, Language, Frame rate, Quit, Volume |

Projects created before this change keep their old `game.settings.json` and so still show the full menu.

## Steps

1. Start the editor. File > New Project, pick **Marble Run**, create it.
2. Press Play, then Esc (or gamepad B). Expected: the menu shows Resume, Restart, Language, Frame rate, Quit and the
   volume slider; there is no Save / Load row and no Control scheme / Input device / Control hints row. The panel
   has no empty gap where the hidden rows were.
3. Move through the menu with the arrow keys or d-pad: focus goes from row to row with no invisible stops.
4. Stop. Project Settings > Game > Pause menu options: Frame rate is ticked, the three skate options are unticked.
5. Repeat steps 1-2 with **Skate Game**: all rows show, including Save / Load and the three skate options.
6. Repeat steps 1-2 with **Big Island**: no Save / Load and no volume slider.
7. Repeat steps 1-2 with **Falling Blocks**: no Save / Load and no Frame rate row.
8. Export the Marble Run project and start the exported game; Esc shows the same menu as in step 2.

Headless check: `TemplatePauseMenuTest` creates each template's project files through `ProjectCreator.prepare` and
builds the pause menu from the written `game.settings.json` with the options the hosts register.
