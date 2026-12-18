id: SCR-54
title: Document onCreate order; events emitted in onCreate reach scripts created later in the same frame
status: doing
priority: P3
assignee: skate-scripting
deps: 
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: (CB-3) an event emitted in one script's onCreate is missed by scripts created after it. Either queue events until every script of the scene has run onCreate, or document the order and the first-frame workaround in docs/scripting-api.md.
- Done when: a test with two scripts shows the later one receives an event sent in the first one's onCreate (or the doc states the rule).
