id: SCR-50
title: GPL-100 and REN-123 fixes on SCR-44 (mount hook, particle burst)
status: doing
priority: P2
assignee: skate-scripting
deps: GPL-100
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (1) MountSystem leaves the request to the skate controller only when SkateIntentSystem will run readIntent (skate enabled, PlayerController enabled, input, ground, body); otherwise an AI or cutscene skater's mount() returns true, does nothing and fires later: test through the systems. (2) mount()/dismount() return false when !rider.enabled. (3) set rider.mounted only after the board is found. (4,5) document the same-frame player press and the request lost while swimming.
- Done when: the new systems test passes and the docs mention both cases.
- Also (REN-123, particle burst): (1) ParticleRuntime.reset() sets random = Random.Default, with a test that two Play runs give the same burst (fixed seed and seed 0); (2) ParticleSystem.update resets when runtime.pendingBurst > 0 too; rewrite Particles_AStoppedEmittersBurstIsDropped_WhenPlayEnds through the system with the scene stopped; optionally isFinished requires pendingBurst == 0.
