id: REN-90
title: RHI: refuse block-compressed texture descs at createTexture on desktop GL and Vulkan
status: doing
priority: P2
assignee: skate-render
deps: 
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: (REN-89 F1, docs/design/AND-12-review.md) add a shared RhiCaps.requireBlocks(desc) check in rhi/ and call it first in createTexture on OpenGlDevice, VulkanDevice and GlesDevice (replacing GlesTexture's inline require). Also F2 (uploadBlocks default message prints null) and F3 (TextureDesc does not limit format when blocks is set).
- Done when: OpenGlDevice and VulkanDevice (mocked) refuse a blocks = ETC2_RGB8 desc at creation; F2/F3 fixed; RHI unit tests green.
- Note: rhi/vulkan is skate-vulkan's; do rhi/ and rhi/opengl and the GL ES require, then NEEDS VK for the VulkanDevice call + test (or coordinate a one-line change via the lead).
