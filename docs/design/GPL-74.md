# GPL-74: Enemy AI and navigation

Status: **approved** 2026-12-08: Q1 own grid, Q2 editor bake + `.nav`, Q3 the character controller through an AI
input (lead); Q4 tinted humanoid with new clips, Q5 ragdoll then gone after 5 s (human). Slice 74a is GPL-75.

## 1. Goal

Enemies that find their way around a level, notice the player, and chase, fight or flee. The first user is
TLG-13a, the FPS **arena with enemies** (TLG-13 decision Q3, human, 2026-12-08). The design must also work for later
games: guards in a stealth level, pedestrians, a racing opponent's route. So:

- The engine (`engine/`) holds navigation, the agent mover, perception and a general AI state machine.
- A game adds only content and tuning: the arena's waves, its enemy profiles and its script.

## 2. What exists (read from the code)

| Need | What the engine already has |
|---|---|
| Moving a character | `LocomotionComponent` + `LocomotionStep` → `MotionIntent` → `CharacterMotionSystem` (walk, run, jump, stairs via `CharacterBody3D`). The input comes from `InputStateComponent` (`moveDirection` camera-relative, `jumpPressed`, ...); `InputSource` is `LOCAL`, `NONE` or `NETWORK`. |
| Facing and aiming | GPL-73: `PlayerController.aimYaw` makes walking face a heading whatever the move (strafe); `aimPitch` tilts RANGED rays. |
| Fighting | `AttackComponent` (MELEE / RANGED / AREA, cooldown, range) + `CombatSystem`. An attack fires on its input action (Local source only) or on a timer. `HitEvent`, `AttackResolved`, `DiedEvent`; `HealthComponent`, `HealthSystem`; `RagdollSystem`; `DestructibleComponent`. |
| World queries | `ScenePhysicsQueries`: `raycast`, `raycastAll`, `shapeCast`, `overlap`, with layer masks, the same on Bullet, Jolt and Simple. |
| Debug lines | `DebugRenderer.addLine3D` / `drawCircle`, reached through a sink that `Engine` wires (as `FootIkSystem.debugSink` does). |
| State machines | `engine/gameplay/StateMachine.kt`, used by `LocomotionStep`, `SkateStep`, `SwimStep`: pure, testable without a window. |
| Handing over a character | `TakeControlComponent` / `TakeControlSystem` switch a character's input source between `LOCAL` and `NONE`. |

What is missing: any walkable-space data, path finding, steering between agents, perception and an AI brain.

## 3. Navigation (engine)

### 3.1 Representation (Q1)

The recommended option is a **2.5D layered grid**, behind an interface. Each cell is a square column, `cellSize`
wide (default 0.25 m). A column holds every walkable floor found in it, one **span** per floor: the ground under a
platform and the platform's top are two spans. A span is walkable when:

- the surface slope is under `maxSlope`;
- `agentHeight` of free space is above it;
- it is at least `agentRadius` from a wall (erosion).

Two neighbouring spans connect when their heights differ by less than `stepHeight`, which covers stairs and ramps.

This handles the arena (floor, cover boxes, ramps up to a platform) and multi-storey buildings, in pure Kotlin with
no new dependency. The interface (`NavigationData`: `findPath`, `nearestWalkable`, `raycast`, `isWalkable`) leaves room
for a polygon navmesh backend (recast4j, zlib licence) later if open worlds need one. Q1 asks whether to take recast4j
now instead.

### 3.2 Baking

- A **Navigation** component (new; on one scene object, like Environment) holds the settings:
  - the bake bounds (a box; default: the scene's static colliders);
  - `cellSize`, `agentRadius`, `agentHeight`, `maxSlope`, `stepHeight`;
  - a `walkableLayers` `@LayerMask`, and an `obstacleLayers` mask.
- The bake reads the world through `ScenePhysicsQueries`, so it works the same on every physics backend:
  - **floors:** `raycastAll` down each column, keeping hits on static bodies only;
  - **headroom:** a `shapeCast` of the agent's capsule;
  - **walls:** erosion on the grid.
- Dynamic bodies and characters are skipped.
- The baker is pure: the query interface goes in, cells come out. It is unit-tested with a fake world, like
  `CombatSystemTest`'s `FakeQueries`.
- **Storage (Q2):**
  - In the editor, the bake runs off the UI thread with a progress bar (rule 10). Its result is saved as a binary
    `.nav` asset next to the scene: versioned, referenced by GUID, and packed on export.
  - At Play, a missing or stale bake is rebuilt. Stale means the hash of the static colliders' shapes and transforms
    has changed.
  - A 40 × 40 m arena at 0.25 m is 25,600 columns: under a second to bake, and well under 1 MB on disk.

### 3.3 Path queries

- **A\*** on the span graph: 8 neighbours, an octile heuristic, and a cost multiplier per area tag. Area tags are
  optional; a later slice lets a collider tag its cells as "avoid", for water or hazards.
- **Smoothing:** grid line-of-sight string pulling, so paths are straight lines between corners, not staircase steps.
- **Unreachable goal:** the path goes to the nearest reachable span, and `PathResult.partial = true`.
- **Budget:** at most `maxExpansionsPerFrame` (default 4,000 nodes) across all queries. A query over the budget
  finishes on the next frame, and its agent waits in place until it does. The arena's 8–12 agents need far less.
- **Dynamic obstacles (later slice):** a moved crate re-bakes only the columns it covers. For the arena, cover is
  static.

### 3.4 Agents and avoidance

- A **Nav Agent** component: `speed`, `runSpeed`, `stoppingDistance`, `radius`, `avoidancePriority`, and `mode`:
  - `CHARACTER`: drives the character's own controller (see below);
  - `KINEMATIC`: moves the transform directly, for drones and simple movers.
- `NavAgentSystem`:
  - finds the path to `destination` and follows its corners;
  - re-plans when the destination moves more than `repathDistance`, or every `repathInterval` seconds.
- **Avoidance:** agents steer around each other with velocity-obstacle sampling, in the style of RVO. Each agent
  picks the candidate velocity nearest its preferred one that no neighbour will hit within `avoidanceTime`. Agents
  of lower priority give way. This is pure maths, unit-tested with agents crossing head-on and in a doorway.
- **Character mode (Q3):** the agent does not move the body itself. It writes the same input the player gives:
  - `InputStateComponent.moveDirection` in world axes;
  - `sprintPressed` to run;
  - `jumpPressed` at a nav link that needs a jump (later).

  Animation, stairs, slopes, swimming and physics then behave exactly as for the player. This needs a new
  `InputSource.AI`, which the sampler leaves alone and `LocomotionSystem` reads in world axes, not the camera's
  (INP and GPL slices).
- **Facing while moving:** the agent sets GPL-73's `PlayerController.aimYaw` while it has a target, so it can strafe
  and back-pedal while facing it.

## 4. AI brain (engine)

### 4.1 Component

An **AI** component (`AiComponent`; working name; its inspector title is "Enemy AI") on a character with a
`HealthComponent`, plus either a Nav Agent or a `LocomotionComponent`. Its tuning comes from an **AI profile**, a
`.aiprofile` JSON asset edited in the inspector, like `LocomotionPresets`. Values set on the component override the
profile. Per GPL's domain rule, nothing is hard-coded. The profile holds:

| Group | Settings |
|---|---|
| Sight | `sightRange` (25 m), `fieldOfView` (110°), `eyeHeight` (1.6 m), `sightLayers`, `reactionTime` (0.4 s, before a seen target counts), `memoryTime` (5 s, how long a lost target is remembered) |
| Hearing | `hearingRange` (multiplies each noise's loudness), `hearing` on/off |
| Combat | `preferredRange` (ranged: keep this far; melee: 0), `aimError` (degrees of random spread, plus a lead error that shrinks while it keeps aiming), `burstShots`, `burstPause`, `strafe` on/off |
| Courage | `fleeHealth` (share of health below which it flees; 0 = never), `fleeTime`, `alertAllies` radius |
| Patrol | `patrolRoute` (object name: its children, in order, are the points), `patrolMode` (loop / ping-pong / random), `wanderRadius` when there is no route, `idleTime` at each point |

**Factions:** a `faction` string. Targets are objects of another faction with a `HealthComponent`, whose `dead` is
false. The player's faction is `"player"`, and enemies do not shoot each other.

### 4.2 States

`AiStep` is a pure state machine on `StateMachine`, tested without a window like `LocomotionStep`:

| State | Does | Leaves when |
|---|---|---|
| `IDLE` | Stands; looks around now and then | a patrol route or wander radius exists → `PATROL`; a target is seen or heard → `ALERT` |
| `PATROL` | Walks the route or wanders | sees a target → `ALERT`; hears a noise → `INVESTIGATE` |
| `ALERT` | Turns to the target for `reactionTime` (a fair moment for the player) | the time is up → `CHASE` or `ATTACK` |
| `INVESTIGATE` | Walks to the noise or the last known position and looks around | sees a target → `CHASE`; nothing after `memoryTime` → back to `PATROL` / `IDLE` |
| `CHASE` | Runs along the path to the target (ranged: to a spot in line of sight at `preferredRange`) | in range with line of sight → `ATTACK`; target lost for `memoryTime` → `INVESTIGATE` |
| `ATTACK` | Faces and fires: melee swings, ranged fires bursts with `aimError`, strafing if allowed | out of range or line of sight → `CHASE`; health under `fleeHealth` → `FLEE` |
| `FLEE` | Runs to the reachable point farthest from the threat, within 15 m | `fleeTime` is over → `CHASE` |
| `DEAD` | Stops everything; ragdoll or death clip (Q5) | never (until respawn) |

A `HitEvent` on the AI from an unseen attacker sets that attacker as the target at once (it "feels" the hit).
`alertAllies` passes the target to same-faction AIs within the radius.

### 4.3 Perception

- **Sight:** checked at `perceptionHz` (default 10). Agents are staggered over frames so that 12 agents do not all
  raycast on the same frame. A target is seen when all of these hold:
  - it is within range;
  - it is within the view cone;
  - a ray from the eye to the target's chest (and, if blocked, to its head) is not blocked on `sightLayers`.
- **Hearing:** a new `NoiseEvent(position, loudness, source)`, which games publish and the engine emits:
  - `CombatSystem` on each attack: a shot 30 m, a swing 5 m;
  - `LocomotionSystem` on a run step or a landing: 6 m and 8 m;
  - scripts.

  An AI hears a noise within `loudness × hearingRange`. A heard noise gives a position, not a target, so the AI
  investigates it.
- The `AiComponent` live state is runtime-only, shown read-only in the inspector:
  - the state;
  - the target;
  - the last known position;
  - whether the target is seen now.

### 4.4 Attacking

- The AI uses the character's own `AttackComponent`s: the one on the object or on its children, as the Walker in the
  Feature Showcase has them.
- It picks the attack whose `range` covers the distance, preferring melee when both fit.
- To fire, it calls a new `CombatSystem.fire(go, attack)`, which respects the cooldown. This replaces the
  `actionId`/Local-only path, which an AI cannot press.
- Ranged aim reuses GPL-73: `aimPitch` points at the target's chest, plus the `aimError` spread.
- Melee swings at the attack's height along the body's facing.

### 4.5 Debug drawing

`AiDebugDraw`, a pure collector, sends lines to a sink that `Engine` wires to `DebugRenderer`, like `FootIkSystem`.
It draws when the component's `debugDraw` is ticked or the viewport's **Navigation** overlay is on:

- **Navigation:** walkable spans as a tinted grid on the floor; edges and steps in another colour; blocked columns
  not drawn. Only the cells within 30 m of the camera are drawn, under `DebugRenderer`'s line limit.
- **Agent:** its path (corners and lines), its destination, and its avoidance velocity.
- **AI:**
  - the sight cone, green when it sees nothing and red when it sees its target;
  - the hearing circle;
  - the last known position;
  - the line-of-sight ray;
  - the patrol route.
- The state name above the head is drawn by the editor (ImGui text in the viewport), not by the engine.

## 5. Editor (EDT)

- Add Component entries for Navigation, Nav Agent and Enemy AI, with EN/FR names and tooltips. Ranged fields and
  `@LayerMask` fields already have generic inspectors.
- On the **Navigation** inspector:
  - a **Bake** button with a progress bar, run off the UI thread (rule 10);
  - "baked / stale / not baked" status, with the cell and span counts;
  - **Clear**.
- A viewport overlay toggle, **Navigation**, next to the existing physics debug toggle. It shows the grid and every
  agent's path, in edit mode and in Play.
- Gizmos for the selected AI: the sight cone, the hearing radius and the patrol route. The patrol points are child
  objects, so they move with the usual translate gizmo.
- The live-state rows in the inspector during Play (state, target, last known position), like Swim's Live State.
- An **AI profile** asset: it opens in the inspector, and the component has **Save as profile** and **Load profile**
  buttons, as Locomotion has for its presets.

## 6. Other domains

- **INP:** `InputSource.AI`. `InputSampleSystem` leaves such a state alone. The move reads in world axes. Take
  Control can hand a character over between `AI` and `LOCAL` (TakeControl gains a "source when released" field,
  defaulting to `NONE`).
- **AST:** the `.nav` baked-data asset and the `.aiprofile` asset. Each has a loader, a versioned format, a GUID,
  export packing and hot reload, and import into the Asset Browser.
- **ANI (Q4):** enemy clips on the default humanoid, and their `CharacterAnimation` mapping:
  - aim-and-fire, an upper-body layer over walk and run;
  - a melee swing;
  - a hit reaction, also additive;
  - a death clip, used when ragdoll is off.
- **SCR:** script facades, so a game script (the arena's `arena.kts`) can spawn and steer enemies:
  - `ScriptNavigation.findPath(from, to)`;
  - `ScriptNavAgent.destination / stop() / remainingDistance`;
  - `ScriptAi.state / target / alert(target) / forceState(...)`;
  - events `AiStateChanged` and `AiTargetSpotted`;
  - `publishNoise(position, loudness)`.
- **AUD (optional, after the arena):** an alert bark and footsteps per AI, keyed to `AiStateChanged`. Not needed for
  the arena's first version.
- **NET:** out of scope. Section 10 says how the brain must run once networking arrives.
- **TLG:** the Feature Showcase demo (rule 12) and the arena template (TLG-13a).

## 7. The arena (TLG-13a), as this design serves it

- **Level:**
  - a walled 30 × 30 m floor with cover boxes;
  - two ramps up to a 2.5 m platform;
  - a Navigation object baked with the scene.
- **Player:** GPL-73's first-person look, a RANGED `AttackComponent`, health shown on the HUD.
- **Enemies:** spawned in **waves** by `arena.kts` (3, then 5, then 8), each spawn from a prefab:
  - **Rusher:** melee, fast, never flees. Its profile is `rusher.aiprofile`.
  - **Shooter:** ranged, keeps 12 m, strafes, flees under 25 % health. Its profile is `shooter.aiprofile`.
- **Win and lose:**
  - clearing all waves wins;
  - the player's death shows the score and offers R to restart;
  - the score and wave number are on the HUD.

## 8. Slices (IDs to be assigned by the lead)

Order: everything in a row can start once the rows it depends on are done.

| Slice | Owner | What | Depends on | Done when |
|---|---|---|---|---|
| **GPL-74a** Nav grid core | GPL | `engine/gameplay/navigation`: the span grid, the baker over `ScenePhysicsQueries` (static only, headroom, erosion, step and slope), A* with smoothing and partial paths, the per-frame budget, the `NavigationData` interface; the Navigation component and a runtime `NavigationSystem` that bakes at Play if missing or stale | — | unit tests on fake worlds: floor, wall, ramp, platform with a step, unreachable goal, budget spread over frames |
| **AST-a** Baked nav asset | AST | `.nav` binary format (versioned) with loader and writer, a GUID reference from the Navigation component, export packing, hot reload; the `.aiprofile` JSON asset type | GPL-74a (data class) | round-trip and version tests; an exported project loads its nav |
| **INP-a** AI input source | INP | `InputSource.AI` (the sampler skips it), a world-axes move flag read by `LocomotionSystem` / `CharacterInputs`, TakeControl's release source | — | input tests: an AI state is not overwritten; a world-axes move walks the same way whatever the camera |
| **GPL-74b** Nav Agent | GPL | Nav Agent component and system: follows the path, re-plans, velocity-obstacle avoidance, CHARACTER mode through the AI input, KINEMATIC mode; `AiDebugDraw` for the grid and paths, wired to `DebugRenderer` | 74a, INP-a | tests: reaches a goal round a wall; two agents cross head-on and in a doorway without touching; a headless test with Bullet where a walker follows a path up a ramp |
| **GPL-74c** Perception and brain | GPL | the AI component, the `.aiprofile` tuning, `AiStep` (all states in §4.2), sight with staggering, `NoiseEvent` (emitted by `CombatSystem` and on run/land), factions, ally alert, `CombatSystem.fire`, aim with spread through `aimPitch`/`aimYaw`, the AI debug drawing | 74b, AST-a (profiles) | `AiStep` transition tests per row of §4.2; sight tests (cone, range, occluded); hearing tests; a headless fight in which a shooter kills a dummy player, and a rusher reaches the player round a cover box |
| **ANI-a** Enemy clips | ANI | aim-and-fire upper-body layer, melee swing, hit reaction, death clip on the default humanoid; their mapping in the character controller | — | clip import tests; a controller test for the layer and additive hit |
| **EDT-a** Editor support | EDT | inspectors with EN/FR, the Bake button with progress and status, the Navigation viewport overlay, gizmos (cone, hearing, route), live state, profile save and load | 74a (bake API), 74c (component) | inspector tests (rows ranged, strings in both languages), a bake-off-thread test |
| **SCR-a** Script API | SCR | navigation, agent and AI facades, events, `publishNoise`; completion index and docs | 74c | script API tests in Kotlin Script and Lua |
| **TLG-a** Showcase demo | TLG | Feature Showcase "[AI]" area: a baked floor with a wall, a patrol guard (Shooter profile, slow fire, low damage) and a Rusher in a pen; Take Control of the Walker to be chased (rule 12) | 74c, ANI-a, EDT-a | showcase test: the area exists and is baked; a headless Play in which the guard spots the Walker |
| **TLG-13a** FPS arena | TLG | the arena template of §7 | GPL-73 (done), 74c, ANI-a, SCR-a | per TLG-13: in New Project, plays and exports |
| (later) **GPL-74d** Dynamic obstacles and links | GPL | local re-bake for moved obstacles; jump and drop links | 74b | — |

## 9. Questions for the human (answered: see Status)

1. **Navigation technique.**
   - *Recommended:* our own 2.5D layered grid in Kotlin. It has no new dependency and covers arenas, buildings and
     ramps. The interface would accept a navmesh later.
   - Alternative: add recast4j (a Java Recast/Detour port, zlib licence) now, for polygon navmeshes and its crowd
     simulation. That is a stronger fit for big open levels, but it is a new dependency with its own data format
     and an adapter.
2. **Baked navigation data.**
   - *Recommended:* bake in the editor (a Bake button) and save a `.nav` asset with the scene, re-baked at Play when
     the level changed.
   - Alternative: always bake when Play starts. There would be no asset, but large scenes would start more slowly.
3. **How enemies move.**
   - *Recommended:* through the same character controller as the player (walk, run, stairs, animation), with an "AI"
     input source.
   - Alternative: a simpler direct mover. It is faster to build, but enemies would slide without the player's
     physics and animation.
4. **Enemy look in the arena.**
   - *Recommended:* the default humanoid with a tinted material per type, plus new aim, fire, swing, hit and death
     clips from the animation agent.
   - Alternative: simple robot or capsule shapes with no animation. This is quicker, but the demo would look rough.
   - Alternative: models you supply.
5. **When an enemy dies.**
   - *Recommended:* it goes ragdoll (`RagdollSystem` exists) and disappears after 5 s.
   - Alternative: it plays a death clip and then disappears.

## 10. Decisions taken without asking (lead may overrule)

- Enemies of one faction never damage each other. Friendly fire is off.
- The AI ticks on the scene's authority only. When networking arrives, clients receive transforms and animation, as
  for the player, and never run the brain.
- An AI fights at most one target at a time: the nearest seen threat, or the last attacker that hurt it.
- No cover-seeking in the first version. Shooters keep their range and strafe; the arena's cover is for the player.
  Cover search is a later GPL slice if wanted.
- Pop-up targets (the earlier firing-range plan) are not needed: TLG-13 Q3 chose the arena.

## 11. Out of scope

- Behaviour trees and visual AI graphs: the state machine plus script hooks cover the arena.
- Flying or swimming navigation (3D volumes).
- Vehicle AI for TLG-13b; that is a racing-line follower, not this navigation.
- Group tactics: flanking, suppression and squads.
