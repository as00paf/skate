id: ANI-44
title: FootIkSystem deck lock reads the board's front foot / back foot sockets
status: doing
priority: P2
assignee: skate-animation
deps: 
note: 
created: 2026-12-06
updated: 2026-12-06
---
- Do: (NEEDS from GPL-39, docs/design/GPL-39.md option A, lead 2026-12-07) the deck lock takes its foot spots from the mount's 'front foot' / 'back foot' IkTarget sockets (their position in the board's frame) when the board has them, and falls back to deckFrontFoot / deckBackFoot / deckHeight otherwise. Push step, spin handling, ankle height and foot roll unchanged. Board sockets are on agents/gameplay 62b8e24da.
- Done when: a unit test moves a socket and the locked foot follows; a board without sockets uses the deck fields; animation tests green.
