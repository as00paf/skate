id: NET-13
title: Call PlatformServicesFactory.create() at game and Play start
status: doing
priority: P2
assignee: skate-online
deps: NET-11
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (NET-11 follow-up, lead assigns the call site to NET) call PlatformServicesFactory.create() at exported-game start and at editor Play start so the project's Steam settings take effect at runtime; list any editor/app files touched for skate-editor's review.
- Done when: a test shows Play start and game start create platform services from the project settings; platform and architecture tests green.
