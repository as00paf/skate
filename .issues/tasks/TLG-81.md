id: TLG-81
title: tools/herdr/verify-stack.sh: compile and guard-test every stacked part in order
status: doing
priority: P3
assignee: skate-tooling
deps: 
note: 
created: 2026-12-13
updated: 2026-12-14
---
- Do: for each part branch, build.sh compile, then build.sh test --tests 'com.pafoid.skate.architecture.*' plus the coverage guards; stop at the first failing part and print it.
- Done when: the integrate-round skill names it for stacked rounds.
