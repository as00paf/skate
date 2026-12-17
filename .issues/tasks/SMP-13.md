id: SMP-13
title: AI-kit CLAUDE.md files load game-project rules into the engine repo
status: doing
priority: P3
assignee: skate-samples
deps: 
note: 
created: 2026-12-16
updated: 2026-12-16
---
- Do: (prompt audit F6, docs/audit/2026-12-16-prompt-audit.md) docs/ai-kit/CLAUDE.md and src/main/resources/templates/ai/CLAUDE.md (@AGENTS.md) reach any engine-repo session working under those folders ('no Gradle build', 'write to GAME.md'). Ship them under another name and rename at project generation (CLI generator: NEEDS CLI if needed).
- Done when: no CLAUDE.md/AGENTS.md under the engine repo's docs/ or resources loads in engine sessions; generated projects still get CLAUDE.md and AGENTS.md (test).
