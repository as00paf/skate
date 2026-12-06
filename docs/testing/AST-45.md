# AST-45: texture import settings

Uses the Feature Showcase's `[Materials] Textured` cube (the asphalt texture), in the Materials area.

1. Create or open the Feature Showcase project (engine defaults copied, the default). Fly to the Materials area and
   look closely at `[Materials] Textured`.
2. In the Project window, select `Assets/Textures/asphalt.png`. The Properties window shows sRGB colour, Filtering,
   Mipmaps, Wrap and Compression.
3. Set **Filtering** to *Point*, untick **Mipmaps**, then **Apply**. Expected: the cube's asphalt turns blocky up close
   right away, without reopening the scene. `asphalt.png.meta` now has `texture.filter: POINT` and `texture.mipmaps: false`.
4. Press Play: the cube stays blocky. Stop.
5. File > Export, run the exported game, fly to the Materials area: the cube is blocky there too.
6. Ctrl+Z: the asphalt is smooth again and the Command History shows "Texture Import Settings"; Ctrl+Y makes it blocky again.
7. Tick **sRGB colour** and **Apply**: the asphalt turns darker right away (its pixels are now decoded from sRGB), and
   `asphalt.png.meta` has `texture.srgb: true`. Set **Compression** to *Compressed* and **Apply**: the cube looks the
   same or very slightly blurrier, and the `.meta` has `texture.compression: COMPRESSED`. No note under the rows says
   these settings only save.
