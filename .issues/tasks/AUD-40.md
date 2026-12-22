id: AUD-40
title: engine:Sounds/Surfaces snow and concrete skid_01.wav missing from the install
status: doing
priority: P2
assignee: skate-audio
deps: 
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: Reported by CB-6: engine:Sounds/Surfaces/snow/skid_01.wav and concrete/skid_01.wav are named by the engine but missing from the install, a warning in most races. Add or correct them, and check every engine: sound that code or data names.
- Done when: a test fails when an engine: sound named by the engine does not exist in the install's assets.
