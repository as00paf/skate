id: ECS-84
title: Replay buffer may keep less than ReplayComponent.seconds in a busy scene
status: done
priority: P3
assignee: 
deps: 
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: From AND-39: with a 4 s buffer the showcase never reached 3 s of recording, with 20 s it did. Probably ReplayBuffer drops its oldest frames when a scene moves more than its size allows (not confirmed). Confirm, then size the buffer for the asked seconds within a stated memory limit, or say in the log and the inspector how much is kept.
- Done when: a test with a busy scene keeps the asked seconds or reports the shorter time.
- Closed with ANI-81 (a3f8d84c0): same cause, the pose track had room for 4 characters.
