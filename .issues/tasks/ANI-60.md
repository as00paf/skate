id: ANI-60
title: Comment cleanup (ANI files, rule 13)
status: doing
priority: P0
assignee: skate-animation
deps: 
note: 
created: 2026-12-10
updated: 2026-12-11
---
- Do: (human, Discord 2026-12-10; GameEngine.md rule 13, round 60) remove the useless comments in every file tools/herdr/comment-scan.sh attributes to ANI (src/main, src/test, tools): all comments and KDoc naming a task ID or design-note section, banners, commented-out code, narrating comments, and KDoc that restates the name or type. Keep only a non-obvious why (invariant, ordering, native/API quirk, a unit the name cannot carry), rewritten without the task reference. Comments only: no code, name or behaviour change. Commit in a few commits by package.
- Done when: comment-scan.sh ANI reports taskid=0 banner=0 code=0 and kdoc+line clearly reduced (before/after numbers in the result); git diff on the branch removes or rewrites comment lines only; your tiered tests green.
