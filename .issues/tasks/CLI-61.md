id: CLI-61
title: Operation gaps found by CrashBang: material fields, test scenes, scene paths, engine: materials, save slots
status: doing
priority: P2
assignee: skate-cli
deps: 
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: Reported by CB-7 (CrashBang 754decf). (1) component.set with a material field on a RenderComponent fails with IllegalAccessException on Material Companion; (2) project.setSceneTest writes absolute paths into testScenes (TestScenes.kt line 12), store them relative to the project; (3) project.setDefaultScene and project.setSceneTest refuse Scenes/Title.scene although the help asks for the path; (4) material.assign --kind load refuses engine: paths that link accepts; (5) save slots carry over between scenarios in one skate test, against docs/scenarios.md.
- Done when: each of the five has a test that failed before, through the operation both CLI and MCP use.
