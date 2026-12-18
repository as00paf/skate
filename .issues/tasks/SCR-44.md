id: SCR-44
title: Script facades: ragdoll go-limp, particle play/burst, follow camera target/shake, mount/dismount
status: doing
priority: P2
assignee: skate-scripting
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (CB-1 G4, ../crashbang docs/design.md e36a862 §4.3) no script control for RagdollComponent, ParticleEmitter, FollowCameraComponent or MountRiderComponent. Add ctx members (owners review: PHY ragdoll, REN particles, GPL camera/mount); NEEDS lines for owner-side hooks.
- Done when: a script makes a ragdoll go limp and recover, bursts a particle emitter, retargets and shakes the follow camera, mounts and dismounts a rider, with tests; script-api.md regenerated.
