# GPL-72: skater integration (GPL-29 slice g6)

The whole swimming feature is tested from the Skate template's MainScene: follow `docs/testing/GPL-29.md`.

This slice:

- The Skater swims by default (**Player Controller › Water Response = Swim**; Bail stays a choice), with a **Swim**
  component sized to the James model and a **Traversal (Parkour)** component that only climbs out of the water (new
  **Climb Out of Water** switch, EN/FR; no vaults or ledge grabs on foot).
- The skater's Animator lists the swim clips and the climb-up clip.
- MainScene has a **swim basin** off the park's south edge (3.2 m deep, a climbable coping, a wade-out ramp).
- A rider over water deep enough to swim in falls off the board (a board floats, so the rider is never chest deep).
- Swim and underwater control hints on the HUD, EN/FR.
- Character systems no longer read a kinematic rigid body's velocity (Bullet asserts on it): the skater's climb out
  works with Bullet.
