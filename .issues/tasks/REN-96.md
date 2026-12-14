id: REN-96
title: Upload each skeleton's skinning palette once per frame
status: doing
priority: P2
assignee: skate-render
deps: 
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (AND-17 NEEDS REN) skinning palettes are uploaded with glBufferSubData once per local-shadow face per skinned draw (21% of the emulator frame). Upload once per skeleton per frame (buffer per skeleton or a ring) and reuse it in every pass; consider a maxLocalShadows field in MobileQualityTier.
- Done when: one palette upload per skeleton per frame, asserted by a test counting uploads with N shadow faces; the render tests pass on GL and GL ES.
