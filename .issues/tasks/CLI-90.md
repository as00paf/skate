id: CLI-90
title: Running a scenario in the Tests window closes the editor
status: doing
priority: P0
assignee: skate-render
deps: 
note: 
created: 2026-12-29
updated: 2026-12-29
---
- Do: (docs/audit/ux/qa-51/A12.md A12-1) a scenario of the Feature Showcase, run from the Tests window, aborts the JVM: No context is current, DebrisSystem.uploadLooks > RuntimeMeshPool.upload > glGenBuffers on the thread scenario-tests. PieceMeshUploads.POOL.available only asks whether a graphics device exists. Make sure that headless runs inside the editor never make GL calls, for every upload path and not only broken pieces (CLI-29 fixed the same for skate test); check scene.run and the MCP server of a running editor too.
- Done when: Run All on a fresh Feature Showcase finishes in the Tests window, and a test runs a breaking scene off the render thread with a device present.
