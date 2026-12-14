id: TLG-81
title: tools/herdr/verify-stack.sh: compile and guard-test every stacked part in order
status: todo
priority: P3
assignee: 
deps: 
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: for each part branch, build.sh compile, then build.sh test --tests 'com.pafoid.skate.architecture.*' plus the coverage guards; stop at the first failing part and print it.
- Done when: the integrate-round skill names it for stacked rounds.
