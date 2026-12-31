# ANI-91: skate animations worth looking at

**Status: awaiting approval.** A study with two sample clips, a push and a kickflip. The shipped skater is unchanged.

**Watch first:** [kickflip.mp4](ANI-91/kickflip.mp4) (17 s) and [push.mp4](ANI-91/push.mp4) (20 s), filmed in the engine
at normal and quarter speed. To play them yourself: [docs/testing/ANI-91.md](../testing/ANI-91.md).

**In short:** today's clips move only the skater and code turns the board under him, so no foot ever causes anything. In
the samples the board is part of the clip. That is what makes the flick visible, and I propose it for every trick.

## The samples

![Kickflip from the side, the front and close on the feet](ANI-91/kickflip.jpg)

*Kickflip. In the feet rows the front foot rolls onto its edge, drags up the deck, shows its sole as it leaves over the
heel edge, then the ankle snaps straight. The back foot catches first.*

![Push from the side, the front and close on the feet](ANI-91/push.jpg)

*Push. The front foot turns to the nose, the back foot plants beside it, one long stroke, then it returns over the tail.*

Both are keyed by a script (`tools/scripts/skate_clips.py`) on James's skeleton. They are our own work: the reference clips
were only watched, never traced, and no frame of them is in the repo.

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
| `pop` | 0.42 s | Gives the jump its impulse here, not at the press |
| `flick` | pop + 0.13 s | Sound |
| `catch` | pop + 0.47 s | From here a landing counts; before it is a bail (today: 0.40 s) |
| `land` | pop + 0.79 s | The jump's real landing. The time between `catch` and `land` stretches to fit |
| `plant`, `toe_off` | 0.50 s, 0.70 s | Speed is added only between them |

The stretch is needed: a full ollie is in the air for 0.79 s, a short tap for only 0.62 s. It is not built yet, so a tapped
kickflip lands on a small jump in the pose. Going the other way (the game decides, the clip is squeezed to fit) is what
we have now, and it is why feet and board never agree.

**Built for the samples, off for everyone else:**

- A clip can carry a track called `Mount`: the board's place and turn relative to the rider. While it plays it replaces
  the board's coded flip, and the foot lock lets go. It fades in and out with the pose.
- `popDelaySec` on the skater (0 by default) holds the pop back for the crouch. A flip asked meanwhile is taken.
- A trick can have its own clip: `KICKFLIP` in the skater's `animations`.

**Known limits of the samples:**

- The marks are written in the clips but the engine does not read them yet; the test project repeats the numbers.
- On a slope the board tilts and the feet do not follow it.
- A push slides when the board is much slower or faster than 3.75 m/s, so the first push from standing slides.
- A flip asked after the pop still gets the old look: there is no wind-up left to play.

**Goofy:** the same clips, mirrored. The engine can mirror a clip's bones; the `Mount` track has to be mirrored too. No
second set to draw.

**Mongo:** one extra push clip and a skater setting, regular push by default. Goofy mirrors it as well.

**Jimbo:** he has James's bone names, so the clips play on him, but his legs are not the same length and his feet would
miss the deck. The script solves each pose for the skeleton it is given, so we build one set per character.

**Motion capture** would only make sense if you film yourself. It gives good hips and arms, but loses the feet behind the
board, and the feet are the point here. Keys by script are better for tricks.

## Proposed tasks, in order

Each one ends with picture strips checked against the reference sheets. S, M, L are relative sizes.

| # | Task | Owner | Size |
|---|---|---|---|
| 1 | Read the marks, stretch to the landing, feet on slopes, mirror the board track | ANI, GPL for the pop and catch rules | M |
| 2 | Push, start and end of a push, speed match, mongo option; ride, carve lean, foot brake | ANI | M |
| 3 | Crouch while the ollie is held; ollie, kickflip, heelflip | ANI, GPL for the hold | M |
| 4 | Shove-it, 360 shove-it, frontside and backside spins, fakie | ANI | M |
| 5 | Grinds (50-50, 5-0, nosegrind, boardslide) and manuals with lifted wheels and balance | ANI | L |
| 6 | Landings (soft, hard, sketchy) and bails that leave the board | ANI, PHY if he falls as a ragdoll | L |
| 7 | Throw-down and jump on, standing and running; step off | ANI; GPL-152 wires it | S |

The new push and kickflip ship with tasks 2 and 3, together with the clips around them, so old and new poses never mix.

## Questions for the human

1. **Is this the look you want?**
   - Yes, make the rest like this (recommended).
   - Yes, but change something: say what (arms, height of the knees, size of the flick, speed).
   - No.
2. **When does the board leave the ground?** A real pop needs a crouch first.
   - Crouch while you hold the button, pop about 0.15 s after you let go (recommended).
   - Pop the moment you let go, as today: quicker, but a tap shows no crouch.
3. **How does a push speed you up?**
   - In a surge while the foot pushes, then the board rolls (recommended).
   - Evenly while you hold the button, as today: smoother, but the foot does not seem to cause it.
