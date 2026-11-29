# REN-45 / EDT-120 — Post-processing panel: how to test

Start from a project that has the Feature Showcase (`.\gradlew.bat run`, File > New Project, or one made after TLG-08).
Open the `FeatureShowcase` scene and fly to the `Materials` pad: its glowing cube shows bloom best.

1. **Window.** View > Windows > Scene > **Post-Processing**. It docks on the right next to Properties, with `?` and
   Maximize next to its tabs **Project defaults** / **This scene**. The line under them names the graphics quality.
   With no project open (File > Close Project), the window shows the "no project" message instead of the rows.
2. **Project defaults, live, one undo step.** In **Project defaults**, drag Bloom > **Intensity** to about 1.5: the
   glow around the cube grows while you drag. Ctrl+Z puts the whole drag back in one step (Edit > Command History shows
   one "Set Post-Processing Defaults"); Ctrl+Y redoes it. Tick SSAO > **Enabled**: corners and contact areas darken.
3. **Saved with the project.** File > Close Project: the unsaved prompt lists the project ("project settings"). Save,
   reopen the project: bloom intensity and SSAO are as you left them. In the `.skateproject` file, `postProcess` holds
   `bloomIntensity` and `ssaoEnabled: true`.
4. **Scene override.** Switch to **This scene** and click **Add scene override**. Every row is greyed and shows the
   project value. Tick the override box of Bloom > **Intensity** and set it to 0: the glow disappears in
   `FeatureShowcase` only; `MainScene` keeps the project's bloom. The scene tab gets its unsaved mark. Select the scene
   root in the Hierarchy: the Inspector's **Post-Processing** component shows the same rows. Untick the override:
   the project value comes back; Ctrl+Z ticks it again. **Remove scene override** removes the component (undoable).
5. **Quality preset caps, never rewrites.** Project Settings > Graphics > **Overall Quality** = Low: bloom, SSAO and
   FXAA switch off in the viewport and each section says "Switched off by the graphics quality (Low)", but the
   values and boxes stay as authored. Back to High: everything you set returns unchanged.
6. **Render graph toggles are saved and undoable.** View > Windows > **Render Graph**, expand Post-Processing and
   untick **Bloom**: the glow goes away, and the Post-Processing window's Bloom > **Enabled** box unticks too (project
   scope, or the scene's when the scene overrides it). Ctrl+Z ticks it again. **Enable all** brings back every
   unticked pass in one undo step. Unticked whole passes still come back when a project opens.
7. **Exported game.** Keep a visible change (e.g. SSAO on, bloom intensity 1.5), File > Export Project, run the game:
   it looks like the editor viewport at the same quality. Set `"graphicsQuality": "LOW"` in the game's
   `game.settings.json` and restart: bloom, SSAO and FXAA are off.
8. **Automated.** `.\gradlew.bat :test --tests "*PostProcess*" --tests "*SetRenderPassEnabledCommandTest"
   --tests "*GraphicsSettingsApplyTest" --tests "*UndoCoverageGuardTest"`: all pass.
