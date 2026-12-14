# AND-10 review: the GL ES 3.0 fallback path (REN-91)

Reviewer: skate-render. Code: master commit `15c16e2b0` ("AND-10: GL ES backend runs on GL ES 3.0 as well as
3.2"). Scope: the sampler-array rewrite and the version line in `GlslToGles`, the float render-target fallbacks
(`GlesFeatures`, `GlesFormats.attachment`, `GlesReadback`), the 3.0 caps and ASTC probe in `GlesDevice`, and whether
anything else in `rhi/gles` or `assets/Shaders` needs more than GL ES 3.0 / GLSL ES 3.00.

Status: F1 is fixed on `agents/render` (the warning). F2 is fixed by REN-94 (RGBA8 picking target, id bytes in R, G and
B). F4 is fixed by REN-95 (every call form expanded, any other dynamic use rejected with its line). F3 is filed below;
F5 to F7 are notes.

## Verdict

The 3.0 path is sound. The backend calls only GL ES 3.0 entry points. Every 3.2-only feature it touches (depth clamp,
timer queries, anisotropy, float linear filtering, `GL_DEBUG_OUTPUT`) is gated on an extension or on the version. The
engine shaders use nothing newer than GLSL ES 3.00 once the sampler-array rewrite has run. The one real gap is
picking on a device without `EXT_color_buffer_float`. There, entity ids lose precision or clamp, and the editor and
any game that picks get the wrong entity without an error.

## What was checked and holds

- **API surface.** Every call in `GlesApi` is GL ES 3.0 core: VAOs, UBOs (`bindBufferBase/Range`), instancing,
  `texImage3D` for arrays, `framebufferTextureLayer`, `blitFramebuffer`, `drawBuffers`, `readBuffer` and queries. Nothing
  in `rhi/gles` uses `CLAMP_TO_BORDER`, cube-map arrays, multisample textures, `glFramebufferTexture`, per-buffer blend,
  base-vertex draws or SSBOs. `Wrap` has only `REPEAT` and `CLAMP_TO_EDGE`.
- **Gated features.** `GlesStateOps` turns `DEPTH_CLAMP` into a no-op without `EXT_depth_clamp`, and the vertex shader
  clamps instead. `GlesTimer` uses `EXT_disjoint_timer_query`. Anisotropy is set only with `features.anisotropy`.
- **ASTC probe on 3.0.** `GL_DEBUG_OUTPUT` is touched only on 3.2 or with `KHR_debug`. The stale-error drain moved
  after the debug toggle, so the toggle's own error (if any) is drained too.
- **Version line.** The `#version` line now comes first, with the lines before it dropped. Only blank lines or a
  `#type` leftover can precede it, and GLSL forbids anything else there. `#line ${version + 2}` still maps driver
  errors to the source lines. GLSL 3.30 and GLSL ES 3.00 both read `#line n` as "the next line is n".
- **Sampler-array rewrite.** GLSL ES 3.00 indexes sampler arrays with constant integral expressions only, and loop
  indices are not constant in 3.00. The engine's three sampler arrays (`uTextures[8]` in `picking.glsl`,
  `shader_2d_batch.glsl` and `shader_3d_texture.glsl`) are all read as `texture(uTextures[id], uv)` with a `vec2`. The
  rewrite turns each into `skate_texture_uTextures(int(id), uv)`, which switches over the 8 constant indices. The
  helper sits on the uniform's own line, so line numbers do not move. The regex does not match `mytexture(` or
  `uTexturesX[`. Strictly, GLSL 3.30 has the same constant-index rule. The desktop path relies on driver leniency
  there, and the 3.00 switch is the legal form.
- **Other GLSL ES 3.10+ constructs.** None in `assets/Shaders`: no `layout(binding=)`, no `layout(location)` on
  varyings, no `textureGather`, images, SSBOs or `bitfield*`. `#include`s are expanded before translation.
- **Float target choice.** RGB32F goes to RGBA32F, else RGBA16F, else RGBA8. RGBA16F goes to RGBA16F, else
  R11F_G11F_B10F, else RGBA8. The `(internal, format, type)` triples are legal ES 3.0 `texImage2D` combinations
  (RGBA16F and R11F_G11F_B10F both take `FLOAT` data). Sampling filters key on the declared format. That can only err
  toward NEAREST (an RGB32F target stored as RGBA16F would be filterable), never toward an incomplete texture.
- **Readback of an RGBA8-stored float target.** It reads RGBA bytes and widens them to native-order floats at
  absolute offsets, so `out`'s position and byte order are kept. Covered by `GlesEs30Test`.

## Findings

### F1 (fixed): lossy fallbacks other than RGBA8 were silent

`GlesTexture` warned only when a float target fell back to RGBA8. Two other fallbacks lose data without a log line:

- RGB32F stored as RGBA16F (a device with only `EXT_color_buffer_half_float`). The picking target is RGB32F and holds
  `entityId + 1` as a float. Half floats hold integers exactly only up to 2048, so any entity id above 2047 reads back
  rounded to a neighbouring id.
- RGBA16F stored as R11F_G11F_B10F, which drops alpha and clamps negative values.

Fix: `GlesFormats.fallbackLoss(format, stored)` names what each fallback loses, and `GlesTexture` warns once per
message. Test: `GlesFormatsTest.FallbackLoss_NamesEveryLossyFloatTarget_AndNothingElse`.

### F2 (filed, skate-render): picking returns a wrong entity on a 3.0 device without float color buffers

The warning makes the loss visible, but picking still misbehaves.

- **RGBA8 target.** Every id clamps to 1.0. `EntityIdEncoder.decode(1.0)` is 0, so every click selects entity 0
  instead of nothing.
- **RGBA16F target.** Ids above 2047 pick a neighbouring entity.

The picking pass is built in every game (`RenderResourcesFactory`) and renders on request.

Proposed task: encode the id in RGBA8 (24 bits across R, G and B, with 0 meaning no entity) in `picking.glsl`, the 3D
picking shader and `EntityIdEncoder`, with a plain RGBA8 picking target. This is exact on every backend, needs no
float color buffer, and reads back with the direct RGBA-byte path. `EntityIdEncoder` lives in `engine/utils/`.
Moving or changing it is part of that task, and every `extraPicking` writer (terrain, editor gizmos) must switch with
it.

### F3 (filed, skate-android, device check): float readback with only the half-float or packed-float extension

GL ES 3.0 core lists no float `readPixels` combination. `EXT_color_buffer_float` adds `RGBA`/`FLOAT`, but
`EXT_color_buffer_half_float` and `APPLE_color_buffer_packed_float` may only accept the implementation-chosen
combination (`GL_IMPLEMENTATION_COLOR_READ_FORMAT/TYPE`, for example `RGBA`/`HALF_FLOAT`). `GlesReadback` always reads
`RGBA`/`FLOAT` from a float target, so on such a device the read could fail with `GL_INVALID_OPERATION` and return
zeros: picking would report nothing.

The emulator exposes `EXT_color_buffer_float`, so no test reaches this. If a real half-float-only device fails, the
fix (skate-render) is to query the implementation read type when `!features.colorBufferFloat`, add a `HALF_FLOAT` read
with half-to-float widening in `GlesReadback.pack`, and test it with `FakeGlesApi`. F2 removes the need for picking.

### F4 (filed, skate-render, low): the sampler-array rewrite covers one call form

Only `texture(name[i], <vec2>)` on a `uniform sampler2D name[N]` is rewritten. Each of these stays dynamically
indexed and fails in the driver's compiler on 3.0, with the driver's message rather than ours:

- `textureLod`, `texelFetch`, `textureSize` or `textureGrad` on the array;
- a bias argument;
- arrays of `sampler2DArray` or `samplerCube`;
- an array passed to a function.

No engine shader does any of these. A user or material shader could. Proposed: after the rewrite, `GlslToGles`
rejects any remaining non-literal index into a sampler array, with the line number and a message naming the GL ES
3.0 limit.

## Notes (no action)

- **F5.** The switch helper samples inside divergent control flow when neighbouring pixels have different `fTexId`.
  Implicit derivatives, and so mip selection, are undefined there by the spec. In practice this matches what the
  desktop path already does with a dynamic index. Atlas and batch textures are mostly unmipmapped UI and sprite
  textures.
- **F6.** `RhiCaps.backend` reads "OpenGL ES 3.0" on a GL ES 3.1 context too. It names the path taken, and
  `caps.version` keeps the real version string.
- **F7.** On a 3.0 device without float color buffers, the F1 warning logs at startup in every game, because the
  picking target is allocated eagerly. F2's RGBA8 encoding removes it.
