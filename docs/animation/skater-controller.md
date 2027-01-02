# Skater animation controller (ANI-09)

`engine:Animations/skater.controller.json` (repo file `assets/Animations/skater.controller.json`) is the skater's ANI-02 state machine. `Skater` sets it as `Animator.controllerPath`. Every new project gets a copy in `Assets/Animations/`, which overrides the engine file and is edited in the Properties window (select it in the Project window). Without a copy the engine file is used (GPL-26).

## The skater as components (GPL-40)

The Skater is plain ECS data: `InputStateComponent` (written by `InputSampleSystem`), `PlayerController` (water
policy), `GroundStateComponent` (`GroundProbeSystem`), `LocomotionComponent` (on foot), `MountRiderComponent`,
`SkateStateComponent`, `SkateComboComponent`, `SkateTrickInputComponent` (riding), `CharacterAnimationComponent` and
`FootIkComponent`. Systems read and write them in this order: `RespawnSystem`, `SkateIntentSystem`,
`SkateStateSystem`, `LocomotionSystem`, `CharacterAnimationSystem`, `CharacterMotionSystem`, `MountSystem`, then
`FootIkSystem` in late update. Every tuning value is on a component and edited in the inspector; the
`*.character.json` file is only the preset the Skater prefab starts from. There is no behavior object any more.

## How gameplay drives it

`SkateStateSystem` reports a state per frame (GPL-40e). The skater's `SkateStateComponent.animations` (riding) and `LocomotionComponent.animations` (on foot) map each state to a name; both start from `engine:Data/skater.character.json` and are edited in the inspector. The system passes that name to `Animator.play(name)`. While a controller is active, `play` doesn't play a clip: it sets the bool parameter `name` to true and the previous one to false. Each state has an any-state transition that fires when its bool is true. Gameplay decides *which* state, and the controller decides *how* to blend to it.

| Gameplay state | Request / controller state | Motion |
|---|---|---|
| on foot IDLE / WALK / RUN / TAKEOFF / AIR | `idle` / `walking` / `running` / `jump` / `falling idle` | bundled clips |
| riding IDLE | `ride_idle` | blend `skating` by `carve`: `skate_carve_heel`, straight on, `skate_carve_toe`. Straight on is a blend by `speed`: `skate_ride` up to 1 m/s, the lower `skate_ride_low` from 7 m/s |
| PUSH | `push`, from standing `push_start` | clips `push`, `skate_push_start` |
| PUSH_MONGO: the front foot pushes | `push_mongo`, from standing `push_mongo_start` | clips `skate_push_mongo`, `skate_push_mongo_start` |
| RIDE | `ride` | the blend `skating` |
| BRAKE: the brake is held while rolling | `brake`, through `brake_in` and `brake_out` | clips `skate_brake_in`, `skate_brake`, `skate_brake_out` |
| AIR, rolled off an edge | `skate_air`, then `land` on touchdown | clip `skate_air`, then the blend `landing`: by `landCrooked` from straight to `skate_land_sketchy`, straight by `landImpact` `skate_land_soft`, `skate_land`, `skate_land_hard`, each by `speed` also as `…_low` |
| AIR after an ollie, kickflip or heelflip from the ground (keys `OLLIE`, `KICKFLIP`, `HEELFLIP`) | `ollie_pop`, `kickflip`, `heelflip`, then `land` | clips `skate_ollie_pop`, `skate_kickflip`, `skate_heelflip`, `skate_land` |
| AIR after a shove-it from the ground (keys `SHOVE_IT`, `FRONTSIDE_SHOVE_IT`, `THREE_SIXTY_SHOVE_IT`, `FRONTSIDE_THREE_SIXTY_SHOVE_IT`) | `shove_it`, `fs_shove_it`, `shove_it_360`, `fs_shove_it_360`, then `land` | clips `skate_<state>` |
| AIR with a trick asked for in the air (the same key with `LATE_` in front, e.g. `LATE_KICKFLIP`) | `late_kickflip`, `late_heelflip`, `late_shove_it`, …, then `land` | clips `skate_late_kickflip`, … |
| AIR with a trick that has no clip (key `TRICK`) | `ollie`, then `land` | clip `ollie`; code turns the board |
| AIR with a hand on the board (keys `GRAB_MELON`, `GRAB_INDY`, `GRAB_DOUBLE`, `GRAB_NOSE`, `GRAB_TAIL`, `GRAB_ROCKET`) | `grab_melon`, `grab_indy`, `grab_double`, `grab_nose`, `grab_tail`, `grab_rocket`; after letting go `grab_let_go` (key `GRAB_LET_GO`), then `land` | clips `skate_<state>`; `grab_let_go` plays `skate_air` |
| GRIND, by the kind of grind (keys `GRIND`, `FIVE_O`, `NOSEGRIND`, `BOARDSLIDE`, `BOARDSLIDE_BACK`) | `grind`, `five_o`, `nosegrind`, `boardslide`, `boardslide_back` | clips `skate_<state>` |
| MANUAL (keys `MANUAL`, `NOSE_MANUAL`) | `manual`, `nose_manual` | each a blend of three clips by `manualBalance`: `skate_manual_flat`, `skate_manual`, `skate_manual_steep` |
| BAIL, running it out (key `BAIL_RUN`) | `bail_run` | the blend `bailing` by `bailSide` (over his heels, over an end, over his toes), each by `footSpeed`: `skate_bail_run…` |
| BAIL, falling and getting up (keys `BAIL_FALL`, `GET_UP_FRONT`, `GET_UP_BACK`) | `bail_fall`, then `get_up_front` or `get_up_back` | ragdoll that goes for `skate_bail_fall`, then the clip |
| BAIL of a skater without `BAIL_RUN` in `animations` | `bail` | clip `falling idle`, on the board |
| CROUCH: the trick stick is pulled back while riding | `skate_crouch` | blend `crouching` by `speed`: `skate_crouch`, `skate_crouch_low`; does nothing without a `crouch` mark |
| THROW_DOWN: he gets on with the board in the hand | `throw_down` | blend `throwing_down` by `footSpeed`: `skate_throw_down`, `skate_throw_down_walk`, `skate_throw_down_run` |
| stepping off (key `STEP_OFF`) | `step_off` | blend `stepping_off` by `footSpeed`: `skate_step_off`, `skate_step_off_walk`, `skate_step_off_run` |

### Gameplay side (GPL-06)

`SkateStateSystem` writes each frame's state, clip and parameters to the skater's `CharacterAnimationComponent`
(GPL-40f); `CharacterAnimationSystem` applies them to the `Animator` (`CharacterAnimationDriver.apply`). It sends the
request when the state changes, or on every mount and dismount. Every frame it also does two things:

- **Blend times:** `CharacterAnimationComponent.blendTimes` (from `blendTimes` in `skater.character.json`, set by the
  Skater prefab) is a map from controller state (including `land`) to fade seconds. It replaces the controller's transition durations through `AnimationStateMachine.blendOverrides`. States
  not listed keep the JSON durations.
- **Parameters:** `SkateCharacter.writeAnimationParameters` writes float parameters for blend trees and conditions:
  `speed`, `verticalSpeed`, `airTime`, `landImpact` (fall speed of the last landing, m/s), `manualBalance` (-1..1
  toward a bail), `turn` (steering, -1..1) and `carve` (how far he leans into the turn: 1 over his toes, -1 over his
  heels; it follows the speed and the turn rate, softly), `backward` (0 he goes over the front of the board, 1 over the
  back, as in fakie; it turns with a spin), `spinLead` (how far the shoulders are ahead in a spin, 1 to the left) and
  `footSpeed` (m/s when he threw the board down, stepped off or bailed), `landCrooked` (the last landing, 0 straight, 1 just
  not a bail) and `bailSide` (the way he leaves the board: 0 over an end, 1 over his toes, -1 over his heels).

- **Stance:** the bool `goofy` is true for a skater whose **Stance** is GOOFY. The riding states have
  `"mirrorBy": "goofy"`, so one set of clips, drawn regular (left foot in front), serves both.

### Clips that lead a trick (ANI-98)

A trick may have a clip of its own: map it in the skater's `animations`, e.g. `KICKFLIP` to a state of the controller, as the
shipped skater does for the ollie, the kickflip and the heelflip. A trick without one plays `TRICK`, or `AIR` if that is missing
too. Such a `.skanim` can carry the board as the track `Mount`, and marks in its `events` (seconds) that the game follows:

| Mark | Where | What the game does |
|---|---|---|
| `crouch`, `snap` | crouch clip | the deepest point, and the last moment before the tail goes down: how far the trick stick is pulled back picks the depth, letting go plays on to `snap` |
| `pop` | trick clip, at 0 | the board leaves the ground |
| `flick` | trick clip | a short hop plays faster from here on |
| `catch` | trick clip | a landing counts from here; before it he bails |
| `land` | trick clip, at its end | meets the real landing: the time from `catch` stretches or shrinks to fit |
| `step_off`, `plant`, `toe_off`, `step_on` | push clip | the foot leaves the deck, stands on the ground from `plant` to `toe_off`, and is back on the deck. Only from `plant` to `toe_off` the board gains speed: see below |

Each mark is also sent as an animation event. A clip without `catch` and `land` just plays, and the trick keeps its time
from the skater's **Tricks** settings. The landing clip should start in the pose the trick clip ends in, with a blend of about
0.02 s: a longer one holds the pose and then rushes it. On a slope the feet of such a clip lean with the board.

A trick asked for in the first 0.08 s of an ollie plays its own clip, which starts like the ollie; a later one plays the
`LATE_` clip from its start. A late clip has no `pop` mark, and its `catch` counts from the moment it was asked for.

A board looks the same from both ends, so a shove-it may end with the board turned half round: the blend into the next
clip does not turn it back.

### Fakie and switch (ANI-101)

The controller's `turnAround` turns him without other clips:

```json
"turnAround": { "parameter": "backward", "bone": "Spine", "turning": ["push", "brake_in"], "keeping": ["ride", "land"], "holding": ["grab_indy"] }
```

- `parameter`: a float, 0 while he goes the way the clips face, 1 while he goes the other way.
- `bone`: this bone and all above it turn with the parameter, so chest, shoulders and head look where he goes. The feet, the
  legs and the board stay as the clip has them.
- `turning`: a state that starts while the parameter is 0.5 or more plays the other way round: left and right swapped and
  half a turn. That is switch stance: a push in fakie pushes the board the way it rolls, with the foot that is behind. When
  the body itself turns half round meanwhile, the clip stops turning in the same frame.
- `keeping`: these keep the feet as the state before them had them, until the next push. A state in none of the lists never turns.
- `holding`: these keep the feet too, and `bone` does not turn in them: a hand of the clip is on the board.

The mongo push is the one with the foot in front *as he rolls*, so in fakie the two push buttons change places.

### Grinds and manuals (ANI-102)

The clips hold the board as the track `Mount`: tipped on two wheels in a manual, lying on the rail in a grind. The game brings
him over the middle of the rail, lets him sink until the trucks (or, in a boardslide, the deck) touch it, and turns the board
along the rail or square across it. So a clip only has to have the board at the right height above his feet: in a grind the
bottom of the trucks on the rail, in a boardslide the bottom of the deck.

A boardslide has two clips: `BOARDSLIDE` when his chest faces the way he goes, and `BOARDSLIDE_BACK` when his back does. A key
without a clip in `animations` plays the one of `GRIND` or `MANUAL`.

On a ledge wider than the board he keeps the way he came. Off the end of a boardslide the board turns straight by itself before
he lands; when he pops off it, turning is up to the player.

### Grabs (ANI-105)

The clips are drawn regular, so their names say which hand is in front: the front hand takes the heel edge (`GRAB_MELON`) or the nose
(`GRAB_NOSE`), the back hand the toe edge (`GRAB_INDY`) or the tail (`GRAB_TAIL`), both hands both edges (`GRAB_DOUBLE`) or the nose
(`GRAB_ROCKET`). A trigger always moves the same hand of his body: the left one is in front for a regular rider and behind for a
goofy one, and in switch stance they change places.

- He reaches for the board at the pop of an ollie, and after the catch of a flip or a shove-it. He does not begin when he would
  land before his hand is there (`grab.reachSec`, the mark `grab` of the clips: change both together).
- Until the hand is there, nothing counts: no points, no bail.
- Changing hands, or moving the stick, without letting go is one grab, named after the one he held longest.
- He spins as without a grab. He locks on no rail until he lets go. With a hand on the board no other trick starts.
- The points (`grab.points` and `grab.pointsPerSecond`) go into the combo and into `TrickCompleted` when he lands.
- A clip holds on for 1.6 s; in a longer flight he stays in its last pose.

### Landings and bails (ANI-103)

A landing that is up to 12 degrees off his way is straight; from there to 35 degrees it goes over into the sketchy one, and the
board skids round until it points where he goes.

In a bail he leaves the board at once, and it shoots off by itself: ahead out of a manual that tips back, back out when it stops
across his way, else out to his heel side. On the flat it stops within `bail.boardRollsAtMost` metres (6). Then he can not call it or get on until he is on his feet.

| What went wrong | He falls | Else |
|---|---|---|
| Came down at `air.bailImpactSpeed` or faster, or was made to bail | always | |
| Landed sideways | from `bail.sidewaysFallSpeed`, or `bail.fallImpact` down | runs it out |
| Still had a hand on the board | from `bail.sidewaysFallSpeed`, or `bail.fallImpact` down | runs it out |
| The board was not under him yet | from `bail.fallSpeed`, or `bail.fallImpact` down | runs it out |
| Lost the balance in a manual | from `bail.fallSpeed` | runs it out |
| Too slow in a grind | never | steps off |

A fall needs the Ragdoll component (the Skater prefab has one, with **Bones Only When Limp**): without it, or without its clips
in `animations`, he runs everything out. He braces for a moment, goes limp, and gets up from his belly or his back once he lies
still. `bail_fall` is the pose his muscles go for. A get-up clip starts lying with the hips over the origin: the head ahead (+Z)
on his belly, the feet ahead on his back. The times of these clips belong to the code (`Bail`), so keep them when you replace one.

### Getting on and off (ANI-104)

The marks of a `THROW_DOWN` clip that has the track `Mount`:

| Mark | What the game does |
|---|---|
| `release` | until here the board is in the hand, just where the clip has it; from here on it has the speed of the run |
| `land` | the board is on its wheels, `MountRiderComponent.handling.throwAhead` metres ahead of him |
| `step_on` | the feet are on the deck. From `release` to here he is carried to the board |
| `ride`, at the end | the riding state takes over |

Without these marks the throw lasts `handling.throwSeconds`: the board leaves the hand at 0, is flat on the ground at 55 %,
and the feet lock onto it from 85 %. So a skater with `THROW_DOWN` on `jump` still gets on.

Each of the two is a blend of three clips by the float `footSpeed` (m/s over the ground when he throws or steps off: 0, 2.5
and 8). The marks of a blend are those all its clips share, at the same times.

Map `STEP_OFF` in `animations` to have him step off; without it he is off the board at once. The step goes to the side of his
toes, and the board rolls on by itself. `step_off` is in the controller's `turning`: in fakie he leaves with the same feet, and
the body turns to where he goes without a movement on screen.

### How a push speeds you up (GPL-160)

The board gains speed only while the foot is on the ground, from the mark `plant` to `toe_off` of whatever push clip plays,
at whatever rate it plays. Then it rolls. One push gives the same speed at any frame rate and any length of contact.

| Setting (Skate State) | Value | What it does |
|---|---|---|
| Push: Speed per Push (`gain`) | 2.2 m/s | What a push gives from standing. At 2, 4 and 6 m/s it gives 1.65, 1.1 and 0.55 |
| Push: No Gain Speed (`noGainSpeed`) | 8 m/s | Here a push gives nothing: the leg cannot go faster |
| Push: Mongo Share (`mongoGain`) | 0.85 | The front foot pushes a little less |
| Push: Push Time, Foot Down, Foot Up | 1.6, 0.5, 0.7 s | Only for a clip without the two marks, for a run without models (`skate test`) and for network prediction |
| Ride: Rolling Resistance | 0.2 m/s² | The wheels, at any speed. The surface adds its own (concrete: 2 % of the speed per second) |
| Ride: Air Drag | 0.0045 1/m | Times the speed squared |

What comes out of it on flat concrete (`SkatePushTest`):

| | In the game | Real riders |
|---|---|---|
| Top speed from pushes alone | 6.0 m/s, 5.4 m/s before the next push | Longboarders choose 3.7 m/s (slow), 4.5 (typical) and 5.1 (fast) [1]; the 24-hour distance record is 505 km, 5.8 m/s on average [2] |
| Coast from 6 m/s to a stop | 52 m in 19 s | No measured coast of a skateboard was found. Estimate: a rolling coefficient of 0.02 (usual range for small urethane wheels 0.01 to 0.02) gives 0.2 m/s², and a standing adult of 80 kg with a drag area of 0.6 m² gives 0.0045 1/m |
| Slowing down at 4.5 m/s | 0.38 m/s² | Riding costs 2.2 J/kg/m [1]; at the 20 % efficiency of muscles that is 0.44 m/s² to overcome |

1. Board and Browning, *Self-selected speeds and metabolic cost of longboard skateboarding*, Eur J Appl Physiol 114, 2014
   (<https://link.springer.com/article/10.1007/s00421-014-2959-x>; the three speeds read from a summary, not the paper itself).
2. International Distance Skateboard Association (<https://theidsa.org/pages/distance_skateboarding_world_records>).

The gain of one push has no source either: it is set so that the top speed comes out right.

The table is for one push every 1.6 s. The shipped push clips play up to 1.35 times faster with the board, so he pushes more
often: in a scene he comes to about 6.6 m/s after ten seconds, and to 6.2 m/s with the front foot.

- The body's own damping (`RigidBody3D.linearDamping`, 0.2 on the Skater) does not slow a rolling board any more; it took
  20 % of the speed every second. In the air and in a grind it works as before.
- `push.acceleration`, `push.maxSpeed` and `ride.rollingDrag` are gone. A scene or `*.character.json` that still has them
  gets the values above.

### What a slope does to your speed (GPL-164)

Gravity pulls a rolling board along its own heading: `g sin(slope)` straight down or up, less when it carves across, nothing
when it stands across the slope. The wheels and the air slow it as on the flat. Measured from rest on Bullet and on Jolt
(both the same to 0.02 m/s):

| Slope | After 1 s | After 2 s | Up a ramp at 5 m/s, back at its foot |
|---|---|---|---|
| 10° | 1.5 m/s | 2.9 m/s | 4.2 m/s |
| 20° | 3.1 m/s | 6.0 m/s | 4.5 m/s |
| 40° | 5.9 m/s | 11.4 m/s | 4.9 m/s on Bullet, 5.0 on Jolt |

- When the speed runs out going up, the board rolls back down and he rides fakie (or regular again).
- From standing it starts to roll by itself when it points down a slope of more than about 1.2°; below that the wheels hold.
- The brake holds a board that stands on a slope of up to 50°. Rolling, it takes 6 m/s² (`ride.brakeDecel`): on more than about 38° it
  cannot stop him.
- Who keeps pushing uphill does not roll back between two pushes on a slope up to `push.holdSlopeDeg` (15°). On a steeper
  one, a ramp, he does.
- Landing on a slope keeps the part of the speed that points along it: a landing on a down slope gives speed, one against
  an up slope takes it.
- On wheels he follows a curve up to vertical. Ground over 50° (`GroundConfig.maxSlopeDeg`) is too steep only for walking,
  and for riding straight into from flat ground. Up the template's quarter pipe and back at its foot he has 2.8 of 3 m/s,
  4.8 of 5 and 6.5 of 7, on Bullet and on Jolt.
- On a face over 50° the wheels do not hold him sideways: across it the board turns downhill, and the brake only slows him.
- Off a lip steeper than 65° he flies straight up and comes down on the same face with the speed of his fall. Off a flatter
  lip, as the kicker's, he flies on along it. Falling along a face is no hard landing, however high; facing across it is.
- A grind keeps its speed on a sloped rail. Network prediction runs on flat ground; replays play back recorded poses.

### A push at any speed (ANI-99)

A push clip is made for one speed (3.75 m/s, from standing 2.1 m/s). The game plays it faster or slower with the board, within
limits, and makes up for the rest with the leg: from `plant` to `toe_off` the ball of the foot stays on its spot of the
ground, and the difference is eased in from `step_off` and out until `step_on`. The foot is found in the clip, so a push of
your own only needs the four marks and the `Mount` track. Without them the foot moves as the clip has it.

When the push is let go, he finishes it: the controller leaves `push` for `ride` once the foot is back on the deck
(`exitTime` 0.85). A trick, a crouch or a brake cuts in at once. Holding the push goes on with the next one.

To give a skater other clips, map them in `animations`: `PUSH`, `PUSH_MONGO`, `BRAKE`. Without `PUSH_MONGO` or `BRAKE` he
pushes with the back foot and rolls to a stop as before.

What decides each state:

| State | Gameplay trigger |
|---|---|
| PUSH | push held (Shift / right trigger, or stick forward past `input.pushStickThreshold`) below `push.noGainSpeed`. A push once begun goes on to its `toe_off` when let go; a trick, a crouch, a manual or the brake ends it at once |
| RIDE | rolling at or above `ride.idleSpeed` without pushing |
| AIR | jump on the ground (`air.ollieImpulse`), or rolling off an edge for longer than `air.coyoteTime` |
| `land` | the controller's own state, after touching down from AIR |
| GRIND | `GRINDABLE`-tagged surface underfoot at `grind.minEntrySpeed` or faster, from RIDE or from AIR while falling. The ground probe reports the tag in `GroundStateComponent.groundTag` with a short sphere sweep, so thin rails count. He locks on when he is about to touch it. |
| MANUAL | crouch held (Left Ctrl / LB) while riding at `manual.minSpeed` or faster |
| BAIL | landing at `air.bailImpactSpeed` or faster, landing more than `air.landingToleranceDeg` sideways or with a hand on the board, losing the manual balance, or grinding too slowly. What follows: see *Landings and bails* |
| THROW_DOWN | getting on with the board in the hand. The marks of the clip time it (see below). The speed is kept, standing or running |
| `step_off` | getting off a board that stands or rolls on the ground. He walks when the clip ends, or at once when he jumps or the ground is gone |

`land` is controller-only. It is entered from every trick state and `skate_air` when a ground request arrives, and it exits to that request after it has played. The any-state transitions into ground states list it in `exceptFrom` so they can't cut it short.

## Procedural slots and dropping in real clips

The `poses` entries are keyed `HumanoidPoseDef` lists baked on the character's own rig by `HumanoidPoseBuilder`. The builder measures the body frame and leg length, aims the spine, head and arms, and places the legs with two-bone IK. Distances are in leg lengths and angles in degrees, relative to the travel direction.

**A clip on the Animator whose name equals a slot name replaces that slot.** A clip's name is its file name without the extension. For example the ollie:

1. Save the clip as `ollie.fbx` (any Mixamo-rigged FBX) under `assets/Animations/` and add it to `EngineDefaults.Animations` (constant and `ALL`) and `Skater.DEFAULT_ANIMATIONS`.
2. Nothing else to change. The procedural `ollie` is no longer built. You can delete its `poses` entry.

Alternatively, keep the file name and point the state's `motion` at it.

### Clip fits

Mixamo skateboard clips are authored standing on a board, about 15 cm up, and the loader removes hips translation, so on our rig the feet would float above the deck. `clipFits` fixes placement per clip name:

```json
"clipFits": { "my board clip": { "groundFeet": true } }
```

`groundFeet` moves the hips so the lowest foot or toe joint of the clip's first frame sits at bind-pose height, which puts the feet on the deck. `offset` adds a manual (x, y, z) shift. Add a `groundFeet` fit for every board clip you drop in.
