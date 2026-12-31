# ANI-91: skate animations worth looking at

**Status: approved by the human on 2026-12-31**, with the changes in [his answers](#answers-from-the-human-2026-12-31). The
tasks are filed: ANI-98 to ANI-104, INP-44 and GPL-160. A study with two sample clips, a push and a kickflip. The shipped
skater is unchanged until ANI-99 and ANI-100.

**Look first at the flick:** [ten frames close up](#the-shoe-and-the-board), then [kickflip.mp4](ANI-91/kickflip.mp4) (17 s) and [push.mp4](ANI-91/push.mp4) (20 s), filmed in the engine
at normal and quarter speed. To play them yourself: [docs/testing/ANI-91.md](../testing/ANI-91.md).

**In short:** today's clips move only the skater and code turns the board under him, so no foot ever causes anything. In
the samples the board is part of the clip. That is what makes the flick visible, and every trick will work that way.

## The samples

![Kickflip from the side, the front and close on the feet](ANI-91/kickflip.jpg)

*Kickflip. In the feet rows the front foot rolls onto its edge, drags up the deck, shows its sole as it leaves over the
heel edge, then the ankle snaps straight. The back foot catches first.*

![Push from the side, the front and close on the feet](ANI-91/push.jpg)

*Push. The front foot turns to the nose, the back foot plants beside it, one long stroke, then it returns over the tail.*

Both are keyed by a script (`tools/scripts/skate_clips.py`) on James's skeleton. They are our own work: the reference clips
were only watched, never traced, and no frame of them is in the repo.

### The shoe and the board

![The flick close up, ten frames from the toe side and ten from the heel side](ANI-91/flick.jpg)

*The flick, every 1/60 s, in the engine: toe side above, heel side below.*

In the first sample the front shoe sank up to 3.4 cm into the board while it dragged up the deck and left it, and the back
shoe 3.0 cm at the catch. The script placed the shoes with 8 points for a sole and a flat deck. Now it uses the shoe's
real skin and the board's real shape, and the keys of the flick and the catch lead the shoes round the edge.

`tools/scripts/skate_clips_overlap.py` measures it in the finished clips, every 1/120 s, against deck, trucks and wheels:

| Clip | Front shoe, deepest | Back shoe, deepest |
|---|---|---|
| Kickflip, crouch to landing | 0.28 cm | 0.18 cm |
| Push | 0.10 cm | 0.49 cm, for an instant as it steps off |
| Ride | 0.06 cm | none |

The shins never touch the board. Every later trick has to pass this check: under 0.5 cm. `push.mp4` and the push strip are
from before this fix; the push changed only by millimetres.

## What real skating does, and what we show today

Real timings come from the reference clips, frame by frame. Pictures of every state today:

![Every skate state today](ANI-91/present.jpg)

| State | Real skating | Today |
|---|---|---|
| Push | Front foot stays over the front bolts, turned to the nose. Back foot plants level with it, pushes for 0.20 to 0.25 s, leaves the ground with a nearly straight leg, trails 0.25 s, returns over the tail. Body leans in, opposite arm forward. About 1.2 s in all | **Mongo:** the front foot pushes. Short steps, no lean, a jump in the pose at every loop |
| Ride | Side-on, feet across the deck, knees soft, small weight shifts | One frozen pose, both feet and the chest to the nose, like on a scooter |
| Carve | Leans into the turn from the ankles | No lean |
| Stop | Foot brake, or tail on the ground | No pose at all |
| Ollie | Deep crouch, tail hits the ground with the nose at about 45°, front foot slides up and levels the board, knees up | No crouch, tail never touches, nose at 22°, no slide, both arms straight ahead |
| Kickflip | As an ollie, then the front foot leaves over the **heel** edge of the nose. Upside down a third of the way through the jump, caught at 0.6, back foot first, nose slightly down | The board turns by itself under still, flat feet. The code moves the foot over the **toe** edge, the wrong one. Caught at once, then hangs |
| Heelflip | The heel pushes out over the toe edge | Same as the kickflip |
| Shove-its | The back foot scoops the tail round | The board turns by itself |
| Fakie | Same stance rolling backward, head turned to the way he goes | The landing swaps the whole pose in 4 frames |
| Grind | Weight over the trucks, knees bent, arms low | Arms out in a T, stiff |
| Manuals | Two wheels up, weight over the tail (or nose), small corrections | **The board stays level, no wheel lifts.** Both look the same |
| Bail | Steps off, runs out or falls; the board shoots away | Stands on the board waving for 1.2 s |
| Get on, get off | Board thrown down ahead, front foot on, first push | The board appears under him in 4 frames; his feet pass through it on the way off |
| Carry | Under the arm or by the trucks | In front of him; GPL-152 is on it |

**Goofy** changes only the names of spins today: he still rides regular.

## How clip, board and game fit together

**The clip leads the trick, physics leads the jump.** Each clip has marks and the game follows them:

| Mark | In the samples | The game |
|---|---|---|
| `crouch` | 0.21 s | The deepest point: he stays here while the stick is pulled back |
| `pop` | 0.42 s | The flick of the stick is the pop: the jump gets its impulse at once and the clip goes on from here |
| `flick` | pop + 0.13 s | Sound |
| `catch` | pop + 0.47 s | From here a landing counts; before it is a bail (today: 0.40 s) |
| `land` | pop + 0.79 s | The jump's real landing. The time between `catch` and `land` stretches to fit |
| `plant`, `toe_off` | 0.50 s, 0.70 s | Speed is added only between them (GPL-160) |

The stretch is needed: a full ollie is in the air for 0.79 s, a short tap for only 0.62 s. It is not built yet, so a tapped
kickflip lands on a small jump in the pose. Going the other way (the game decides, the clip is squeezed to fit) is what
we have now, and it is why feet and board never agree.

**Built for the samples, off for everyone else:**

- A clip can carry a track called `Mount`: the board's place and turn relative to the rider. While it plays it replaces
  the board's coded flip, and the foot lock lets go. It fades in and out with the pose.
- A trick can have its own clip: `KICKFLIP` in the skater's `animations`.

**No delay before the pop.** The samples first had a setting, `popDelaySec`, that held the pop back after a button so that
the crouch could play. It is gone: the crouch now comes from the stick, and in the Buttons scheme from holding the pop
button. The sample is cut at the pop, so `skate_kickflip` starts there and the crouch is `skate_kickflip_crouch`.

For ANI-98 and ANI-100: standing up from the crouch takes 0.2 s in the sample, and the stick is faster than that. It has to
start when the stick leaves the back position, and be quick enough to be done at the flick.

**Known limits of the samples:**

- In the test project he pops without a crouch, as nothing plays the crouch clip yet (ANI-98). The video was filmed with the
  delay still in place, so it shows the whole trick.

- The marks are written in the clips but the engine does not read them yet; the test project repeats the numbers.
- On a slope the board tilts and the feet do not follow it.
- A push slides when the board is much slower or faster than 3.75 m/s, so the first push from standing slides.
- A flip asked after the pop still gets the old look.

**Goofy:** the same clips, mirrored. The engine can mirror a clip's bones; the `Mount` track has to be mirrored too. No
second set to draw.

**Mongo:** one extra push clip and a skater setting, regular push by default. Goofy mirrors it as well.

**Jimbo:** he has James's bone names, so the clips play on him, but his legs are not the same length and his feet would
miss the deck. The script solves each pose for the skeleton it is given, so we build one set per character.

**Motion capture** would only make sense if you film yourself. It gives good hips and arms, but loses the feet behind the
board, and the feet are the point here. Keys by script are better for tricks.

## Tasks, in order

Each one ends with picture strips checked against the reference sheets. S, M, L are relative sizes.

| # | Task | Owner | Size |
|---|---|---|---|
| ANI-98 | Read the marks, stretch to the landing, feet on slopes, mirror the board track | ANI, GPL for the pop and catch rules | M |
| ANI-99 | Push, start and end of a push, speed match, mongo option; ride, carve lean, foot brake | ANI | M |
| ANI-100 | Crouch while the stick is back; ollie, kickflip, heelflip | ANI, INP-44 for the stick | M |
| ANI-101 | Shove-it, 360 shove-it, frontside and backside spins, fakie | ANI | M |
| ANI-102 | Grinds (50-50, 5-0, nosegrind, boardslide) and manuals with lifted wheels and balance | ANI | L |
| ANI-103 | Landings (soft, hard, sketchy) and bails that leave the board | ANI, PHY if he falls as a ragdoll | L |
| ANI-104 | Throw-down and jump on, standing and running; step off | ANI; GPL-152 wires it | S |
| INP-44 | The controls of EA Skate by default, no pop button | INP | |
| GPL-160 | A push gives speed between `plant` and `toe_off`, then the board rolls | GPL | |

The new push and kickflip ship with ANI-99 and ANI-100, together with the clips around them, so old and new poses never mix.

## Answers from the human, 2026-12-31

1. **The look: yes.** "The push animation looks great. The kickflip animation is very good but the flicking shoe of the
   character seems to clip with the skateboard." Fixed, see [The shoe and the board](#the-shoe-and-the-board).
2. **When the board leaves the ground: at the flick, with no button.** The Skate template gets the controls of EA Skate by
   default (INP-44). He crouches while the right stick is pulled back.
3. **How a push speeds you up: in a surge while the foot pushes**, then the board rolls (GPL-160).
