id: CLI-62
title: Online tests through skate test; text input; batch export misses edits
status: doing
priority: P2
assignee: skate-cli
deps: 
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: Reported by CB-6. (1) scenarios have no clients key, so skate test cannot run online tests; (2) ctx.net.spawn is refused in --clients runs; (3) project.play input cannot type text; (4) the kit contradicts itself on ctx.net in --clients runs; (5) an export in the same batch as an edit misses the edit.
- Done when: each point has a test that failed before; a sample scenario with two clients passes in skate test.
