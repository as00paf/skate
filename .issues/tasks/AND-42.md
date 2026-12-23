id: AND-42
title: World text cost on a phone, and very large objects in their own shadow on GL ES
status: doing
priority: P2
assignee: skate-android
deps: REN-143
note: 
created: 2026-12-22
updated: 2026-12-23
---
- Do: from REN-143: (1) measure WorldTextPass on a phone with 30 labels of 15 characters, in the style of CloudCostDeviceTest, budget 0.2 ms CPU and 0.3 ms GPU; (2) without EXT_depth_clamp the GL ES shadow fallback distorts the depth of very large casters, which seems to put them in their own shadow (read from the code and seen in a test picture, not confirmed): reproduce, then fix or hand to skate-render. The phone only when it is idle, unplugged and playing no audio.
- Done when: the cost is in docs/testing with the device named, and a GL ES test shows a very large caster lit correctly or the finding is disproved.
