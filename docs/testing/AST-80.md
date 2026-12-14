# AST-80 manual test: cooked ASTC/ETC2 textures load as they are on block-format devices

Branch: `agents/assets` (AND-12 merged in). There is nothing new to see in the editor: desktop devices list no block
formats, so the editor and desktop games still decode cooked textures to RGBA8. The new path starts once the Android
player runs a game (AND-3). Run every check from the repository root in WSL. Run nothing outside the build queue, and
do not start the emulator yourself: the builder boots it.

## What changed

On a device whose `RhiCaps.blockFormats` is not empty (GL ES), `TextureLoader` and `AssetsManager.resolveTexture` do
three things:
- They load `TextureCooker.cookedPathFor(path, ASTC_4X4 in caps)`: `<image>.ktx2` when ASTC is listed, otherwise
  `<image>.etc2.ktx2`. The cooked file is used even when the image is packed too.
- They create the texture with `TextureDesc.blocks` (ASTC 4x4, ETC2 RGB8 or ETC2 RGBA8, read from the KTX2 format)
  and `mipLevels` set to the cooked level count.
- They call `uploadBlocks` once per level. No RGBA8 decode, no generated mips.

Three cases fall back to the old RGBA8 decode: a cooked format the device does not list, a flipped load, and code
that reads the pixels on the CPU (terrain layers, editor thumbnails).

## Checks

1. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.assets.loaders.*" --tests "com.pafoid.skate.engine.utils.ExportedCookedTexturesAndFontsTest"`
   Expected: exit 0, no `FAILED` line. `TextureLoaderBlocksTest` (10 tests) uses a fake device that lists block
   formats:
   - ASTC device: every ASTC level is uploaded as it is, sRGB is taken from the cooked file, and no mips are generated.
   - ETC2-only device: it picks `.etc2.ktx2` (RGB8 when the image is opaque, RGBA8 when it has alpha).
   - The cooked file wins over a present image.
   - The RGBA8 fallbacks still work: CPU readers, flipped loads, an in-memory ASTC file on an ETC2-only device, and a
     desktop device.
   - Hot-reload `replace` works.

   `BlockFormatDevice_LoadsThePackedCookedFileInItsFormat_EvenWithThePngPacked` exports a real pack and runs
   `resolveTexture` through it on an ASTC device and on an ETC2-only device.
2. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.assets.loaders.TextureLoaderRhiTest"`
   Expected: exit 0. The desktop RGBA8 path is unchanged.
3. AND-12's device test still passes:
   `tools/herdr/build.sh android device --tests "com.pafoid.skate.android.CookedTextureUploadTest"`
   Expected: exit 0, `tests: 3 run, 0 failures`.
