id: SCR-88
title: Scripts cannot set a particle emitter's colour, size or speed
status: doing
priority: P2
assignee: skate-scripting
deps: 
note: 
created: 2026-12-30
updated: 2026-12-30
---
- Do: (found in CB-14) ScriptParticleEmitter has only the emission rate and burst, so a game needs one prefab per variant. Add the start colour, size and speed (and what else the inspector has that a game changes while it runs), with the same limits as the inspector, in every script language.
- Done when: a script test per language changes each value and new particles have it; docs/scripting-api.md and the kit skill name them.
