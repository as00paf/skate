id: REN-92
title: Test helper: record shader uniform uploads as copies (vec2/3/4, mat4)
status: doing
priority: P3
assignee: skate-render
deps: 
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: a shared test helper (e.g. ShaderUploads.record(shader)) returning copied (name, value) lists; migrate render tests that verify uploadVec*f; QA guard flags verify { uploadVec[234]f( in render tests.
- Done when: no render test verifies a vector upload by reference.
