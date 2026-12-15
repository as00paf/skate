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
- `FragmentUniformBudgetTest`: every variant of the default shader (plain, WIND, INSTANCED, IMPOSTOR, SKINNED and
  combinations), plus terrain and water, counts at most 224 fragment uniform vectors as compiled for GL, GL ES 3.2 and
  GL ES 3.0 (worst-case packing: a vec4 per matrix column and per array element).
- `ShadowMatrixUboTest`: packing order, one upload for many programs, re-upload on change, block backed with shadows
  off.
- `ShadowMatrixBlockGpuTest`: the showcase shadow area on GL, GL ES 3.2 and bare GL ES 3.0; the shadow pass darkens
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
