id: TLG-79
title: integrate.sh: accept <domain>=<sha>, create the branch with zero domains, refuse a stale copy
status: doing
priority: P2
assignee: skate-tooling
deps: 
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: arguments d=sha merge <sha> with message 'Merge agents/<d> at <sha>' after git merge-base --is-ancestor <sha> agents/<d>; with only a round name, create or switch integration/<round> from BASE and stop; refuse to run when its own blob differs from origin/master's tools/herdr/integrate.sh.
- Done when: integrate.test.sh covers all three.
