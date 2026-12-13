# REN-86: review of AND-2's `rhi/glcommon` move and `UniformCache.relocate`

Reviewed on `agents/android` at `0719439d2`.

## Verdict

The move is sound. `BindingCache`, `GlStateCache`, `GpuTimerRing`/`GlTimer` and `UniformCache` moved to
`rhi/glcommon` with their LWJGL calls split out to `opengl/LwjglStateOps.kt` and `opengl/GlTimerQueries.kt`.
`glcommon` has no LWJGL import, and `RhiGlIsolationGuardTest.RhiInterfaces_AreGlFree` keeps it that way. The desktop
GL path is unchanged: every desktop render GPU test passes on that branch.

`relocate` is correct for its one caller (`GlesShaderParams.relink`): the program is bound before the replay, ints
and int arrays go through `uniform1i`/`uniform1iv`, 1 to 4 floats as vectors, and longer float arrays as matrices.
`setMatrix4` is the only array-of-floats setter, so that mapping holds.

## Findings (all on `agents/android`, for AND)

1. **Red render GPU suite (test bug).** `GlesBackendGpuTest.ContextLoss_RebuildsBuffersTexturesShadersAndTargets_AndRendersTheSameFrame`
   fails whenever it runs after the other render GPU tests. It passes alone and within `rhi.gles.*`. The glyph texture
   is allocated with `upload(0, 0, null)` (undefined contents) and only a 3×2 region is written. `restore()` uploads
   the zero-filled CPU copy from `patchLevel0`, while the frame before the loss samples whatever memory the driver
   handed back. The expected byte changed between two runs (62, then -82); the restored one is always 15. Fix: upload
   defined bytes (`bytes(64) { 0 }`) before the region.
2. **`UniformCache` drops values set while a uniform has no location.** `changed` returns before recording when
   `location < 0`, so `relocate` has nothing to replay. On GLES, a name first used while the context is lost resolves
   against program 0 to -1, and a set-once value (a sampler unit) never reaches the rebuilt program. Fix: record the
   value first and still return false for location -1.
3. **`relocate` has no unit test** in `UniformCacheTest`; only the fake-GLES device test covers it. Add one for
   relocation, a replayed value, a uniform missing from the new program, and the case in finding 2.
4. **The GLES timer ignores `GL_GPU_DISJOINT_EXT`.** With `EXT_disjoint_timer_query`, results are undefined after a
   disjoint event (a GPU power-state change, which is common on phones). Read the flag in `collect` and drop that frame's
   results.
5. **Docs (rule 13).** `UniformCache`'s KDoc still names opengl's `GlShaderParams`, although `GlesShaderParams` uses it
   too. The moved files still carry design-note and task references: `docs/design/REN-12.md` in `UniformCache` and
   `GlStateCache`, `REN-22` in `GlTimer` and `GlTimerQueries`, and "formerly GLStateTracker" in `GlStateCache`.
6. **Nit.** `GlesTimer` repeats `GlTimer`'s begin/end/`latestNs`/close; `GlTimer` with a `lose` hook would serve
   both.
