# PHY-95: a shot at an arm or a leg hits the character

A shot, sweep or blast that met a ragdoll bone outside the character's capsule used to hit nothing. It now hits the
character the bone belongs to, once. The FPS arena shows it.

1. Create a project from the **FPS arena** template (Physics backend: Bullet). Open the scene `Arena`, select
   `Enemy_1_0` in the Hierarchy and turn its **Enemy AI** component off, so that it stands still. In its
   **Character Body** set **Radius** to 0.15, so that its arms are well outside the capsule. Press Play.
2. Walk to that enemy (far right corner) and stand about 3 m in front of it. The Rushers attack you meanwhile: shoot
   them first with the left mouse button, or press R to start again.
3. Aim at the outer edge of a hand or forearm, clear of the body, and click once. The enemy takes one hit, as for a
   shot at the chest. Before, that shot did nothing.
4. Aim just beside the hand and click: no hit.
5. Optional: set the Physics backend to Jolt in the Project Settings and repeat steps 1 to 4.

For game code: `PhysicsHit.gameObject` is the character and `PhysicsHit.part` is the bone's body, one of
`RagdollComponent.boneBodies` (for example for headshots).
