# REN-98: default 3D shader within the GL ES 3.0 fragment uniform budget

What changed: the sun cascade matrices (`uCascadeMatrices[4]`) and the local shadow matrices
(`uLocalShadowMatrices[18]`) moved from plain uniforms into a std140 uniform block, `ShadowBlock` in `lighting.glsl`,
fed by `ShadowMatrixUbo` (binding 3, one buffer shared by every lit program, re-uploaded only when the matrices change).
That frees 88 fragment uniform vectors, so `shader_3d_default.glsl`, `terrain.glsl` and `water.glsl` link on devices
that offer only the GL ES 3.0 minimum of 224 (SwiftShader, the Android emulator's GPU, offers 261 and refused the old
shader). Shadows should look exactly as before on every backend.

`lighting.glsl` is now `@skate-contract 2`: a project override of it written for contract 1 is ignored with a log line
and the engine file is used. Merge your edits into the engine file and set `// @skate-contract 2`.

Automated:
- `FragmentUniformBudgetTest` (now `UniformBudgetTest`, see the follow-up below): every variant of the default shader (plain, WIND, INSTANCED, IMPOSTOR, SKINNED and
  combinations), plus terrain and water, counts at most 224 fragment uniform vectors as compiled for GL, GL ES 3.2 and
  GL ES 3.0 (worst-case packing: a vec4 per matrix column and per array element).
- `ShadowMatrixUboTest`: packing order, one upload for many programs, re-upload on change, block backed with shadows
  off.
- `ShadowMatrixBlockGpuTest` (deleted, [VK-27](VK-27.md)): the showcase shadow area on GL, GL ES 3.2 and bare GL ES 3.0; the shadow pass darkens
  1.4% of the frame on each, identical to master.
- `GlesShowcaseParityGpuTest`: every showcase area, GL ES against GL.

## Desktop editor (regression check)

1. Open the Feature Showcase project in the editor (OpenGL backend).
2. Go to the Shadows area. The cubes, the tall pillar and the group cast sun shadows on the floor, as before.
3. Move the sun (rotate the directional light). The shadows follow.

## Android

1. Run android-smoke (`ShowcasePlayerTest`, `ExportedApkTest`) on the emulator. The default 3D shader links and the
   showcase renders, with sun shadows.

Not run by the agent: the editor steps and android-smoke (AND-18 reruns it on this branch).

## Follow-up: android-smoke still failed (blocks count on SwiftShader)

android-smoke on master (run 49445546568) still refused `shader_3d_default.glsl`: "Fragment shader active uniforms
exceed GL_MAX_FRAGMENT_UNIFORM_VECTORS (261)". Linking on the emulator's own library
(`emulator/lib64/gles_swiftshader`, OpenGL ES 3.0 SwiftShader 4.0.0.1) showed why: legacy SwiftShader counts every
uniform block member against the stage's uniform vectors, vertex and fragment alike. Moving the shadow matrices into
`ShadowBlock` only moved 88 vectors from one pool it counts to another (94 plain + 256 `LightBlock` + 88 `ShadowBlock`
= 438, as before). Behind it, the vertex stage failed too: `SkinBlock` (100 joints) is 400 vectors, over 256.

What changed: on a GL ES 3.0 context (`GlesDevice` without ES 3.2, or `forceEs30`) `GlslToGles` lowers three array
sizes (`GlslToGles.ES30_LIMITS`), and `RhiCaps.shaderLimits` tells the CPU side to fill no more:
- `MAX_LIGHTS` 64 -> 12: `SceneLights.collect` keeps the 12 lights nearest the camera (ranked as local shadows rank
  them), in scene order, for both the shadow and the geometry pass;
- `MAX_LOCAL_SHADOW_LAYERS` 18 -> 6 (the LOW shadow quality's, which mobile tiers use): `ShadowPass` allocates at most
  6 local shadow layers;
- `MAX_BONES` 100 -> 56 (now a `#define` in the 4 skinned shaders): a skeleton with more joints logs a warning once,
  and joints past 56 do not move their vertices on that device.
GL, GL ES 3.2 and Vulkan are unchanged. Every stage of every engine shader then fits 256 vertex and 224 fragment
vectors, blocks included (water with OCEAN, the largest, is at 221).

Automated:
- `UniformBudgetTest`: both stages of every engine shader, every `#ifdef` combination; on GL ES 3.0 plain uniforms plus
  every block fit 256 / 224; on GL and GL ES 3.2 the default block fits and each block fits 16 KB.
- `SwiftShaderLinkGpuTest` (GPU lane, skipped without an Android SDK): links every engine shader variant on the
  emulator's SwiftShader library itself, offscreen; also checks that the desktop sizes still fail there.
- `GlesShowcaseParityGpuTest`: the bare GL ES 3.0 path matches a GL reference that keeps the same lights and shadow
  layers, exactly; without the limits the showcase Lights area differs (the limit is in effect).
- `GlslToGlesTest`, `GlesEs30Test`, `LightingTest` (nearest-light selection), `SkinningUboTest` (joint warning).

### Android

1. Rerun android-smoke (`ShowcasePlayerTest`, `ExportedApkTest`) on the emulator. logcat has no "active uniforms
   exceed" line; the showcase renders, with sun shadows.
2. Fly to the Lights area: on the emulator up to 12 lights light the scene (the nearest), not all of them.

Not run by the agent: android-smoke (the emulator); `SwiftShaderLinkGpuTest` ran here against the SDK's library.
