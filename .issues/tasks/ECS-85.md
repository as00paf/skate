id: ECS-85
title: Saving a scene writes loaded model and skeleton data into the .scene file
status: doing
priority: P1
assignee: skate-ecs
deps: 
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: From EDT-284 (agents/editor d0a0d570b): saving the Feature Showcase grows its scene from 3.3 MB to 23.7 MB, because loaded model and skeleton data is written into the file. CrashBang's scenes grew the same way in CB-6 (each by 30,000 lines or more). Autosave now does this by itself. Find which components hold the data (compare the file before and after), write only the reference and the values a user changed, and keep loading correct. Also review the stepped save in SceneManager and SceneSnapshot.
- Done when: saving an unchanged showcase scene leaves a file of about its old size, twice in a row the same bytes, tested; it loads and renders the same.
