id: SCR-85
title: Scripts cannot read the camera's widened field of view
status: doing
priority: P3
assignee: skate-scripting
deps: 
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: found in CB-20: ScriptFollowCamera has no way to read the field of view with speedFov applied, and the docs do not say that speedFov goes by the speed of the target's body: a target moved by position widens nothing. Add the value and say so in the docs.
- Done when: a script reads the current field of view in every language, covered by a test; the docs name the rule
