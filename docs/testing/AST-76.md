# AST-76: exports carry ETC2 textures beside ASTC

Each packed image now has two cooked files, built from one decode and one mip chain:
- `<image>.ktx2`: ASTC 4x4 (AST-73), for GPUs that sample ASTC;
- `<image>.etc2.ktx2`: ETC2 with mips, for GL ES 3.0 GPUs without ASTC. Opaque images use RGB8; images with any
  texel that is not fully opaque use RGBA8 (EAC alpha). sRGB follows the import settings, as for ASTC.

At run time, `TextureCooker.pick(supportsAstc)` / `cookedPathFor(path, supportsAstc)` chooses ASTC when the GPU
supports it, else ETC2. `Ktx2.glInternalFormat` gives the GL ES enum for the upload. Wiring this into the GL ES
backend is AND's job. On desktop, the image itself still wins. When the image is missing, the desktop decodes the ASTC
file, else the ETC2 file.

The codec is pure Kotlin (`Etc2`). The encoder writes the individual, differential and planar colour modes, whichever
fits each block best, plus EAC alpha. The desktop decoder reads those modes and refuses T and H blocks, which the
encoder never writes (the same approach as the ASTC fallback).

Cost: the export takes longer and the pack grows by the ETC2 copies (8 bytes a 4x4 block for opaque images, 16 with
alpha).

## Human test

On desktop nothing should look different.

1. Export a project with textured models, including one texture with transparency (for example a decal or foliage
   PNG). Use File > Export, or `skate pack <project>` in the CLI, which runs the same packer.
2. Check that the log reports no `Could not cook` warning. Open the export's `manifest.json`: each image has both a
   `….png.ktx2` and a `….png.etc2.ktx2` entry.
3. Run the exported game. Textures look as before.

The ETC2 files only show on an Android GL ES 3.0 device without ASTC (AND), or in a pack without the images and their
ASTC files. That case is covered by `ExportedCookedTexturesAndFontsTest.PackWithOnlyTheEtc2Texture_LoadsItThroughTheDesktopFallback`.

Automated:
- `Etc2Test`: hand-built individual, differential, planar and EAC blocks decode as the spec says; T and H blocks
  are refused; flat blocks and constant alpha round-trip exactly; gradient, edge and noise PSNR; odd sizes.
- `Ktx2Test`: ETC2 round trip for the four formats, descriptor (`KHR_DF_MODEL_ETC2`, block size, samples), GL enums,
  refusals.
- `TextureCookerTest`: both formats from one mip chain, RGB8 for opaque and RGBA8 for translucent images, paths and
  the pick, loader fallback to the ETC2 file.
- `ExportedCookedTexturesAndFontsTest`: the pack carries both files, and an ETC2-only pack loads on desktop.
