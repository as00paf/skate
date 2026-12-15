# GUI-37: UI inspector bounds and asset pickers

Headless coverage: `ComponentInspectorWidgetTest` (every UI field's `@Range` is honoured and holds its default; the
UI inspector honours `@AssetRef`; no GUI pending gap left).

Manual steps (editor, not run by the agent):

1. Open a scene, add a GameObject with a UI Canvas, then a child with UI Element + UI Text.
2. In UI Text, drag **Font Size** left: it stops at 1. Below **Font**, a dropdown lists the project's and the
   engine's fonts; pick one and the text redraws in it. Undo (Ctrl+Z) restores the previous font.
3. Drag a `.ttf` from the Asset Browser onto the Font field: the path is set. A texture dropped there is refused.
4. Add UI Image: **Texture path** has the same dropdown with textures, and accepts textures dropped from the Asset Browser.
5. On the UI Canvas, drag **Reference Width/Height** left: they stop at 1. On a UI List, **Item Height** stops at 1.
6. On a UI Element set the anchor preset to Stretch: **Width/Height** can still go negative (down to -16384).
