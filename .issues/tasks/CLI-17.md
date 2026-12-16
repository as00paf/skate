id: CLI-17
title: skate --version
status: doing
priority: P1
assignee: skate-cli
deps: 
note: 
created: 2026-12-16
updated: 2026-12-16
---
- Do: (TLG-109 NEEDS CLI) skate --version prints the engine version (the existing build version constant) and exits 0; build.sh dist and QA-53 read it.
- Done when: a CLI test covers --version; skate help lists it.
