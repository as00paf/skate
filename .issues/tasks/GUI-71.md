id: GUI-71
title: Text outline and shadow on UITextComponent
status: doing
priority: P2
assignee: skate-gameui
deps: 
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: from CB-22: CrashBang! needs four dark copies per race text (28 extra entities per scene) because text has no outline. Add an outline (colour, width) and a drop shadow to UITextComponent on every backend, with inspector rows, script access and the operation (rule 15), and place an example in the Feature Showcase.
- Done when: outlined text reads on white and on black on OpenGL, Vulkan and GL ES, and costs nothing when off.
