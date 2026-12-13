# AST-73: cooked textures, baked fonts, WebP/PNG, Ogg (TLG-12 §6 slice 8)

## Textures: ASTC 4x4 in KTX2

- `AssetsPacker.pack(cookTextures = true)` adds `<image>.ktx2` beside each packed PNG, JPEG, TGA, BMP, GIF, PSD and
  WebP image. `.hdr` stays as it is (LDR ASTC only). The image's import settings choose the format (sRGB or UNORM)
  and whether it has the full mip chain (2x2 box filter).
- `Astc` is a pure-Kotlin encoder. It writes two layouts only, so every field is a plain bit field (no trit or quint
  integer encoding), with one partition, 8-bit endpoints and a 4x4 weight grid:
  - opaque blocks: endpoint mode 8 (RGB) with 3-bit weights (block mode 0x053);
  - other blocks: mode 12 (RGBA) with 2-bit weights (0x042).
- Endpoints come from the principal axis, then two least-squares passes. Quality is about that of BC1/ETC2.
  Gradients that run in two directions within a block lose the most.
- `Ktx2` writes and reads KTX 2.0 with a basic data format descriptor (`KHR_DF_MODEL_ASTC`). Levels are stored
  smallest first and 16-byte aligned, with no supercompression.
- Desktop fallback (desktop GPUs lack ASTC): `TextureLoader` decodes level 0 to RGBA8 and generates mips on upload.
  It does so when the image itself is missing (a pack that carries only cooked textures), for a `.ktx2` path, and for
  KTX2 bytes in memory. `AssetsManager.resolveTexture` and `AssetPaths.localPath` find a cooked-only entry.
- A present image always wins, so desktop games keep full quality. The desktop pack therefore carries both copies.
  AND-6 (the Android target) can drop the sources. A desktop export could pass `cookTextures = false`, but nothing
  does yet.
- AST-76 adds `<image>.etc2.ktx2` (ETC2 RGB8, or RGBA8 with EAC alpha, from the same mip chain) for GL ES 3.0 GPUs
  without ASTC. `TextureCooker.pick(supportsAstc)` chooses the file and `Ktx2.glInternalFormat` the upload enum. The
  desktop fallback reads ASTC first, then ETC2. See `docs/testing/AST-76.md`.
- To check on a real ASTC decoder (AND): the GL ES backend uploads the `.ktx2` levels as
  `GL_COMPRESSED_RGBA_ASTC_4x4` or `GL_COMPRESSED_SRGB8_ALPHA8_ASTC_4x4`. An emulator test comparing that against
  `Astc.decode` would confirm the bit layout on a hardware decoder. The unit tests pin the layout against the spec by
  hand only.

## Fonts: baked SDF atlases

- The export writes `<font>.sdffont` for each packed TTF/OTF (`SdfFont.generate` under its import settings) and
  `engine:Fonts/default.sdffont` for the default UI font. Format: `CookedFontFormat` v1 (magic, version, deflated
  atlas, metrics and glyphs).
- `CookedFonts.readFile(path)` reads the atlas beside an extracted font, unless the font is newer.
  `CookedFonts.readDefault(paths)` reads the default font's atlas from the pack.
- Hooking these into `SdfFont.create` / `Engine.loadFont` is GUI's (reported as NEEDS GUI). Until then, the game
  still rasterizes on desktop, which works.
- `AwtFontSource` now opens a font from a stream. Java2D kept a font created from a `File` open, and Windows then
  refused to delete or rename it, for example after an export.

## WebP and PNG

They already decode through `ImageDecoder` (AST-71). `WebpDecoder` (ImageIO) moves to `decode/desktop`, and a guard
keeps the other runtime asset code off it.

## Ogg: not done, needs a decision

The design says "Ogg through a pure-Java decoder". The only one on Maven Central is JOrbis (`org.jcraft:jorbis:0.0.17`,
2012), which is LGPL. Every other dependency the engine ships is permissive. An LGPL jar inside a game jar or APK
obliges the game's author to let players replace it.

### Questions for the human

1. How should Android decode Ogg Vorbis?
   - **(Recommended) Android's own decoder** (`MediaExtractor` + `MediaCodec`, which has read Vorbis since API 16; our
     minimum is 36) in the Android `AudioDecoder` (AND). No new dependency, no licence question. The desktop keeps
     stb_vorbis.
   - Add JOrbis (LGPL) as a dependency and use it on Android.
   - Port stb_vorbis (public domain) to Kotlin: about 5,000 lines of C, a large and risky task.

   **Decision (lead, 2026-12-08):** Android decodes Ogg Vorbis with `MediaExtractor` + `MediaCodec` in AND's
   `AudioDecoder`. No JOrbis, no port. AST-73 closes with textures, fonts and WebP.
