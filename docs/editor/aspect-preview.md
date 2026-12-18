# Aspect preview

The viewport toolbar's aspect dropdown (after the full-screen button) previews the game at another screen ratio: the
viewport draws the largest rect of that ratio, centred, with dark bars on the two other sides. The camera, the game UI,
UI picking, the UI rect gizmo and Play's mouse all use that rect, so what you see is what a player with that screen
sees.

| Entry | Ratio |
|---|---|
| Project (16:9) | Only when the project has a FIXED aspect (Project Settings, `project.setDisplayAspect`); the default then. |
| Free | The panel's own ratio (the default of an adaptive project). |
| 16:9, 16:10, 21:9, 32:9, 4:3 | Monitors, from common to super-ultrawide. |
| 9:16 (phone), 9:19.5 (phone) | Portrait phones. |

**Simulate safe area** (at the bottom of the list) insets the game UI by a 44 px notch on the long edge of the phone
ratios, darkened in the viewport, as a phone's cutout does. Canvases with `useSafeArea` (the default) keep their root
inside it; a full-screen background on a canvas with `useSafeArea = false` still covers it.

The preview is an editor setting (`viewportAspect` in the editor settings), kept after a restart; the project never
changes. The CLI and MCP set it with `viewport.setAspectPreview` (`aspect` = a ratio above, `free` or `project`;
`safeArea` = true or false); in a CLI or MCP session it shapes the images of `scene.capture` and `scene.record`: the
largest rect of the ratio inside their `width` x `height`.

UI scripts read it as `window.game_viewport/toolbar.aspect` (`project`, `free`, `16:9`, …, with `+safe` when the notch
is simulated), click it to open the list and pick an entry as `popup/<entry>`, such as `popup/9:19.5 (phone)`.
