id: AUD-43
title: FPS arena enemies make sound when they attack
status: doing
priority: P2
assignee: skate-audio
deps: AUD-42
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: from AUD-42: enemies use AttackComponent, not weapons, so their attacks are silent. Play a generated attack sound (melee swing and hit, ranged shot) at the attacker's point through the same path and voice limits as WeaponAudio, with an own set per attack and none to mute. Keep it small: no new system if WeaponAudio can listen to the attack events.
- Done when: a melee and a ranged enemy attack each start their set at their point in the FPS arena project; voices stay within the weapon budget.
