# ECS-49: NativeMemory facade (TLG-12 §6, Android slice 3)

No visible change: on the desktop, `NativeMemory` calls the same LWJGL `memAlloc`/`memFree` as before.

## What it is

- `engine/platform/memory/NativeMemory`: `alloc`, `calloc`, `allocFloats`, `allocInts`, `allocShorts`, `free`.
  Runtime code uses it instead of LWJGL's `MemoryUtil` heap helpers, which Android does not have.
- The allocator is picked once, at first use, through `java.util.ServiceLoader`. The desktop registers
  `LwjglNativeAllocator` (`src/main/resources/META-INF/services/...NativeAllocator`). Without one, as on Android,
  `DirectBufferAllocator` uses `ByteBuffer.allocateDirect`, freed by the garbage collector.
- Because the desktop allocator is LWJGL's, a buffer from code not migrated yet can be freed with `NativeMemory.free`,
  and the other way round, so files can migrate one at a time.
- Example migration: `RenderComponent` frees the material data from the pack with `NativeMemory.free`.
- `NativeMemoryGuardTest` lists the 17 runtime files still calling `memAlloc*`/`memFree`, for REN, AST and AUD to
  migrate; new callers fail, migrated files must leave the list.
- Stack allocations (`MemoryStack`) and raw pointers (`NULL`, `memAddress`) stay: all of them feed LWJGL APIs (STB,
  Assimp, GLFW, OpenAL) that move behind the slice 4 seams.

## Automated checks

`tools/herdr/build.sh test --tests "com.pafoid.skate.engine.platform.memory.*" --tests "com.pafoid.skate.architecture.NativeMemoryGuardTest"`

## Manual check (optional)

Export the Feature Showcase and run it: models with materials from the pack (for example the textured props) look as
before.
