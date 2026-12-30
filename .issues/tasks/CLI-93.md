id: CLI-93
title: scene.capture does not seem to run the project's own code
status: doing
priority: P2
assignee: skate-cli
deps: 
note: 
created: 2026-12-30
updated: 2026-12-30
---
- Do: (found in SMP-82, not proven) with the same input, scenario.run opens the legend sections of the Feature Showcase (its game module in Code/), and scene.capture does not, so the capture goes to another station. Confirm it first with one input file run both ways. If it is so, build and load the game module for scene.capture and scene.record as scenario.run does, or say in the result that the project's code did not run.
- Done when: it is stated whether it happens; if so, a test captures a scene whose look depends on a component from Code/ and sees it, and the skate-testing skill says what a capture runs.
