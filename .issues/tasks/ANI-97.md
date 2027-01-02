id: ANI-97
title: Moves start and end on the nearest foot
status: done
priority: P3
assignee: skate-animation
deps: ANI-96
note: 
created: 2026-12-31
updated: 2027-01-02
---
- Do: docs/design/ANI-90.md task 9 (fault 14), with mirrored clips; and task 10 (fault 13): a limit on how fast the head turns.
- Done when: the note's targets.
- From ANI-95: run to slide depends on the step he starts from; 2 of 10 starts still put a toe 12 to 14 cm into the floor (target 3). ANI-93's FootLift only fades out during a traversal move, so it does not help there: start the slide on the right foot, or let the lift work in the slide's fade. The head turns 140 degrees in one frame after the wall run (was 121): task 10's limit.
- Lead, 2027-01-02: accepted, NOT landed yet (work stops after batch 111): a847778c4 on agents/animation. The slide (78 cm) and vault (106 cm) keep more foot travel than the note's 60 cm: accepted, their clips move that fast.
