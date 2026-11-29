# Post-Processing

Post-processing effects change the whole image after the scene is drawn: a glow around bright lights, softer edges, darker corners. This window sets them for the whole project and, if you want, differently for one scene.

## Project defaults and scene overrides

- **Project defaults** are the values every scene uses. They are saved with the project.
- **This scene** lets the open scene use its own value for any single setting. Click **Add scene override**, then tick the box in front of a setting to give the scene its own value. Settings you leave unticked keep following the project defaults, even when you change those later.

Unticking a box keeps the scene's value, so ticking it again brings it back. **Clear overrides** unticks every box; **Remove scene override** deletes the scene's values.

## The effects

- **SSAO** darkens creases and corners where light is blocked.
- **Bloom** makes bright areas glow. **Threshold** sets how bright a pixel must be to glow.
- **Tonemapping** and **Gamma** adjust brightness and colours. The scene already applies both, so leave them off unless your scene needs a second pass.
- **FXAA** smooths jagged edges.

## Graphics quality

The project's graphics quality can switch costly effects off: Low turns off SSAO, Bloom and FXAA, Medium turns off SSAO. It never changes your values. An effect that is switched off by the quality says so under its title.

## Undo

Every change can be undone with Ctrl+Z. Dragging a slider is one step, however long you drag. Switching an effect on or off in the [Render Graph](render_graph.md) window changes the same saved values: the scene's value when the scene overrides it, otherwise the project default.

## Related windows

- [Render Graph](render_graph.md): see the post-processing pass and switch effects on or off.
- [Project Settings](project_settings.md): the graphics quality.
