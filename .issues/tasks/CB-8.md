id: CB-8
title: Steals: riders really move between GTs
status: doing
priority: P2
assignee: skate-gamedev
deps: 
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: Decided by the human on 2026-12-22: a steal no longer swaps places, the riders change GTs. The attacker leaves their own GT and lands on the seat of the target's GT and rides on with it; the thrown rider ends up as docs/design.md section on tackles and steals says (fall and get back on a GT). Work out with the current simple riders: looks follow the rider and the GT keeps its paint, camera and input follow the player, AI racers can steal and be stolen from, race progress, lives, duos and online play (attacker's screen decides) stay right. Report engine gaps as NEEDS.
- Done when: steals move riders in the Cup, Doubles, Last One Standing and online; tests cover a steal by the player, by an AI racer and online; design.md and GAME.md describe it.
- Lead 2026-12-22, the human's other answers, to record in GAME.md: online hits are judged on the attacker's screen; online races unlock no mountain; the host picks only mountains they unlocked. Languages: still open, keep English and French. The four CB-6 commits are pushed (7ee5f52).
