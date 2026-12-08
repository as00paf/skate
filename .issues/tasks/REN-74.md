id: REN-74
title: Review QA-28 reachability fences in the GL RHI
status: doing
priority: P2
assignee: skate-render
deps: 
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (NEEDS from QA-28, BUG-028) review QA-28's Reference.reachabilityFence additions in GlTexture/GlBuffer/OpenGlDevice (agents/qa) and decide whether VkResources uploads that memCopy from caller buffers need the same; fix or note.
- Done when: the review is in the result; render tests green.
