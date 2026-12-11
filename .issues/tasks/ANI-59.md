id: ANI-59
title: Foot IK stretches the skater's feet
status: doing
priority: P1
assignee: skate-animation
deps: 
note: 
created: 2026-12-10
updated: 2026-12-10
---
- Do: (human, Discord 2026-12-10) in the skate game the foot IK looks wrong: the feet stretch. Find why (IK target beyond leg reach, bone scale/translation written instead of rotation, deck-lock sockets too far, two-bone solver not clamping) on foot and board, walking and skating; fix so bone lengths are preserved.
- Done when: test asserts thigh/shin/foot bone lengths stay within tolerance across walk, skate, push and stairs; GPU screenshot or pose test in MainScene; docs/testing steps.
