id: SCR-79
title: Scripts change the camera's field of view and turn the chase camera round
status: doing
priority: P2
assignee: skate-scripting
deps: 
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: from CB-9: ScriptFollowCamera has only distance, target, shake and trauma. Add the field of view, a yaw offset for looking back, and GPL-123's speed view, corner look and distance limit (agents/ecs).
- Done when: a script looks back while a key is held and widens the view with speed; script-api.md and the kit say how.
