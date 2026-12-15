id: TLG-95
title: build.sh lint verb (detekt in all projects, --baseline)
status: doing
priority: P1
assignee: skate-tooling
deps: 
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: (QA-49 NEEDS TLG) add tools/herdr/build.sh lint (detekt task in all projects) and lint --baseline (detektBaseline in all projects), both on the unit lane; document in copilot-instructions.
- Done when: build.sh lint runs detekt through the builder and fails on a violation; --baseline regenerates baselines; QA-49 can close.
