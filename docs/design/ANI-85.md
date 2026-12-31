# ANI-85: traversal moves play once

Design note. **Status: approved**, with the human's answers below. The pole came later, with the same rules (ANI-77).

## Proposal

**The body moves him, the clip only poses him.** Collision, the camera, the exit speed and the fit to each obstacle
already work on the body.

1. **Once:** the pose loses the part of the hips' movement that the body makes. The rest stays (sideways sway, turn,
   crouch), so he still looks like he is climbing.
2. **In step:** the clip runs at the pace of the move. It stands still when he holds still, and runs backward when he
   climbs down the ladder.
3. **Hands:** on the wall and ladder, each hand holds where the clip puts it, pressed onto the surface. Today both hand
   targets rise with the body, so the hands slide up the wall.

## A second fault: moves show only the start of their clip

Some moves are much shorter than their clip, and the clip plays at normal speed. Removing the double movement alone
would leave these moves smooth but wrong, so rule 2 covers them too.

| Move | Move lasts | Clip lasts | Shown today |
|---|---|---|---|
| Vault, running | 0.23 s | 2.10 s | first 11 % (the run-up, never the vault) |
| Vault, from a walk | 0.67 s | 2.10 s | first 32 % |
| Ledge grab | 0.25 s | 2.47 s | first 10 % (the crouch before the jump) |
| Climb up | 0.70 s | 3.87 s | first 18 % |

## Each state

Measured on landing (cb48c7d7a) in the real Parkour scene, without a window, at 60 frames per second. **Hips** is how
far they move relative to the body, up / forward, in cm. Some of it is real posture; the part that repeats the body's
movement is the fault. **Hands** is as each cell says.

| State | Moves him today | Hips (cm) | Hands (cm) | Should move him, and why |
|---|---|---|---|---|
| VAULT | body on a built-in path, plus clip | 7 / 95 running, 78 / 226 from a walk | about 165 off the box when they should be on it (from a walk) | Body, on the path of the clip's vault part (12 to 63 %), fitted to the box. That part is 2.85 m long, his vault 2.4 m, so it fits |
| STEP_UP | body on the clip's path, plus clip | 63 / 106 | no hand targets | Body, same path. It already fits the step |
| WALL_RUN | body on the clip's path, plus clip | 219 / 302 | 265 to 387 off the edge while gripping | Body, same path. It already fits the edge |
| GRAB | body on a built-in arc, plus clip | 4 to 12 / 17 to 30 | up to 84 off the edge just after it | Body, same arc. The clip plays its jump and catch (21 to 46 %) |
| HANG | body, still | 2 / 6 | 0 once settled | Body. Only rule 1 applies |
| SHIMMY | body at 1.5 m/s, plus clip | 11 / 14, and 60 sideways | slide along with the body | Body, as the stick sets the speed. Clip in step with the distance (0.81 m a cycle) |
| CLIMB_UP | body on a built-in path, plus clip | 88 / 28 to 43 (122 up after the wall) | up to 121 off the edge in the first 0.4 s | Body, on the clip's path fitted to the edge, so hips, hands and edge agree |
| DROP | body on the clip's path, plus clip | 12 / 12 | not measured | Body, same path |
| WALL_CLIMB, climbing | body at the clip's pace, plus clip | 121 / 25 up, 85 / 18 down | up to 38 off target | Body, same pace: it stops with the stick and meets the ground and the top |
| WALL_CLIMB, **holding** | clip only | **119** / 25, 73 / 16 after climbing down | **move 51**, 97 after climbing down | Nothing. See below |
| LADDER, climbing | body at the clip's pace, plus clip | 50 / 4 | up to 13 off target | Body, same pace |
| LADDER, **holding** | clip only | **46** / 4 | **move 13** | Nothing. See below |
| BARS | body; the clip is in place | 17 / 0 moving, 9 / 0 holding | move 27 while he holds | Body, unchanged. The hands miss for another reason: a follow-up task |
| SWING | body on a pendulum, plus clip | 106 / 422 | up to 613 off the bar | Body, unchanged. Rule 1 only; if the pose still looks wrong, he plays the monkey bars hang |
| WALL_RUN_SIDE | body; the clip is in place | 4 / 0 | no hand targets | Body, unchanged |
| Climb out of the pool | as CLIMB_UP | 94 / 33 | as CLIMB_UP | As CLIMB_UP |

**While he holds still**, the climb clip stops on its current frame. If a hand is in the air, it goes onto the wall in
front of it in 0.15 s, then stays. When he climbs again, the clip goes on from that frame.

I tried rules 1 and 2 in a throwaway test, with no engine change. Holding on the wall and the ladder, hips and hands
moved 1 cm or less. It also showed that the hips' movement must leave **each clip before the blend**. Taken out only
while the move plays, it comes back in the blend to the next clip: the hips jumped 1.6 m up after a climb and 3.2 m
back after a vault.

## Other templates and samples

| Where | Uses | What changes |
|---|---|---|
| Parkour | every state | Everything above |
| Feature Showcase, Walker | every state, no hand or foot targets | He already has root motion on to avoid the double movement. That setting goes, and he gets the same fix. Clips in step are new for him |
| Feature Showcase, row of parkour poses | clips only, no body | Nothing |
| Skate | the climb out of the water only | Its controller already keeps the hips in place (`pinRoot`). New: the whole climb plays, not its first 18 % |
| FPS arena | every state, but the player has no visible body | Nothing: without clips, the built-in paths stay |

The Parkour row is measured. The others are read from the code and will be checked in the tests below. A game with its
own `TraversalComponent` gets the fix without a change; there is no new saved setting and no scene migration.

## Work

- **a.** Rules 1 to 3 in `AnimationSystem`, `Animator`, the state machine, `TraversalSystem` and `TraversalClimbMoves`.
  This meets the task's acceptance for the wall and the ladder.
- **b.** The paths and clip parts of vault, grab and climb up (`Vault.kt`, `Ledge.kt`), and the durations from the
  decisions below.

`gameplay/traversal` and `TraversalSystem` belong to skate-gameplay. I would make these edits under the cross-domain
exception and list the files.

## Tests

- **Holding** (`ParkourClimbPoseTest`, real scene): on the wall after climbing up and after climbing down, and on the
  ladder, hips and hands stay within 5 cm from 0.2 s after the stick is released until 3 s later.
- **Once** (same scene): in each move, the hips stay within 5 cm of the body's path plus the clip's own posture, and do
  not jump in the 0.3 s after it.
- **Hands:** a gripping hand stays within 5 cm of its place on the wall, ladder or edge.
- **In step** (unit): the pace for vault, grab, climb up and shimmy; zero when holding; backward down the ladder; for a
  single clip and for a controller.
- **Skate:** the skater's climb out of the water reaches the end of its clip.
- The existing traversal tests stay green. Those that check the vault and climb-up paths change with slice b.

## Before and after shots

Four copies of a new Parkour project, with the runner placed before the vault, the wall run, the climbing wall and the
bars. Each has one saved input timeline and runs in the editor with `build.sh run editor --play --input`, with a video
and one shot in the middle of each move, plus two shots 1 s apart while he holds on the wall and the ladder.

The **before** set is taken first, from landing, before any code. The **after** set uses the same timelines, with shot
times moved where a duration changes. Both go side by side in `docs/testing/ANI-85.md`. That is 8 window jobs, plus 2
for the skater's climb out of the water.

## What was built differently

- **Vault and climb up:** the body keeps a path clear of the box and the edge, and only the pose follows the clip's
  path. On the clip's own path the body hit the box, because the clip's hips pass low over it.
- **Vault:** it lands 1.2 m past the box in Parkour, and 0.9 m for the Walker, who has no more room (engine default:
  0.4 m). The clip needs it.
- **Swing:** he plays the monkey bars hang and leans with the pendulum. With the swing clip his hands were up to 2.4 m
  off the bar.
- **Monkey bars and swing (ANI-86):** the pose hangs from the clip's own hands. The clip kept the hips in place, so the
  shoulders swung out of the arms' reach. IK also aimed from where he was one frame before; it now uses his current place.
- **Body speed:** a moved body took its speed from where the physics had left it, so it stopped every other frame and
  shook by 3 cm on the wall and 20 cm in a vault. It now takes the speed of its path.
- **Skater:** the skate state replaced the climb out of the water with its jump and fall animations, so the climb of
  ANI-56 never showed. It now waits for the climb, and his hands have targets on the edge.
- **Shots:** rendered frame by frame with `build.sh scenario`, not recorded from a window.

## Decisions of the human (2026-12-29)

All three as recommended. They belong to slice b.

1. **The vault when he runs takes about 0.35 s** (today 0.25 s), so he keeps his running speed.
2. **The climb onto a ledge takes 1.2 s** (today 0.7 s) in Parkour, for the Showcase Walker and for the skater's climb
   out of the water. The engine default stays 0.7 s.
3. **The shimmy goes at 0.8 m/s** (today 1.5 m/s) in Parkour.
