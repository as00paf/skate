id: AND-10
title: GL ES 3.0 fallbacks in the GL ES backend
status: doing
priority: P2
assignee: skate-android
deps: AND-2, AST-76
note: 
created: 2026-12-09
updated: 2026-12-13
---
- Do: (human 2026-12-09, revises TLG-12 §9 Q2) the GL ES backend runs on GL ES 3.0 as well as 3.2, choosing at context creation: shaders translated to #version 300 es when 3.2 is missing; RGBA16F targets only with EXT_color_buffer_float, else R11F_G11F_B10F, else RGBA8 with a mobile tonemap; depth clamp through EXT_depth_clamp else clamped in the vertex shader; timer queries only with EXT_disjoint_timer_query; textures ASTC when KHR_texture_compression_astc_ldr is present, else ETC2. REN reviews.
- Done when: GPU tests pass on desktop with the backend forced to the 3.0 path; the emulator (GL ES 3.0) renders the showcase test scene through the device lane; 3.2 path unchanged.
