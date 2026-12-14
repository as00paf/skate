# AND-12 review: RHI additions for cooked block uploads (REN-89)

Reviewer: skate-render. Code: `agents/android` commit `c2fdd1702` ("AND-12: GL ES uploads cooked ASTC and ETC2
levels as they are"). Scope: `BlockFormat`, `RhiCaps.blockFormats`, `TextureDesc.blocks`, `RhiTexture.uploadBlocks`,
the GL ES `glCompressedTexImage2D` path and the ASTC probe upload, plus how the desktop GL and Vulkan backends
behave with these additions.

AND-12 is not on master yet, so `agents/render` cannot hold the fixes. Each finding below says who fixes it and when.

Status (REN-90): F1 to F4 fixed in `rhi/`, `rhi/opengl` and `rhi/gles`; the `VulkanDevice.createTexture` call and its
test are left to skate-vulkan.

## Verdict

The additions match the RHI's shape: an additive capability set on `RhiCaps`, a desc field, and one new texture
call with a default. The OpenGL and Vulkan defaults are unchanged. The GL ES path is correct. There is one real gap:
desktop GL and Vulkan accept a block desc without complaint. The other findings are small.

## What was checked and holds

- **Caps on every backend.** `RhiCaps.blockFormats` defaults to empty. `OpenGlDevice` and `VulkanDevice` build
  `RhiCaps(...)` without the field, so both report empty. GL ES reports ETC2 (core since ES 3.0) always, and ASTC
  4x4 only when both the linear and sRGB formats are in `GL_COMPRESSED_TEXTURE_FORMATS` and pass the probe upload.
- **The probe upload** (`GlesDevice.accepts`) drains stale errors first and turns `GL_DEBUG_OUTPUT` off around the
  expected refusal. It binds and deletes a texture of its own. It runs from `readCaps()` in two places:
  - At construction, `staging` was moved above `features`/`caps`, so the staging buffer exists when the probe uses it.
  - In `restore()`, `bindings.invalidate()` at the end clears the probe's bind.
- **Context loss.** `GlesDevice.createTexture` always passes `retainContents = true`, so every block level is kept
  and `respecify` uploads it again with `compressedTexImage2D`. Render-target attachments (the only textures that
  retain nothing) can't be block textures.
- **Sizes.** `BlockFormat.size` rounds up to whole 4x4 blocks, so levels smaller than 4 px take one block.
  `uploadBlocks` rejects a buffer of the wrong size before any GL call.
- **Refusals on GL ES.** A block texture refuses `upload`, `uploadRegion` and `generateMips`. A non-block texture
  refuses `uploadBlocks`. A format missing from the caps is refused at creation, and a non-2D block desc is refused
  in `TextureDesc.init`. Unit tests cover each refusal (`GlesBlockTextureTest`).
- **sRGB mapping.** `GlesFormats.blocks` picks the sRGB internal format from `desc.format.isSrgb`, which covers
  `SRGBA8` and `COMPRESSED_SRGBA`. The values match the KTX2 `vkFormat` table (test
  `InternalFormat_MatchesKtx2_ForEveryCookedFormat`).

## Findings

### F1 (should fix): desktop GL and Vulkan accept a block desc, and fail late

`OpenGlDevice.createTexture` (`GlTexture`) and `VulkanDevice.createTexture` (`VkResources.createTexture`) never
read `desc.blocks`. A caller that skips the caps check gets an uncompressed RGBA texture back:

- `upload()` accepts RGBA data on it.
- `uploadBlocks()` throws `UnsupportedOperationException` from the interface default, at the first level, far from
  where the wrong desc was made.

GL ES refuses the same desc at creation. The backends should agree: refuse at `createTexture`.

Fix (≈6 lines plus tests):

- Add one shared check in `rhi/`, for example
  `fun RhiCaps.requireBlocks(desc: TextureDesc) = require(desc.blocks == null || desc.blocks in blockFormats) { "$backend does not store ${desc.blocks} blocks: $renderer" }`.
- Call it first in `createTexture` on all three devices. In `GlesTexture.init` it replaces the inline `require`.
- Unit tests: `OpenGlDevice` and `VulkanDevice` (mocked) refuse a `blocks = ETC2_RGB8` desc. Both report empty
  `blockFormats`.

Owner: skate-render (`rhi/`, `rhi/opengl`) and skate-vulkan (`rhi/vulkan`), once AND-12 is on master. Filed as a
follow-up for the lead. If AND-12 has not been integrated yet, AND can add it to that commit: it touches only
`createTexture` lines.

### F2 (nit): the default `uploadBlocks` message prints `null`

On a texture without `blocks`, the default says "This device stores no null blocks". Suggested wording:
`"${desc.blocks ?: "Uncompressed"} blocks are not stored by this device: create block textures only for RhiCaps.blockFormats"`.
After F1, the default can only be reached by a non-block texture, so a plain
`throw IllegalArgumentException("Not a block texture: $desc")` matches GL ES. Owner: whoever lands F1.

### F3 (minor): `TextureDesc` does not limit `format` when `blocks` is set

The doc says `format` "then only says whether it is sRGB". GL ES still reads it in two places:

- `GlesFormats.filter` forces `NEAREST` for depth formats and for `RGB32F` without `floatLinear`.
- `GlesFormats.texture(desc.format, …)` is computed and never used.

A block desc with `format = RGB32F` or `DEPTH32F` would sample `NEAREST` for no reason. Suggested rule in `TextureDesc.init`:
`require(blocks == null || format == PixelFormat.RGBA8 || format == PixelFormat.SRGBA8)`. `COMPRESSED_*` should also
be refused, because it means the other, CPU-encoded compression path. Owner: skate-render with F1. Cost: one line
and one test.

### F4 (doc): two compression paths now sit side by side

There are now two compression paths:

- `PixelFormat.COMPRESSED_*` with `RhiCaps.blockCompression` and `RhiTexture.isBlockCompressed`: RGBA8 uploads,
  BC3-encoded on the CPU, desktop GL and Vulkan only.
- `TextureDesc.blocks` with `RhiCaps.blockFormats` and `uploadBlocks`: cooked offline, GL ES only for now.

`isBlockCompressed` stays `false` on a GL ES block texture, and its doc ("uploads still take RGBA8") is right only
for the first path. Nothing breaks: only GPU tests and the sRGB showcase label read it. Suggested change: one
sentence in both KDocs naming the other path. Leave the property's meaning as it is. Owner: skate-render with F1.

### Not a finding: "empty on desktop"

Desktop GL 4.3 lists ETC2 as core, but drivers decode it in software. Vulkan has `textureCompressionETC2`/`ASTC_LDR`
features on mobile GPUs. Leaving desktop at empty is the right default: the cook for desktop is BC, not ETC2/ASTC. A
Vulkan-on-Android backend would fill `blockFormats` from the device features.

## Tests

The AND-12 tests (`GlesBlockTextureTest` unit, `GlesBlockTextureGpuTest`, the emulator `CookedTextureUploadTest`)
cover the GL ES path. This review changed no code. F1 to F3 bring their own unit tests when they land.
