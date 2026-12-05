# REN-56: sRGB and compressed textures, how to test

Windows, from the repository root in `cmd`. The editor steps use the Feature Showcase project; the GPU tests run
headless (hidden window), with Vulkan opt-in.

## What changed

- A texture's `.meta` picks its pixel format (`TextureLoader.format`): **sRGB colour** gives `SRGBA8` (the GPU decodes
  sRGB to linear when it samples, as the shaders expect), **Compression: Compressed** gives `COMPRESSED_RGBA` /
  `COMPRESSED_SRGBA`.
- Compressed textures are stored as BC3 (DXT5) blocks on both backends: OpenGL `GL_COMPRESSED_(SRGB_ALPHA|RGBA)_S3TC_DXT5_EXT`
  (needs `EXT_texture_compression_s3tc` and `EXT_texture_sRGB`), Vulkan `VK_FORMAT_BC3_(SRGB|UNORM)_BLOCK` (needs the
  `textureCompressionBC` feature, now enabled when present). The blocks are encoded on the CPU (`BlockCompression`), so
  both backends sample the same texels; the mip chain is built on the CPU too, in linear light for sRGB. Without
  support the texture stays uncompressed (`RhiCaps.blockCompression` false).
- The Feature Showcase Materials area has a front row of three cubes, each with the same colour chart (grey steps,
  warm and cool rows) imported differently: `[Materials] Linear Texture`, `[Materials] sRGB Texture`,
  `[Materials] Compressed Texture` (`Assets/Textures/ShowcaseChart{Linear,sRGB,Compressed}.png`).

## Steps

1. **Unit tests.** `gradlew.bat :test --tests com.pafoid.skate.engine.render.rhi.BlockCompressionTest --tests com.pafoid.skate.game.samples.ShowcaseChartTest`
   -> PASSED (BC3 sizes, round trip, opposed-channel gradient, edge blocks, sRGB-correct downsampling, Vulkan format
   mapping; the chart image and its `.meta`).
2. **Formats on the GPU.** `gradlew.bat testGpu --tests com.pafoid.skate.engine.render.rhi.TextureFormatsGpuTest`
   -> PASSED. A 16x16 gradient is drawn 1:1 in each format. The output lines read `error <= 2` for all four formats,
   `block compressed true / native true` for the two COMPRESSED ones (GL reports `GL_TEXTURE_COMPRESSED` with a DXT5
   internal format, down to the last mip).
3. **Showcase cubes.** `gradlew.bat testGpu --tests com.pafoid.skate.engine.render.texture.SrgbShowcaseGpuTest`
   -> PASSED. The line `REN-56 gl formats {...}` lists `RGBA8`, `SRGBA8`, `COMPRESSED_SRGBA (block compressed)`; face
   brightness about Linear 130, sRGB 97, Compressed 98. Frames in `build\ren56\chart-*-gl.png`.
4. **Both backends.** `set SKATE_RHI=vulkan` and `set SKATE_VK_VALIDATION=0` (until the LunarG SDK is installed), then
   rerun steps 2 and 3. Step 2 also prints `gl vs vulkan max diff` (0 on the reference machine), step 3 writes
   `chart-*-vulkan.png` and `chart-*-diff.png` (max diff 1).
5. **In the editor** (human). Create a Feature Showcase project, click *Materials* in the Demo areas list. In the
   front row, the **Linear** cube looks washed out (pale greys, weak tints); the **sRGB** and **Compressed** cubes look
   alike, darker with stronger contrast and colour, which is how the chart looks in an image viewer.
6. Select `Assets/Textures/ShowcaseChartLinear.png` in the Project window, tick **sRGB colour**, **Apply**: the Linear
   cube turns as dark as the sRGB one at once. Set **Compression** to *Compressed*, **Apply**: no visible change (BC3
   keeps the 4 px cells). Ctrl+Z twice restores it. The note under the rows still says these two only save (EDT
   follow-up); ignore it.

Checked without launching the editor: steps 1 to 4 ran headless on 2026-12-05; steps 5 and 6 were read against
`FeatureShowcase.materials()` (cube names, chart files) and the texture import Apply path (`TextureLoader.uploadToGPU`
recreates the texture with `desc(settings)`, so a format change applies right away).
