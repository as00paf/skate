# TLG-49: Vulkan GPU jobs run without validation when the validation layer is missing

`tools/herdr/build.sh gpu --rhi vulkan` used to fail `VulkanPresentGpuTest` on hosts without the Khronos validation
layer (no LunarG SDK): the test asks for validation unless `SKATE_VK_VALIDATION=0`. When a Vulkan job starts, the
builder now checks the build host:

- The layer counts as installed when its manifest (`VkLayer_khronos_validation.json`) is registered under
  `HKLM\SOFTWARE\Khronos\Vulkan\ExplicitLayers` or `HKCU\...`, or when `VK_ADD_LAYER_PATH` / `VK_LAYER_PATH` is set.
- Without it, the job also gets `SKATE_VK_VALIDATION=0`. The variable reaches Windows Gradle through `WSLENV`.
- With it, nothing is added, so validation stays on and any validation error still fails the tests.
- OpenGL jobs and jobs with no `--rhi` are unchanged. `SKATE_BUILDER_VK_LAYER=1|0` in the builder's environment
  overrides the check.

The change takes effect once the builder is restarted from a checkout that has it (`builder.sh serve`).

## Steps

1. Restart the builder (skate-lead).
2. `tools/herdr/build.sh gpu --rhi vulkan --tests "com.pafoid.skate.engine.render.rhi.vulkan.VulkanPresentGpuTest"`.
   - Expected on this machine (no LunarG SDK): the job passes. The result's `test environment` line reads
     `SKATE_RHI=vulkan SKATE_VK_VALIDATION=0`. The builder pane logs `no Khronos validation layer on this host`.
3. `tools/herdr/build.sh gpu --tests "com.pafoid.skate.engine.render.rhi.*"` (no `--rhi`).
   - Expected: no `test environment` line; nothing changes for OpenGL.
4. Optional, after installing the LunarG SDK: repeat step 2 and add `--rerun`.
   - Expected: the line reads only `SKATE_RHI=vulkan`. Validation runs, and the test needs zero validation errors.

## Automated

`tools/herdr/builder.test.sh` (offline, fake Gradle): a Vulkan job without the layer gets `SKATE_VK_VALIDATION=0` in
its Gradle environment, its `WSLENV` and its result. A job with the layer, a GL job and a plain job get nothing. An
explicit value is kept. The detection reads the registry keys and the layer path variables, and the override wins.
