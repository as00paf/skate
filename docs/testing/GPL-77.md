# GPL-77: enemy perception and brain (GPL-74 slice 74c)

A new **Enemy AI** component (Add Component › Gameplay) turns a character into an enemy. It needs a **Health**, a
**Nav Agent** in Character mode (with **Input State › Source** set to **AI**), and a **Player Controller**. It uses
the character's own **Attack** components, on the object or its children. What it does:

- **Senses.** It sees a target within **Sight Range**, inside its **Field of View**, when nothing blocks the line
  from its eyes to the target's chest or head. Sight is checked **Sight Checks** times a second, and enemies take
  turns over the frames. It hears noises:
  - a shot 30 m away;
  - a melee swing 5 m;
  - an area blast 15 m;
  - a running stride 6 m;
  - a landing 8 m.

  Each distance is multiplied by **Hearing Range**. An attack's **Noise (m)** and a Locomotion's **Run Noise** and
  **Landing Noise** change these. A hit from an attacker it does not see makes that attacker its target at once.
- **Targets.** Living objects with a Health of another **Faction**. A player's faction is "player"; enemies default
  to "enemy". An enemy never hurts its own faction: its shots stop on an ally without harming it.
- **States.** The read-only **State** shows what it is doing:
  - **Idle**, then **Patrol**: it walks the **Patrol Route** (an object whose children are the points), or wanders
    within **Wander Radius**.
  - **Alert**: it turns to a target for **Reaction Time**.
  - **Chase**: it runs to where it last saw the target.
  - **Attack**: melee when it reaches, else ranged. Ranged shots come in bursts of **Burst Shots**, a **Burst Pause**
    apart, aimed at the chest with **Aim Error** spread (twice as wide when it starts aiming). With **Strafe** it
    steps sideways while shooting; it backs off when much closer than **Preferred Range**.
  - **Investigate**: it walks to a noise, or to where the target was lost, and gives up after **Memory Time**.
  - **Flee**: once per life, when its health falls below **Flee Health**, for **Flee Time**.
  - **Dead**.
- **Allies.** When it notices a target, idle allies within **Alert Allies** metres are told.
- **Death.** It stops. With a **Ragdoll** it goes limp, and it is removed **Remove After Death** seconds later (5 by
  default; negative keeps it).
- **Tuning.** Its settings are in **Tuning**, or come from an **AI Profile** (`.aiprofile` asset). With a profile,
  the Tuning values you changed from their defaults override the profile's.
- **Read-only fields:** **State**, **Time in State**, **Target**, **Sees Target**, **Last Known Position**.
- **Debug Draw** shows its senses in the viewport:
  - the sight cone: green, red while it sees its target;
  - the blue hearing circle, sized for a 10 m noise;
  - the line of sight to its target;
  - an orange cross at the last known position;
  - its patrol route in purple.

The placed demo (the Feature Showcase's [AI] area with a patrol guard and a Rusher) is the TLG-a slice. The enemy
clips (aim, swing, hit, death) are ANI-a, and the editor's Bake button, gizmos and profile save are EDT-a. Until
then, the check below makes an enemy from a copy of the Walker.

Known limit: a dead enemy's character capsule stays where it fell until the enemy is removed.

## Steps (Feature Showcase, until TLG-a places the demo)

1. Open **FeatureShowcase**. Create an empty object named Navigation at the **[Gameplay] Walker (engine components
   only)**'s position. Add **Navigation**, set **Bake Size** to 30, 8, 30 and tick **Debug Draw** (as in
   `docs/testing/GPL-76.md`).
2. Select the Walker and add **Health** (Max 100). This is the player you will control.
3. Duplicate the Walker (Ctrl+D). On the copy:
   - move it about 8 m away on X, inside the Navigation box, and turn it (Rotation Y) to face the Walker;
   - set **Input State › Source** to **AI**;
   - remove its **Take Control**;
   - add **Nav Agent** (Mode Character);
   - add **Ragdoll** (defaults);
   - add **Enemy AI** and tick its **Debug Draw**.

   Expected: Enemy AI shows AI Profile (empty), Faction "enemy", a Tuning section with Sight Range 25, Field of View
   110 and the rest, Sight Checks 10 and Remove After Death 5. Every field has a tooltip.
4. Press **Play**. Do not take control yet.
   - Expected: a green cone in front of the enemy and a blue circle round it. **State** reads Idle; after 2 s it
     reads Patrol and the enemy wanders round its start.
5. Press **T** to take control of the Walker and walk into the enemy's cone.
   - Expected: the cone turns red, a grey-to-red line joins it to the Walker, State reads Alert, and the enemy turns
     to face you. Under half a second later State reads Attack: it fires its shot in bursts of three, and the
     Walker's **Health › Current** drops by 10 per hit.
6. Back away beyond 15 m, still in sight.
   - Expected: State reads Chase and it runs after you; it shoots again once within 15 m. Walk right up to it: it
     swings its melee attack instead.
7. Hide behind a wall or a box, out of sight.
   - Expected: it runs to the orange cross where it last saw you. About 5 s after it lost you it reads Investigate,
     and 5 s after that it goes back to Patrol.
8. While it wanders, run (**Shift**) behind it within 6 m, or press **H** behind it within 30 m.
   - Expected: State reads Investigate and it walks to where the noise was.
9. Shoot it from behind (**H**).
   - Expected: it turns to you at once (Alert).
10. Keep shooting until its Health reaches 0.
    - Expected: State reads Dead, it goes limp, stops shooting, and disappears about 5 s later.
11. Stop Play. Set the enemy's **Tuning › Flee Health** to 0.5 and Play again; shoot it below half health.
    - Expected: State reads Flee and it runs up to 15 m away from you. 4 s later it comes back (Chase, then Attack)
      and does not flee again.
12. Stop Play. Duplicate the enemy and turn the copy away from the Walker, within 15 m of the first. Play and show
    yourself to the first one only.
    - Expected: both read Alert and turn to you.
13. Switch the editor language to French: **IA ennemie**, with its fields, the Tuning fields and the State values
    translated (Repos, Ronde, Alerte, Enquête, Poursuite, Attaque, Fuite, Mort).

## Headless checks

- `AiStepTest`: every row of the GPL-74 §4.2 table, without a window or physics.
- `AiPerceptionTest`: sight range; view cone, measured round the vertical axis; occlusion by a wall, by a crate that
  hides the chest but not the head, and by higher cover; a target's own child never hides it; hearing as loudness ×
  Hearing Range, deaf with Hearing off; heading and pitch.
- `AiHelpersTest`: changed component values override the profile; Loop, Ping-pong and Random patrol orders; the flee
  point is the reachable floor farthest from the threat, never through a wall; factions.
- `AiSystemTest` (fake physics):
  - 12 enemies never look on more than three frames' share at once, ten looks each per second;
  - an enemy spots, turns, then fires bursts at the chest, with spread within twice Aim Error;
  - a hit from an unseen attacker makes it the target, and an ally's stray hit does not;
  - allies within Alert Allies are told, farther ones and other factions are not;
  - noises send it to investigate, but not its own or an ally's;
  - a lost target is chased to its last seen place, investigated, then forgotten;
  - patrol and wander;
  - flee once;
  - death: Ragdoll, no more shots, removal after 5 s, or kept with a negative delay;
  - a profile from an `.aiprofile` asset, overridden by the component's changed values.
- `AiFightBulletTest` (Bullet physics, Navigation baked at Play):
  - a shooter spots a dummy player 14 m away and kills it;
  - a shooter hits a player made of a character body;
  - a rusher runs round a 1 m cover box, reaches the player and hits it, then dies and is removed 5 s later.
- `CombatSystemTest`: `fire` respects the cooldown and makes a noise (30, 5, its own loudness, none at 0); a shot
  follows the aim heading; an AI's shot stops on an ally without harming it, while the player and other factions
  hurt it.
- `LocomotionSystemTest.Running_AndLanding_MakeNoisesAisHear`: one 6 m noise per running stride, none in the air,
  one 8 m noise on landing, none when set to 0.
