id: PHY-65
title: PhysicsSystem without a GL debug renderer for headless editor sessions
status: doing
priority: P2
assignee: skate-physics
deps: 
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: (EDT-183 NEEDS) the headless EditorSession (CLI/MCP) needs a physics world for navigation bake queries: let PhysicsSystem run without the GL debug renderer (no GL context).
- Done when: a headless session builds a physics world from a scene and answers ray/overlap queries; test without a GL context.
