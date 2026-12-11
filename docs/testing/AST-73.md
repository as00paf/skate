# AST-73: exports carry cooked textures and baked fonts

Exports now also pack:
- an ASTC `.ktx2` for each image, which the GL ES backend will upload; the desktop decodes it when the image is
  missing;
- a baked `.sdffont` atlas for each font;
- the default UI font's atlas, as `engine:Fonts/default.sdffont`.

Design: `docs/design/AST-73.md`.

## Human test

On the desktop nothing should look different, because a desktop game still reads the images themselves.

1. Export a project with textured models, a UI with a custom TTF font, and the pause menu (File > Export).
2. Check that the log reports no `Could not cook` warning. Open the export's `manifest.json`: each image has a
   `….ktx2` entry, each font a `….sdffont` entry, and `engine:Fonts/default.sdffont` is there.
3. Run the exported game. Textures, UI text and the pause menu look as before.
4. In the editor, delete or rename a project font after the export: Windows now allows it. Before, Java kept the
   file open.

The cooked textures only show on Android (AND), or in a pack without the images. That case is covered by
`ExportedCookedTexturesAndFontsTest`.

Automated:
- `AstcTest`: block layouts, exact two-colour and flat blocks, gradient PSNR, odd sizes, blue contraction,
  void-extent blocks, refusals.
- `Ktx2Test`: header layout, round trip, refusals.
- `TextureCookerTest`: mip chain and format from the settings, loader fallback, in-memory decode.
- `CookedFontFormatTest`.
- `ExportedCookedTexturesAndFontsTest`.
- `CookedRuntimeOffAssimpTest`: the guards.
