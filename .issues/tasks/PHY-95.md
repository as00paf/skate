id: PHY-95
title: FPS: a query that hits a ragdoll bone reports the character it belongs to
status: doing
priority: P1
assignee: skate-physics
deps: PHY-94
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: from PHY-94: rays, sweeps and overlaps that hit another character's ragdoll bone report no object, so a shot at an arm outside the capsule does no damage. Report the bone's owner (IPhysics3D.attachPart) as the hit object, and the bone where a caller can use it. An overlap reports a character once, not once per bone. Bullet, Jolt and Simple. Check the callers that treat a hit without an object as world geometry (AI sight, camera, ground checks).
- Done when: on all three backends a ray at a bone outside the capsule reports its character; a pistol shot at an outstretched arm damages the enemy once; a blast overlap lists each character once; PHY-94's tests stay green.
