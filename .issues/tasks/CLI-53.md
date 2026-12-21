id: CLI-53
title: EDT-264 slice CLI-a: EditorSession.run entry point, EditorService, action handler allowlist
status: doing
priority: P1
assignee: skate-cli
deps: 
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: docs/design/EDT-consolidation.md slice CLI-a: EditorSession.run(op, args) (moves runInEditor from SaveOps into the framework; one failure report: log + toast, dialog for errorTitleKey), EditorService (start/close). Extend CliMcpParityGuardTest with ActionHandlerAllowlist (frozen list of remaining *ActionHandler classes and *Action request types, each with its slice task).
- Done when: session.run exists with tests, the allowlist guard fails on a new handler or request type.
