id: CLI-36
title: scene.array and scene.dropToSurface operations
status: doing
priority: P2
assignee: skate-cli
deps: EDT-214
note: 
created: 2026-12-17
updated: 2026-12-18
---
- Do: rule 15 parity for EDT-195e through the same command code.
- Done when: op tests cover both, with undo/dry-run.
- From EDT-214 (agents/editor): ops scene.array (ArrayCommand + ArrayStep), scene.dropToSurface (DropToSurfaceCommand.plan), scene.alignAlongPath (AlignAlongPathCommand.plan); offset/rotation params on entity.duplicate so ViewportActionHandler's Ctrl+D repeat calls the op; remove the pending/migrating entries in CliMcpParityGuardTest. Merge agents/editor first.
