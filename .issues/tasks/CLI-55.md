id: CLI-55
title: Dedup: CLI/MCP JSON and play ops reuse GameAutomationConfig and GameSceneRestart
status: doing
priority: P2
assignee: skate-cli
deps: AST-97, TLG-154
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: docs/audit/duplication.md (agents/qa d9ad20a26) §3 slice CLI-1: SkateMcp, McpDocs, OperationRunner, OpTargets, ScenarioOps, ScenarioImages, LookOps use lenientJson and accessors; PlayAutomation writes GameAutomationConfig and drops its copy; ScenePlayer uses GameSceneRestart and PlaySceneRestart is deleted.
- Done when: copies deleted, tools:cli and tools:mcp tests green.
