# QA-32: review of the VK-07 changes outside render/rhi/vulkan

Reviewed: `09b2a1843` on agents/vulkan (merged into agents/qa for the review). Scope: the `build.gradle.kts` change to
`:testGpu`, and the test changes in `ProjectLifecycleEndToEndTest` (step 10) and `GameVulkanStartGpuTest`.

**Verdict: no change needed.** Nothing to fix through the owners; two nits below, both optional.

## 1. `:testGpu` passes `-Dskate.vk.validation` (default `true`)

```kotlin
systemProperty("skate.vk.validation", System.getenv("SKATE_VK_VALIDATION") ?: "true")
```

- **Off switch:** `VkCore.validationRequested` reads the property before the environment and takes `0`/`false` as
  off. So the `SKATE_VK_VALIDATION=0` that the build queue adds on a host without the layer (TLG-49,
  `builder.vk_validation_env`) reaches the test JVM as `-Dskate.vk.validation=0` and turns validation off. A new unit
  test, `VkValidationRequestTest`, pins this precedence.
- **Host without the layer, plain Gradle, `SKATE_RHI=vulkan`, variable unset:** `VkCore.create` logs
  `Vulkan validation requested but VK_LAYER_KHRONOS_validation is not installed` and creates the device without the
  layer. Only `VulkanPresentGpuTest` asserts the layer is active, and its failure message names the fix
  (`set SKATE_VK_VALIDATION=0`). It behaved the same before VK-07: its own default was already `"1"`. **No
  regression.**
- **Host without the layer, default OpenGL run:** the Vulkan tests are skipped by `assumeTrue(RhiBackend.selected() ==
  VULKAN)`, and no GL code reads the property. `testGpu` runs as before.
- **CI:** `CI=true` disables every `@GpuTest`, so `testGpu` still runs and skips them. Checked with
  `build.sh gpu --ci` (job `20261208-232210-qa-7f77`: 7 skipped, 0 failures).
- **Gradle:** the variable is read at configuration time. Configuration cache is off; if it is turned on, Gradle
  records environment reads as cache inputs, so a changed value still reconfigures. The property is an input of the
  `Test` task, so switching the value is never reported up to date.

**Nit 1 (VK, optional):** on a host without the layer under plain Gradle, the other Vulkan tests' "no new validation
error" assertions pass without checking anything, and the only trace is the WARNING line in the log. This is the
intended degradation (the queue does the same with `=0`), but `docs/testing/VK-07.md` could say so in one line.

## 2. `ProjectLifecycleEndToEndTest` step 10 runs step 9 when `vkExportDir` is unset

- **Why it is needed:** `:test` excludes the `gpu` tag and `:testGpu` includes only it. Steps 1–9 run in `:test`, and
  step 10 runs alone in `:testGpu`, a different JVM, so `vkExportDir` is never set there. Without the fallback,
  step 10 threw `UninitializedPropertyAccessException`.
- **Step 9 does not depend on steps 1–8:** it creates its own project (`VK_PROJECT`, reference mode), and reads the
  settings that `@BeforeAll` loads (`settings.loadSettings()`) and the recent-projects list it just wrote. The test
  class is `PER_CLASS`, so the guard sees the field, and a run of both tasks in one JVM builds the export only once.
- **Assumptions come first:** the Vulkan and GLFW `assumeTrue`s run before step 9 is called, so on an OpenGL or CI
  run nothing extra is built.
- **Checked:** `build.sh gpu --rhi vulkan` over the three touched classes (job `20261208-231943-qa-e5e8`, layer
  active). Step 10 ran alone and passed in 16 s, the export built through step 9, and the game ran on `VulkanDevice`.
  Seven tests, no skips.

**Nit 2 (EDT/QA, optional):** a step-9 failure inside step 10 is reported under step 10's name. Step 9's own assertion
messages say what failed, so this is acceptable.

## 3. "No new validation error" assertions (step 10 and `GameVulkanStartGpuTest`)

- Both compare `VulkanDevice.validationErrors` before and after the run. The counter is global to the JVM, but
  `:testGpu` runs one fork (`maxParallelForks = 1`) and its tests one at a time, so the difference belongs to the test.
- The baseline is taken before the device is created, and the check runs after `device.close()`, so errors on
  creation and on teardown both count. The VK-07 fixes target exactly those (vkDestroyDevice with live children).
- Warnings are not counted here, the same as in the parity tests. VK-07 removed the performance warning anyway.
