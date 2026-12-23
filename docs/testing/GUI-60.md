# GUI-60: text in the 3D world, slice 1

This slice adds the component, its layout and the per-frame list of labels. Nothing draws it yet (REN-143), so there is no
Showcase demo and a World Text object is invisible in the viewport.

## The component can be edited

1. Open the Feature Showcase and create an empty object in the Scene Hierarchy.
2. **Add Component**, category Rendering, **World Text**. The inspector lists Text Key, Arguments, Plain Text, Line Height,
   Facing, Color, Outline, the two alignments and Font, each with a tooltip.
3. Set Text Key to `showcase.title`, Facing to Floor and pick a font. Save, reopen the scene: the values are kept.
4. Undo steps back through the edits, then removes the component.

## The UI is unchanged

The runtime UI now takes its fonts from a shared cache. Press Play: the legend, the widget panel and the line in the Victor
Mono font look as before. Open the pause menu and switch the language: the texts change at once.
