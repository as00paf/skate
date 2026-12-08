# GPL-28: Combat, clothes and tattoos (GPL-24 slices c, f, g)

## Combat (slice c)

A new **Attack** component (Gameplay category) makes an object attack. `CombatSystem` resolves each attack with the
physics scene queries, and `HealthSystem` applies the hits (resistances included). There are three kinds:

- **Melee**: a swing (a sphere of **Radius** swept over **Range**) that hits the first thing it touches.
- **Ranged**: a shot (a ray over **Range**) that hits the first thing on its line. A wall that takes no damage stops it.
- **Area**: everything within **Radius** of the attack's start. The damage falls off to 0 at the edge.

An attack fires in two ways:
- when its **Action** is pressed, only while the character's Input State source is Local (so with Take Control);
- by itself every **Interval** seconds (a turret, a trap).

Each object has one Attack. A character with several attacks has one per child object, and its own input fires them;
they never hurt it. The combat actions are **G** (melee), **H** (ranged) and **V** (area). They appear in Key
Bindings › Game Actions under Combat. Scripts and game code can also publish an `AttackRequest`.

**Feature Showcase**:
- **Items** area (runs by itself in Play):
  - **[Combat] Turret** shoots a fire bolt at **[Items] Mannequin** every 2 s.
  - **[Combat] Hammer** swings at **[Combat] Target crate (melee)** every 1.5 s.
  - **[Combat] Mine** blasts **[Combat] Target crate (area)** every 3 s.
  - Each crate has 30 health and shatters when it reaches 0.
- **Animation** area:
  - The Walker has three attack children: **[Combat] Walker melee (G)**, **Walker shot (H)** and **Walker blast (V)**.
  - **[Combat] Sparring crate** (60 health) stands 0.9 m to its right (+X).

### Steps

1. Open **FeatureShowcase**, go to the **Items** area and select **[Combat] Turret**.
   - Expected: an **Attack** component with Kind **Ranged**, Interval 2, Damage 5, Damage Type `fire` and Range 6.
     Every field has a tooltip. The Mannequin has a capsule collider and Health 65.
2. Press **Play** and stay in the Items area. Select **[Items] Mannequin** and watch **Health › Current**.
   - Expected: it drops by 5 every 2 s. After about 4.5 s the melee crate shatters (3 hammer hits). After about 12 s
     the area crate shatters (the mine's blast).
3. Go to the **Animation** area. Take control of the Walker (**T**, GPL-62) and turn it right (+X) to face the
   sparring crate. Select the crate and watch its Health.
   - **G** (melee, in reach): −20.
   - **H** (shot, any distance up to 15 m): −10.
   - **V** (blast around the Walker): about −15 at that distance, less from farther away.
   - Expected: the crate shatters at 0. Without control (T again), G, H and V do nothing.
4. Stop.
   - Expected: everything is back, crates included.

### Not covered here

- No hit reactions or attack animations: attacks are instant. A game can play its own on `AttackResolved` /
  `DamagedEvent`.
- Multiplayer: attacks and health are not replicated yet.
