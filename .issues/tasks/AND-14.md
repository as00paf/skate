id: AND-14
title: Device check: float readback with only half-float or packed-float extensions
status: doing
priority: P2
assignee: skate-android
deps: 
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: (REN-91 F3) on a GL ES 3.0 device (or emulator profile) exposing only EXT_color_buffer_half_float, create an RGBA16F target, read it back, assert no GL error.
- Done when: build.sh android device test covers it.
- Dispatch to skate-android after AND-9.
