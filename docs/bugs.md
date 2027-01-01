# Bugs

Owner prefix = domain agent that should fix. Found by QA-01.

Method note: the QA agent runs headless from WSL, so the editor and sample game
were NOT launched. Findings come from `compileKotlin`/`compileTestKotlin` and a
scan of `TODO`/`FIXME` markers in `src/main`. Runtime repro steps are marked
"to verify" and need a manual run on a Windows desktop.

## Confirmed

### BUG-001 — Test source set does not compile (P0, owner: QA) — RESOLVED by QA-07 (compiles; see QA-07 below)
- Repro: `cmd.exe /c gradlew.bat test` -> `:compileTestKotlin` FAILED (~400 errors); `compileKotlin` passes.
- Cause: tests drifted from production APIs (renamed/removed members, changed constructors).
  Errors per file (count): `PointLightComponentsTest` 57, `GridLinesTest` 52, `DirectionalLightSystemTest` 35,
  `ProjectActionHandlerTest` 33, `PhysicsComponentTest` 28, `EnvironmentActionHandlerTest` 20,
  `AudioSystemTest` 18, `SceneActionHandlerTest` 15, `RenderPipelineTest` 12 (`createProjectionMatrix`, `projectionSize` missing),
  `ViewportActionHandlerDuplicateFlowTest` 12, `PlayerStateManagerTest` 12, `InputSystemTest` 12,
  `EditorMenuBarLifecycleTest` 10, `PlayerControllerTest` 8 (`scene.camera`, `gameObjects`), `SceneActionHandlerTargetingTest` 7,
  `PrefabsGeneratorTest` 6, `EditorInputHandlerEventRoutingTest` 6, `RagdollSystemTest` 6, `FrictionPropagationTest` 6,
  `OpenSceneFileCommandTest` 5, `SyncCommandSemanticsTest` 5, `TransformTest` 5, `GamepadOverlayLifecycleTest` 4,
  `ActionSearchProviderDuplicateFlowTest` 3, `GameObjectManagerTest` 3, `PhysicsCalibrationTest` 2, `CameraTest` 2
  (`applyPreset`, `lerpToPreset`), `CapsuleCollider3DTest` 1 (`val` reassigned), `StringManagerTest` 1 (constructor takes `(logger, currentLocale)`).
- Impact: no test (including architecture guards) can run; CI (QA-06) and coverage (QA-02) are blocked.
- Plan: QA fixes in tests only; any case where the test is right and production regressed gets reported separately.

### BUG-044 — A push or fetch can leave a repository's pack files locked (P2, owner: EDT) — RESOLVED by QA-85
- Found by CI (PR #282): `JGitRemoteTest` could not delete `remote.git`'s three `.pack` files, "used by another process".
- Cause: JGit 7.1 ends each push (in the remote, for a `file:` remote) and each fetch (in the local repository) with an
  automatic gc on a background thread. Its rescan replaces the pack list; when that lands inside `PackDirectory.close()`, which
  tries its compare-and-set once, close skips every pack and their files stay open in JGit's window cache.
- Repro: open a repository with 3 packs, read each, change the pack folder's date, `autoGC`, then close after a random
  0-1.5 ms: 3 leaks in 20000 cycles, all 3 packs locked; 0 in 20000 with the gc on the calling thread.
- Fix: `JGitAutoGc` (in `JGitVcsService.kt`) runs the automatic gc on the calling thread, so it ends before the close.

### BUG-048 — Every script's source is read again twice a second on the frame thread (P2, owner: SCR) — FIXED (SCR-90; found in QA-96)
- Repro: play the Feature Showcase (29 entities with a script) and time `ScriptRuntime.checkForChanges`: about 45 ms every 0.5 s on Windows, 1.5 ms a frame on average. With 14 scripts (2026-12-22) it was about 21 ms.
- Cause: the hot reload reads the whole file of every running script, one read for each entity, to compare its hash. `ScriptingSystem` sets no way to turn it off, so exported games and the Android player also read each source from the pack, where it cannot change (cost there not measured).
- Fix: an exported game (desktop, server, Android) never checks. The editor compares date and size once for each path on the script compile thread and reads a source only when they changed (`ScriptSourceWatch`, `ScriptSourceCheckTest`).
- Time of one check in the Feature Showcase (29 entities, 23 scripts; Windows, one JVM, 30 rounds in turn, other builds running): before 68 ms on the frame thread (median, 42 to 129); after 0.1 ms on the frame thread, plus about 1.2 ms on the compile thread.
- Figures: `docs/testing/QA-96.md`.

### BUG-046 — The Tests window runs scenarios without the project's `Code/` (P1, owner: CLI, SCR reviews) — FIXED (CLI-95; found in EDT-378)
- Repro: a fresh Feature Showcase, **View > Windows > Tests**, run `swim-take-control` or `weapons-take-control`: FAIL, the character never moves. `skate test` passes both on the same project.
- Cause: only headless sessions set `EditorSession.moduleHost` (`attachCodeModule`); the editor's host lives in `CodeModuleController`, so `QueryOps.sceneRun` plays with `module = null`. A trace of the UI input shows the same key presses in both runs, but a click on a legend header folds nothing in the editor: `ShowcaseGame.install` never subscribed. `requireLoaded` does not see code errors either.
- Impact: any project with game code can get a wrong PASS or FAIL in this window.
- Setting `moduleHost` on the editor's session is not enough: scenarios run on their own thread, `startPlay` stops a Play that runs in the editor (and the reverse), and a reload of `Code/` would install systems on an engine in the middle of an update.
- Fix: the window runs its scenarios in a process of their own (`ScenarioProcess`, `ScenarioWorker`), on a headless session as `skate test` does.

### BUG-047 — Render graph: most resources have the same blue (P3, owner: EDT) — FIXED (EDT-390; found in EDT-376)
- Repro: open the Render Graph on the Feature Showcase: Shadow Map, Local Shadow Maps, Cloud Shadow Map, Cloud Layer, Scene Colour and Scene Depth are all the same blue, so crossing lines cannot be told apart.
- Cause: `resourceColorIndex` takes the hash of the id modulo 5 colours.
- Fix: `ResourceColors` gives each of the 9 resources its own colour, one set for dark and one for light backgrounds (`ResourceColorsTest`).

### BUG-045 — Opening a scene searches the whole project once per missing asset (P2, owner: AST) — FIXED (AST-127, 84926067d; found in QA-92)
- Repro: open a scene whose saved GUIDs no file in the project has (assets deleted, or `.meta` files not in version control). Decoding the Feature Showcase scene of one project while another project was open took 60.7 s on the dev PC and 4.7 to 21.7 s in CI; with its own project open it takes 0.07 to 0.09 s.
- Cause: `ReferenceResolver.resolve` rebuilds its index for every GUID it has not seen missing before, and `index` reads every sidecar of the project. JFR: 1028 of 1029 samples of the decode are in `ReferenceResolver.index`, 878 in `FileInputStream.open`. The time grows with missing GUIDs times project files. `retryMisses` already searches once for all of them.
- Fix: one search per scene or prefab decode for all its unknown GUIDs (`ReferenceResolver.find`, `ReferenceSearchTest`).

### BUG-019 — Showcase slider joint never moves: slider limits run the other way in Bullet (P1, owner: PHY)
- Found by QA-13 (`FeatureShowcaseSmokeTest.Showcase_Joints_SliderBlockDropsToItsLowerLimit`).
- Repro: new project, open `FeatureShowcase`, press Play. `[Joints] SliderBlock` (y=3.5, axis +Y, `limitMin=-2`, `limitMax=0`) should drop 2 m and stop. It stays at y≈3.49.
- Cause: `SliderConstraint3D` documents the limits as travel of body A along `axisA`. `BulletPhysics3D` passes them straight to `SliderJoint.setLower/UpperLinLimit`, and Bullet measures the position as B relative to A. When the block falls, that value is positive, so the upper limit 0 pins it. With the limits flipped to `[0, 2]`, the block drops 2 m and stops (checked by hand, then reverted).
- Fix (PHY): negate and swap the limits in the Bullet mapping (or the frames) so `[min, max]` means body displacement along the axis, plus a backend unit test. Don't change the showcase values.

### BUG-020 — New projects reference a bundled `metal.png` that does not exist (P2, owner: AST)
- Found by QA-14 (`ProjectLifecycleEndToEndTest`; the path is in its `KNOWN_ISSUES` list until this is fixed).
- Repro: create a new project and open `MainScene` or `FeatureShowcase`. Every rail (`MaterialType.METAL`, also the material fallback) asks for `Assets/EngineDefaults/Textures/metal.png`. The console shows `ERROR Failed to load texture : …metal.png … Loading default texture.` and the rails get the default texture.
- Cause: `Assets.Bundled.METAL` maps to `assets/textures/metal.png`, which has never been in the repo (`git log --all -- assets/textures/metal.png` is empty). `EngineAssetCopier` silently skips missing sources.
- Fix (AST): add the texture, or point METAL at an existing one. Make the copier (or a unit test over `Assets.Bundled.bundledAssets`) fail on a missing source. Then remove the entry from `KNOWN_ISSUES`.

### BUG-021 — Exported game: animated characters lose their clips and controller (P1, owner: ANI)
- Found by QA-14 (`ProjectLifecycleEndToEndTest.Lifecycle_8_ExportedSkaterKeepsItsClipsAndControllerWithoutErrors`).
- Repro: new project, export (Pack only or Windows), run the game. The skater does not animate, and the log shows `Controller 'configs/skater.controller.json': State 'idle' uses unknown motion 'idle_0'` (and so on for every state).
- Cause: `ProjectManager.openProject` (pack path) fills `Animator.animations` from the pack, then `SceneManager.openScene` → `resolveSceneReferences` → `Animator.resolveAnimationsFromPaths`. That function clears the list and reloads only paths where `File(path).exists()`. Pack paths are project-relative and are not on disk next to the game, so every clip is dropped and the controller finds no motions.
- Fix (ANI, with AST): resolve clips through `AssetsManager.paths` (pack or disk), e.g. `loadAnimationSync`/`resolveAnimation` by `paths`, instead of `File(path).exists()`. Alternatively, don't re-resolve clips that `openProject` already resolved. Add a unit test.

### BUG-022 — JOLT-parameterized physics tests fail intermittently (P2, owner: PHY) — FIXED by PHY-42
- Found during EDT-53 (2026-11-10), on `agents/qa` synced with master (round 30).
- Repro: `cmd.exe /c gradlew.bat test` on the first run after test sources recompiled. Every `[2] JOLT` case of `PhysicsSystemRagdollTest`, `FrictionPropagationTest`, `JointConstraintsTest`, `PhysicsCalibrationTest`, `PhysicsDebugDrawTest` and `PhysicsFeaturesTest` failed. The same command run again right after passed with 0 failures. The `[1]` (Bullet) cases never failed.
- Cause (PHY-42): Windows **Smart App Control** blocks the unsigned `joltjni.dll` while its cloud reputation check has not answered: `UnsatisfiedLinkError: ...joltjni.dll: An Application Control policy has blocked this file`. Evidence: the Code Integrity log (`wevtutil qe Microsoft-Windows-CodeIntegrity/Operational`, events 3077/3089 "Smart App Control Block", policy `{0283ac0f-...}`) records 22 blocks of `joltjni.dll` on 2026-11-28, and `ConcurrentNativeLoadTest` failed with `FAILED bullet=true jolt=false` at those times. `bulletjme.dll` (also unsigned, but with reputation) was never blocked, so only Jolt failed. The same file loads moments later, so a rerun passed. Every Jolt case failed together because the loader returned only "jolt-jni native library could not be loaded" (the OS message was dropped) and every later Jolt test in that fork tried the same load and failed the same way.
  - The original round-30 failure (2026-11-10) left no report, and the Code Integrity log has no blocks that day. At that time the loader still used snaploader's `CLEAN_EXTRACTION`, which deleted and rewrote the DLL in the shared natives folder for each JVM, so concurrent runs could break each other's load. PHY-21 (content-hashed folders, atomic install) fixed that the same day.
  - Not reproduced on demand: a full run after a forced test recompile (4547 tests, 91 JOLT cases) passed on current master, and 8 fresh copies loaded without a block.
- Fix (PHY-42):
  - `NativeLibraryLoader` retries a refused load (`UnsatisfiedLinkError`) after 0.1/0.25/0.5/1/1.5 s and keeps the real reason (`failureOf`). `JoltRuntime.failure` now carries that reason, so the next failure explains itself.
  - Jolt initialisation (`JoltBootstrap`) is idempotent and thread-safe. A retry resumes at the failed step and never calls `Jolt.newFactory()` twice; a second call returns false while the first factory exists, which made one early failure permanent for the JVM.
  - Across forks, the shared natives folder was already safe (PHY-21, `ConcurrentNativeLoadTest`).
- If it happens again: the failure message now contains the OS error. Keep the `TEST-*.xml` file and check the Code Integrity log for `joltjni`.

### BUG-023 — `NoiseFieldTest` failed once in a full run, passed on rerun (P1, owner: QA) — FIXED by QA-22
- Reported by skate-tooling (2026-11-17). No failure XML was kept, so the failing method is not known for sure.
- Repro attempt (QA-18): `cmd.exe /c gradlew.bat :cleanTest :test --tests "com.pafoid.skate.engine.procedural.NoiseFieldTest"` 20 times in a row: 20/20 pass. Not reproduced in isolation.
- Analysis: the value checks are deterministic. FastNoiseLite writes its fields only in setters, so sampling is read-only. Warp scratch is per thread. JVM 17 float math is always strict. The only check that depends on the environment is `sampling_AllocatesNothingOnceWarm`. It reads `ThreadMXBean.getThreadAllocatedBytes` over one 50-iteration window with a 4 KB limit. In a full suite the shared JVM, the JaCoCo agent and JIT deopts can add a one-off stray allocation to that window. Most likely cause.
- Fix: the test now takes the best of 3 measurement windows. A real per-sample allocation costs megabytes in every window, so it still fails reliably.
- If it happens again: keep `build/test-results/test/TEST-com.pafoid.skate.engine.procedural.NoiseFieldTest.xml` from the failing run and attach it here.
- Recurred on CI (QA-22): PR #75, run 46180063573 attempt 1, Windows runner; the parallel run of the same commit passed. The kept report says `allocated 81139200 bytes`: exactly 384 bytes per `sample` call, in the best of the 3 windows. So it was not a stray allocation, and best-of-N could not fix it.
- Root cause: the sampling code allocates nothing. Locally, the full suite and every JIT/GC setting tried (`-Xint`, `-XX:TieredStopAtLevel=1/2/3`, `-XX:-DoEscapeAnalysis`, `-XX:ActiveProcessorCount=2`, `-XX:+UseSerialGC`) measure 0 bytes in all 20 windows. The per-call cost came from the shared suite JVM (other tests, agents, JIT state), and could not be reproduced outside CI. The in-process counter was measuring the environment, not `NoiseField`.
- Fix: `sampling_AllocatesNothingOnceWarm` now runs `NoiseFieldAllocationProbe` in a fresh `-Xint` JVM (same pattern as `UiDrawListAllocationTest`). It measures ~34k 2D samples (warped and plain) and 100 warped 3D samples after one warm-up pass, with a limit of 1 KB. No JIT, no agents, no suite state: the result is deterministic, and escape analysis can no longer hide a real per-sample allocation. Mutation check: a `Vector2` allocated per sample makes it fail.
- Verified: 50/50 runs of `NoiseFieldTest`, plus a full `:test` run.

### BUG-024 — Asset Browser Prefabs tab walks the project's `Assets/` folder every frame (P2, owner: EDT) — FIXED by QA-24
- Found by QA-24 (profiling `AssetBrowserSelectGuardTest`, 55 s).
- Repro: open a project with many assets, show the Asset Browser's Prefabs tab: every frame, each prefab tile whose thumbnail is not ready (and the texture lookup of every tile) builds a new `EngineDefaultResolver`, whose override index walks the whole `Assets/` tree.
- Cause: `PrefabsTab.thumbnailTexId` called `PrefabThumbnailMaterial.texturePath(surface, projectRoot)`, which creates a resolver per call.
- Fix: it now resolves through the project's shared `AssetPaths.engineDefaults` (index cached, invalidated on folder change). Remaining per-frame cost: one file stat per tile (`EngineDefaultResolver.engineFile`).

### BUG-025 — Parallel test forks: imgui-java DLL extraction race (P1, owner: QA) — FIXED by QA-24
- Repro: `gradlew.bat test` with `maxParallelForks` > 1: an ImGui test fails with `UnsatisfiedLinkError: ...imgui-java64.dll: The process cannot access the file because it is being used by another process`.
- Cause: imgui-java extracts its DLL to one shared folder (`%TEMP%/imgui-java-natives/<version>`) in every JVM.
- Fix: `testImguiNatives` unpacks the DLL once into `build/natives/imgui`; every `Test` task sets `imgui.library.path` to it.

### BUG-026 — Three Vulkan GPU tests found no `FeatureShowcase` scene (P1, owner: QA) — FIXED by QA-25
- Repro: `set SKATE_RHI=vulkan&& set SKATE_VK_VALIDATION=0&& gradlew.bat :testGpu --tests com.pafoid.skate.engine.render.*`: `VulkanGeometryPassGpuTest`, `VulkanShadowParityGpuTest` and `VulkanOverlayParityGpuTest` fail with `NoSuchElementException` (stack lines past the end of the file: Kotlin inlines `first { }`; not stale classes).
- Cause: tests only. Since EDT-59/EDT-114 a new project opens only its template's scene (`MainScene` for the default Skate Game template); these tests still called `createProject` and looked for the showcase in it.
- Fix: they create their project with `createWithShowcase` (`templates/DefaultScenesFixture.kt`), as `BackendParityHarness` already did.

### BUG-027 — Showcase full-frame parity fails on the terrain hill (P1, owner: QA) — FIXED by QA-25
- Repro: same command; `FeatureShowcaseVulkanParityGpuTest` misses 99.9 % within 2 on `showcase-terrain`, and on every view that sees the hill (shadows, materials, items, particles).
- Cause: tests only, two of them. (1) `ProjectCreator` gives every new project a random seed (`RandomService.newSeed()`, by design), so the GL run and the Vulkan run each built a different hill (other rock scatter, another grass edge). (2) The showcase terrain streams on worker threads; three frames after switching scenes, one backend could still show the hill half built.
- Fix: `BackendParityHarness` reseeds the engine to a fixed seed after creating the project; the showcase views wait until terrain streaming settles, with zero-length frames so the water and other timed content stay in step.

### BUG-028 — Render GPU lane crashes the test JVM in the Intel driver under `glTexImage2D` (P1, owner: REN) — FIXED by QA-28
- Repro: `tools/herdr/build.sh gpu --tests "com.pafoid.skate.engine.render.*" --rerun`. The JVM dies with `EXCEPTION_ACCESS_VIOLATION` at `igxe3icd64.dll+0x1f310`, no test reported, `hs_err_pid*.log` in the worktree root. Before the fix: 6 of 8 runs on `agents/render` (929ec7cd2) and 1 of 3 on master d36120c86 (job 20261208-025517-qa-4d6a). Not a driver-only bug, and not tied to `ShowcaseTerrainGpuTest`: the hs_err of that master crash is in `SurfaceDebugViewGpuTest`. It hits whichever test's engine first draws runtime UI: `UiRenderSystem` → `SdfFont.create` → `SdfFont.upload` → `GlTexture.upload` → `glTexImage2D`.
- Cause: a use-after-free of the pixel memory. `SdfFont.upload` puts the 1024×1140 atlas (4.6 MB) in a `BufferUtils.createByteBuffer` buffer, which the GC frees through its Cleaner, and does not touch it after `rhi.upload(0, 0, buffer)`. LWJGL passes only the address to `nglTexImage2D`, so once the call is in native code, no frame holds the buffer: JIT-compiled frames (here C2 `SdfFont.upload`, C1 `GlTexture.upload`) drop dead references. The hs_err shows the driver's copy loop faulting on its very first read of the source address (`movdqu [rdx]`, length `0x474000` = 1024×1140×4), with two G1 collections 0.25 s before the crash while the main thread was in the driver. A long lane has the heap churn that makes a GC in that window likely; one test alone rarely does.
- Fix (in the GL backend, so every caller is covered: SdfFont, EnvironmentProbe, NoiseGenerator, ...): `GlTexture.upload`/`uploadRegion`, `GlBuffer.update(FloatBuffer|ByteBuffer)` and `OpenGlDevice.readPixels` call `Reference.reachabilityFence` on the buffer after the GL call. Guard: `architecture/GlBufferReachabilityGuardTest` fails on any GL-backend function that passes a buffer parameter to a `gl*` call without that fence. After the fix: render GPU lane passed 3 runs in a row (jobs 20261208-030442-qa-bbdd, -031202-qa-203e, -031627-qa-e26f).
- Not covered: the Vulkan backend copies caller buffers into staging memory with `memCopy`, a similar native read; it never crashed here, but REN may want the same fence in `VkResources` uploads.

### BUG-029 — `JoltLifecycleTest` native memory check fails at random in package runs (P2, owner: QA) — FIXED by QA-29
- Repro: `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.physics3d.*"`. `JoltLifecycle_FiftyWorlds_FreeEverythingTheyOwn` failed 5 times on 2026-12-08 with "native (non-JVM) memory floor grew by 128-370 MB" (e.g. job 20261208-061559-physics-8fa5) and passed when rerun alone. A first fix (floor and peak must both rise) still failed its own leak test under herd load (job 20261208-063707-qa-b38c: samples 835-1802 MB, a 32 MB-per-world leak seen as 52 MB).
- Cause: the test, not a leak. It sampled process committed memory minus the JVM's committed heap and non-heap inside the test fork. Heap, direct buffers and threads read flat, but process memory fell from a ceiling by ~130 MB per world and jumped back: the fork's G1 heap (and its native bookkeeping) giving memory to the OS later than the MXBean reports. How much depends on what the fork ran before and on load, so it swamped a 480 MB leak.
- Fix: the worlds run in a JVM of their own (`JoltLifecycleProbe`, started by the test) with a fixed heap (`-Xms256m -Xmx256m`, serial GC). There the samples are flat (68-76 MB over 50 worlds) and a 32 MB-per-world leak rises by exactly 32 MB per world (90 to 1021 MB). The check (both the lowest and the highest sample must rise) is kept. Tests: `JoltLifecycle_NativeLeakPerWorld_IsDetected` (real native leak through the probe), `NativeGrowth_AllocatorDrainsOnlyInTheEarlyWindow_IsNotALeak` (replay of the recorded false failure plus a leaking copy).
- Not usable: `Jolt.countNews()`/`countDeletes()` return 0 in the ReleaseSp natives we ship (0 news over 50 worlds); a counting allocator needs `Jolt.registerCustomAllocator` at Jolt start-up (PHY's bootstrap) with a Java upcall per allocation.

### BUG-030 — Test JVM dies with 0xC0000409 (native fast-fail), no hs_err (P3, owner: PHY to confirm) — OPEN, capture in CI (QA-34)
- Repro: not reproducible on demand. Seen twice: CI run 48243645465 attempt 1 (round 58, `Gradle Test Executor 18` exit -1073740791, rerun passed) and herd builder job `20261208-113521-gameplay-59ce` (QA-30, 4 reruns passed).
- Where: in the CI crash the dead fork was running `FeatureShowcaseDrivingTest` (deleted by QA-69; its checks are now the `vehicle-*` scenarios), inside the window where `ShowcaseVehicle.kts` compiles on a background thread while the test thread steps Bullet (vehicle, 6-DoF joint). Method and evidence: `docs/design/QA-34.md`.
- Cause: not named. `0xC0000409` is a `__fastfail` (abort, std::terminate, /GS), which skips the JVM's crash handler, so there is never an hs_err file. Candidates (unmeasured): Bullet on the test thread, Jolt's GC cleaner freeing an earlier test's objects, native out-of-memory.
- Capture: CI keeps a WER minidump of every crashing `java.exe` and any hs_err file in each test shard's `reports-shard-<n>` artifact (`crash-dumps/`). Next occurrence: `!analyze -v` on the dump names the module; route to its owner.

### BUG-031 — Parallel test forks: LWJGL native DLL extraction race (P2, owner: QA) — OPEN
- Repro: CI measurement run 48852545798 (QA-38), shard 3 with 3 test forks: `SkaterInspectorPlaybackTest` and `EditorResponsivenessTimingTest` failed with `UnsatisfiedLinkError: Failed to load library: ...\Temp\lwjgl_runneradmin\3.3.6+1\x64\draco.dll (error code = 193)` (a half-written DLL), then `NoClassDefFoundError: Could not initialize class org.lwjgl.assimp.Assimp` for the rest of that fork. Not seen with 2 forks (CI runs 48843959645, 48849727047).
- Cause: every test JVM of a user extracts LWJGL's natives to the same `%TEMP%\lwjgl_<user>\<version>` folder; forks starting together write the same file. The herd's builder (several worktrees, 2 forks each) shares that folder too. Same shape as BUG-025 (imgui).
- Fix (proposed): like BUG-025, unpack the `lwjgl-*-natives-windows` jars once per build into `build/natives/lwjgl` and put that folder on the test classpath in place of the jars, so `Library.loadSystem` loads them as regular files and never extracts.

### BUG-032 — The CLI cannot create or open a project on Linux or macOS: no LWJGL natives for the host (P1, owner: TLG) — OPEN (QA-47)
- Repro: CI `android-smoke.yml` run 49288237365 (ubuntu): `:android:showcasePack` runs `skate sample feature-showcase` and fails with `skate: project.create: Failed to locate library: liblwjgl.so` (`[LWJGL] Platform/architecture mismatch … Platform available on classpath: windows/x64`). Reproduced from WSL with Linux JDK 17 and the CLI's runtime classpath (master `988db56a7`).
- Cause: `project.create` opens the new project, and opening its scenes loads their models: `ProjectManager.loadDefaultScenes` → `SceneManager.openScenes` → `resolveSceneReferences` → `RenderComponent.resolveModelFromPath` → `AssetsManager.loadModel` → `AssimpLoader.importFile` → `org.lwjgl.assimp.Assimp.<clinit>` → `org.lwjgl.system.Library.<clinit>`. This is real work: `pack` also imports models through Assimp. It needs no window or GL, but it does need LWJGL's native core. The root project and `engine-desktop` add only `natives-windows` artifacts (`build.gradle.kts`, `val lwjglNatives = "natives-windows"`), so `:tools:cli`'s runtime classpath has only Windows natives.
- Measured: adding `lwjgl` and `lwjgl-assimp` `3.3.6:natives-linux` to the CLI classpath makes `skate sample feature-showcase` and `skate pack` pass on Linux. Bullet, Jolt and imgui Linux natives are not needed for either step.
- Fix (proposed, TLG): give `:tools:cli`'s runtime classpath the LWJGL natives of the host OS when it is not Windows (`tools/cli/build.gradle.kts`: `runtimeOnly("org.lwjgl:<module>:$lwjgl:natives-linux")` for the same module list as the root, chosen by `OperatingSystem.current()`; macOS gets `natives-macos`/`natives-macos-arm64`). `:android`'s `skateCli` configuration resolves that runtime classpath, so `showcasePack` picks it up with no change to the workflow. Leave the root and game jars alone: the per-platform game jars (`gameLibsJar*`) assume Windows natives on the root runtime classpath. Verify with `gh workflow run android-smoke.yml`.

### BUG-033 — Exported games never show the splash screen: `SplashRenderer` is built but never drawn (P2, owner: TLG, REN reviews) — OPEN (QA-50)
- Found by QA-50: ProGuard `-printusage` reports `SplashRenderer.render` unreachable from every entry point; `RenderResources.splash` is never read.
- Repro (headless reading, not run): set Project Settings > Game > Splash to an image and `splashSeconds` > 0, export the game, launch it. The editor and `AssetsPacker.exportArt` pack the image and the seconds (`ExportArt`), but nothing in `engine-desktop/.../launcher` (`GameMain`, `GameStartup`, `GameView`) or `android/` reads them or calls `SplashRenderer.render`, so the game opens on its first scene with no splash.
- Cause: AST-15 §5 planned "`GameMain` draws `splashPath` … for `splashSeconds` with `SplashRenderer`" (owner `GameMain`: TLG/GPL, REN reviews); that step was never wired. `RenderResourcesFactory` still builds the renderer (and a quad) at startup.
- Fix: wire the splash in the game launcher as AST-15 §5 describes, or drop the splash settings and `SplashRenderer` together. Cleanup report: docs/audit/cleanup-report.md (REN).

### BUG-034 — `skate op --dry-run`, `skate batch --dry-run` and a failed batch all save their edits (P1, owner: CLI) — FIXED (CLI-24, a80ec6df2)
- Found by QA-53 (AI kit eval): all 7 fresh-agent runs duplicated their level or HUD this way; the kit tells agents to try every batch with `--dry-run` first (skate-operations SKILL "`--dry-run` runs it and saves nothing", skate-scenes "nothing is saved", skate-level-designer step 3).
- Repro (install v0.46.0.1.19): `skate create probe`, then in it `echo '{"op":"entity.create","args":{"scene":"MainScene","name":"DryProbe"}}' > dry.jsonl; skate batch . dry.jsonl --dry-run; grep -c DryProbe Scenes/MainScene.scene` prints 1 (expected 0). Same with `skate op entity.create . --scene MainScene --name DryProbe2 --dry-run`.
- Cause: `OperationRunner.withSession` skips `session.save()` on dry runs and failures, but its `finally` calls `EditorSession.close()` → `ProjectManager.closeProject()`, which saves every dirty open scene (`ProjectManager.kt` `closeProject`, the `scene.isDirty` loop).
- Fix: a headless session's close discards (no save on close); keep the editor's save-on-close. Test: dry run and failing batch leave the scene file byte-identical.

### BUG-035 — Every CLI/MCP save writes all open scenes, so two sessions on different scenes overwrite each other (P1, owner: CLI) — FIXED (CLI-25)
- Found by QA-53: in the delegated menu run, the level designer (scene `Level`) and the UI designer (scene `MainMenu`) ran batches at the same time; the level designer reported that "every batch saves all loaded scenes".
- Cause (read, not run): `EditorSession.save()` runs `SaveSceneCommand` for every scene in `scenes`, changed or not. A session loads every project scene, so a batch that edits `Level` also rewrites `MainMenu` from its load-time copy, dropping the other session's edits made meanwhile.
- Fix: save only scenes this session changed (dirty), and the project file only when it changed. Test: two sessions, one edits each scene, both edits survive.
- Fixed (CLI-25): `EditorSession` keeps each scene's and the project's encoded text as it last read or wrote it; `save()` writes a scene only when it is dirty, new or encodes differently, and the project file only when it is dirty or changed. `SessionSaveTest`.

### BUG-036 — `scene.create` and `scene.rename` never add the scene to the project's scene list (P1, owner: CLI) — OPEN (QA-53)
- Found by QA-53: 4 of 6 runs needed a second scene (menu, test scene); two hand-edited `scenesPath` in the `.skateproject` against AGENTS.md rule 1 because no operation adds a scene.
- Repro: `skate op scene.create . --name Second` writes `Scenes/Second.scene` and prints `saved …probe.skateproject`, but `scenesPath` still lists only `MainScene`; the next session cannot open it: `skate op scene.delete . --scene Second` → `Scene 'Second' not found (open: MainScene)`, and the file stays. `skate validate .` reports the project valid with the orphan file present.
- Fix: `scene.create`, `scene.rename`, `scene.saveAs` and `scene.delete` keep `scenesPath` in step (or add `project.addScene`/`project.removeScene`); `project.validate` warns about scene files missing from the list.

### BUG-037 — Headless `scene.run`: a script's `ctx.scene.restart()` does nothing (P2, owner: CLI) — FIXED (CLI-27)
- Found by QA-53: the marble and racer briefs both need "restart"; both agents could only check it with `project.play` in a window.
- Cause (read): `ScriptingSystem`'s switcher returns `services.restart ?: false`; `Engine` builds it from `pauseActions.restart`, which only the editor (`EditorPauseActions`) and the game (`GameMain`) set. The headless play engine of `scene.run` leaves it unset, so `restart()` returns false and the run goes on.
- Fix: `scene.run` sets a restart that reloads the scene copy (and log it), or `restart()` logs a warning where it cannot restart.

### BUG-038 — `project.play` warns that the input timeline names undefined actions when they are defined (P2, owner: CLI, INP reviews) — FIXED (CLI-28)
- Found by QA-53 in 3 runs: `game: The input timeline names actions this game does not define: game.restart` (also `car.throttle`, `game.menu`), while the same run obeys those actions and its result has `"unknownActions": []`.
- Cause (hypothesis): `GameAutomation.frame` plays the timeline on the first frame, before the project's input actions are registered.
- Fix: play the timeline after the project's actions load, or resolve names when each event fires.

### BUG-039 — Exported game: `ctx.scene.load("<scene>")` fails for any scene but the start scene (P1, owner: SCR, verify) — OPEN (QA-53)
- Found by QA-53 (both menu runs): a menu scene that loads `Level` works in `scene.run` but not in the played export (`project.play`); the log shows only the start scene loaded. One agent rebuilt the menu as an overlay inside the level scene, the other loaded the packed scene from a `Code/` module on engine internals. `scene.run` opens every project scene, so headless checks pass on a menu that does nothing in the game.
- Cause (read): the script switcher's `request` looks the name up in `sceneManager.openScenes` only (`ScriptingSystem.kt`, `switcher.request`); the exported game opens only its start scene although the pack holds every scene.
- Fix: load the scene from the pack when it is not open. Test with a two-scene export.

### BUG-040 — `VehicleComponent.maxPitchRollAngle` has no effect on Bullet (P2, owner: PHY) — OPEN (QA-53)
- Found by QA-53 (racer, solo): setting it did not stop a rollover. Only `JoltVehicle` reads the field (`settings.setMaxPitchRollAngle`); the Bullet vehicle ignores it.
- Fix: implement it for Bullet or document it as Jolt-only in the component's description (the kit's skate-physics reference is generated from it).

### BUG-041 — Kotlin incremental compilation leaves stale callers of a changed engine constructor; the build cache spreads them (P1, owner: QA/TLG) — tools/* FIXED by QA-72
- Found by the 60b-49 integration (skate-tooling jobs `20261217-172319-tooling-542e`, `20261217-173936-tooling-9216`): 16 `tools:cli` tests fail with `NoSuchMethodError: ScriptServices.<init>(… 11 parameters …)` on the build host, also after the builder's clean retry; CI (a fresh build, no cache) passes.
- Cause (measured, docs/design/QA-72.md): the incremental state of `:tools:cli:compileTestKotlin` (the shrunk classpath snapshot) no longer listed `com.pafoid.skate.engine.scripting.runtime`, although `BigIslandSampleTest`, `ParkourSampleTest`, `RacingSampleTest` and `FallingBlocksTemplateTest` call `ScriptServices`. When SCR-40 added two constructor parameters, the incremental compile recompiled 12 other files and none of those four. Its output was stored in the build cache under the new key, so the clean retry restored the same stale classes (`FROM-CACHE`).
- Fix (QA-72): `tools:cli` and `tools:mcp` compile without incremental compilation, under new cache keys (`build.gradle.kts`).
- Still open: the root project and the engine modules keep incremental compilation (their full compiles are long). The same miss there would show as a `NoSuchMethodError` the builder's clean retry cannot clear, because `clean` restores the stale entry from the cache. Recovery: the retry should rerun the compile tasks without loading from the cache (NEEDS TLG, QA-72).

### BUG-042 — `ProcessGamePlayerTest` acknowledged-game case fails under full-suite load (P3, owner: CLI) — OPEN (QA-72)
- Found by QA-72's `build.sh full` (job `20261217-201243-qa-20cb`): `NoAcknowledgement_StopsAtTheShorterTime_AnAcknowledgedGameGetsTheFullTimeout` failed with a bare `expected: <true> but was: <false>`, so `assertTrue(acked.timedOut)` or `assertTrue(ack.isFile)` (no message). The class passed alone right after (6/6, `--rerun`).
- Likely cause (hypothesis): under load, the child game does not write its acknowledgement file before the player's no-acknowledgement deadline, so it is stopped early. Check the wall times the other assertions print, and give both assertions messages.

Known GPU-tier setup (not a bug): `VulkanPresentGpuTest` needs the Khronos validation layer by default and says so; without the SDK, run with `SKATE_VK_VALIDATION=0` (docs/testing/VK-01.md). With that, the render GPU tier on Vulkan has no known failures (QA-25, 37 tests).

### BUG-043 — GL ES parity fails when the "Compressed" colour chart is in frame (P2, owner: REN) — FIXED (REN-140)
- Repro: on f6fc048f1, `GlesShowcaseParityGpuTest` fails `showcase-weapons` (mean 0.005, max 66) on both the GL ES 3.2 and 3.0 paths.
- Cause: GL ES is right. Of the 1103 differing pixels, 1084 are the Materials area's third chart cube, behind the weapons lane. Desktop GL stores that texture as BC3 (lossy), GL ES as RGBA8. The test tolerated this only in a hand-written list of views, which `showcase-weapons` was not in. The SMP-46 to SMP-49 re-layout later moved the cube out of that frame, which hid the failure.
- Second defect behind it: with `RhiCaps.blockCompression` off, `GlFormats` asked for the generic `GL_COMPRESSED_*` formats, so the driver compressed the texture anyway. The contract is "otherwise uncompressed", as on Vulkan and GL ES.
- Fix: `GlFormats` maps the COMPRESSED formats to RGBA8 and SRGB8_ALPHA8. The parity reference is created with `allowBlockCompression = false`, and every view must match exactly; the list of tolerated views is gone.
- Checked: all 33 views read `max 0` on both paths on master 4ead33d43 plus the fix. On the old layout (f6fc048f1 plus the fix) the cube matches, and a separate difference stays: 19 pixels of `showcase-weapons` off by 1 or 2 levels at the edge of a local light, and `showcase-ui-overview` off by 1. Its cause is not known (shader rounding is a guess), and no current view shows it. If a layout change brings it back, look there first.

## Suspected (from source markers, to verify at runtime)

| ID | Pri | Owner | File | Symptom / repro (to verify) |
|----|-----|-------|------|------------------------------|
| BUG-002 | P1 | EDT | `editor/gizmos/TranslateGizmo.kt:42` | Translate gizmo snapping broken (TODO "fix snapping"). Repro: enable snap, drag translate handle. |
| BUG-003 | P1 | EDT | `editor/search/providers/ActionSearchProvider.kt:297` | `createPrimitive()` marked "fix". Repro: search palette -> create primitive. |
| BUG-004 | P1 | EDT | `editor/ui/windows/SceneHierarchyWindow.kt:122` | Marked "TODO: fix" in hierarchy window. Repro: interact with hierarchy near that code path. |
| BUG-005 | P2 | EDT | `app/EditorScreen.kt:21` | Default window layout published instead of using `imgui.ini`; layout not restored on start. |
| BUG-006 | P2 | EDT | `editor/imgui/MImGui.kt:366` | Table helper marked "fix table". |
| BUG-007 | P2 | EDT | `editor/imgui/components/*` (DirectionalLight, PointLight, SpotLight, SpriteRenderer, Skeleton, RenderComponent) | Inspector edits mutate components directly (no Command), so no undo/redo; violates the UI mutation pipeline convention. |
| BUG-008 | P2 | ANI | `engine/assets/AssetsManager.kt:72` | Only the first animation of a file is loaded. Repro: import FBX/glTF with several clips. |
| BUG-009 | P2 | PHY | `engine/ecs/components/RagdollComponent.kt:9`, `physics3d/RagdollBuilder.kt` | Ragdoll builder flagged "check". Repro: enable ragdoll on a skeleton. |
| BUG-010 | P2 | EDT | `engine/core/WindowController.kt:126` | "check if still works" (window behavior path). |
| BUG-011 | P2 | GPL | `game/GameMain.kt:57` | Hard-coded `C:\workspace\skate_workspace\test\Builds` path; standalone game fails on other machines. Fixed: `GameBin` looks for `game.bin` via `-Dskate.bin`, next to the running jar, then in the working directory, and logs every path searched (AST-07, GPL-18). |
| BUG-012 | P2 | EDT | `editor/search/history/SearchHistory.kt:10` | `search_history.json` written to the CWD. |
| BUG-013 | P2 | EDT | `editor/ui/handlers/EditorInputHandler.kt:124` | Rename shortcut does not focus the name field in the property window. |

## QA-07 — test source set compiles; remaining state

`cmd.exe /c gradlew.bat test` is fully green as of QA-08 (no test-failure entries remain).

### Production bugs revealed
- BUG-015/016/017: fixed by QA-08 (ProjectSettingsWindow now publishes `ProjectEvent.SaveRequested`; TexturesTab publishes `ViewportAction.DropTexture`; `StringManager.setLocale` uses the originally loaded base path).
- BUG-018 (REN): `EnvironmentSystem.environmentComponent` is never assigned, so `applyPreset(...)` and `update(dt)` on the system are no-ops (only `reset()` works, via the scene lookup). Tests that covered system-level preset application were rewritten against `EnvironmentComponent`.

## QA-02 — coverage baseline (JaCoCo)

Run: `cmd.exe /c gradlew.bat test jacocoTestReport` (report is produced even when tests fail).
Output: `build/reports/jacoco/test/html/index.html`, `jacocoTestReport.xml`. Line coverage per package (57 packages; failing tests still count their executed lines).

Lowest-covered packages (line coverage, lines): 0% — `engine.render.renderer` (823), `editor.imgui.components` (403), `editor.gizmos` (399),
`engine.render.renderer.passes` (375), `editor.ui.windows.assetBrowser` (358), `engine.render.utils` (98), `engine.utils.testing` (78),
`editor.imgui.data` (69), `editor.search.history` (66), `app` (55), `engine.physics3d.constraints` (48), `game`, `game.camera`, `game.skateboard`.
Very low: `editor.ui.windows` 0.7% (2610 lines), `engine.render` 1.4% (436), `editor.ui.windows.viewport` 1.9%, `editor.imgui` 2.1% (965),
`engine.render.data` 4.9%, `editor.ui.menus` 8.2%, `engine.assets.data` 9.5%, `editor.systems` 10.6%, `engine.assets.loaders` 11.7%, `editor.commands.objects` 12.7%.
Testable (non-GL) priorities for QA-03: `editor.systems`, `editor.commands.*`, `engine.assets.loaders`/`data`, `engine.input`, `engine.core`, `engine.ecs`.
Rendering/ImGui packages need GL/ImGui contexts and are low priority for unit tests.
