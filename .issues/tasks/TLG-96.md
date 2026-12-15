id: TLG-96
title: build.sh run lane screenshots are black for every app
status: blocked
priority: P1
assignee: skate-tooling
deps: REN-103
note: needs REN-103 in-app frame capture; black-capture check committed 9279df1de
created: 2026-12-15
updated: 2026-12-15
---
- Do: (found in TLG-91) the TLG-89 run lane's PNG screenshots are black for the editor and the game alike; find why (capture timing, GL front buffer, WSLg/window composition) and fix it, so agents can check a real window by eye.
- Done when: build.sh run editor and build.sh run game produce screenshots showing the rendered frame; a test or check guards against an all-black capture.
