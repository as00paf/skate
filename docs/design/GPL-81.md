# GPL-81: skate template control schemes

The human reported on Discord on 2026-12-10 that the skate game's control scheme is still wrong, after GPL-47 and INP-20.
This note covers four things: what we bind today, what the reference games do, what is wrong in ours, and what I
propose. Nothing is implemented until the human approves.

## Current bindings

Source: `game/input/ControlSchemes.kt`, `SkateTrickInput.kt`, `SkateIntent.kt` and `player/SkateStep.kt`. The full
tables are in `docs/controls.md`.

Every scheme shares the following:

- On foot: WASD / left stick walk, Shift / LT run, Space / A jump, E / Y get on or off the board.
- `SkateIntent.read` pushes whenever the steering stick is forward past 0.6. On the keyboard that stick is W. In
  Session and Skater XL it is the front foot.
- `SkateStep` brakes whenever the same stick is back past 0.6, steers with its x and leans on a manual or grind with
  its y.
- The pause menu opens on `ui.cancel`, which is Esc or gamepad **B**.

| | EA Skate (default) | Session | Skater XL | THPS |
|---|---|---|---|---|
| Gamepad push | LT, or left stick up | LT, or left stick up | A, or left stick up | LT, or left stick up |
| Gamepad steer | left stick | left stick (= front foot) | LT / RT | left stick |
| Gamepad brake | left stick back | left stick back (= front foot) | left stick back (= front foot) | left stick back |
| Gamepad manual | LB | LB | LB | LB |
| Gamepad ollie | **A**, or right stick back then up | right stick down, then left stick up | same as Session | A (on press) |
| Gamepad flips | right stick back, then up-left / up-right; half or full circle for the shove-its | right stick down, then left stick up-left / up-right | same as Session | X + left stick direction, on the ground too |
| Keyboard push / steer / brake | Shift or W / A D / S | same | Shift or W / **U O** / S | same as EA Skate |
| Keyboard ollie | Space, or K then I | K then **W** | K then W | Space |
| Keyboard flips | IJKL key sequences (K, I+J …) | K then W+A / W+D | same as Session | J + A/D/S/W |

## Reference games

These are the default Xbox layouts, written from memory. Lines marked (?) are the ones I am least sure of. The human
plays these games and should correct anything wrong.

**EA Skate (Skate 1–3, skate. 2025), flick-it**

- Left stick: steer and lean. In the air: body spin. It never pushes.
- Right stick: every pop. Pull back, then flick forward for an ollie. Flick up-left or up-right for a kickflip or
  heelflip. Rotate it round the bottom for a shove-it, and further for a 360. Push it forward then flick back for a
  nollie.
- A: push (tap again to push again).
- Brake / powerslide: a face button (X or B, ?).
- LT / RT: left-hand and right-hand grabs in the air.
- Manual: right stick held part way down, or up for a nose manual (?). There is no manual button.
- Y: get off and on the board (Skate 2 and later).
- Start: pause. The camera is fixed while riding.

**Session (Skate Sim) and Skater XL, one stick per foot**

- Left stick = left foot, right stick = right foot. For a regular rider, that is front and back.
- Ollie: back foot down (the tail), then front foot up. Flips: the front foot flicks to the side as it comes up.
  Shove-its: the back foot scoops.
- LT / RT: turn (carve). In the air they rotate the body. The sticks never steer.
- A: push. Braking is a button in Skater XL; Session also uses a button or a foot drag (?).
- Manual: one foot held part way, the back for a manual or the front for a nose manual (?). There is no button.
- Stance (regular or goofy) swaps which stick is the front foot.

**Tony Hawk's Pro Skater (1+2 remake), buttons**

- Left stick / D-pad: steer. The skater pushes on his own; holding forward pushes harder (?).
- A: hold to crouch, release to ollie. Holding longer pops higher.
- X + direction: flip, **in the air only**. Left: kickflip. Right: heelflip. Down: pop shove-it. Up: impossible.
  Diagonals: varials.
- B + direction: grab. Y + direction: grind or slide on a rail.
- Manual: D-pad up then down. Nose manual: down then up.
- LB / RB: spin. LT / RT: revert.
- Start: pause.

On PC the keyboard layouts of these games are secondary. None of them makes the keyboard pretend to be a stick through
key sequences.

## What is wrong in ours

1. **The left stick (W on the keyboard) pushes in every scheme.** None of the reference games push with the stick. In
   Session and Skater XL that stick is the front foot, so every pop also pushes, and front foot down brakes.
2. **The front foot steers in Session.** The kickflip flick (front foot up-left) also turns the board left. In both
   reference games the feet only do tricks, and the triggers turn.
3. **EA Skate ollies on A, and A does not push.** In Skate, A is the push and the right stick is the only way to pop.
   LT, which pushes in ours, is a grab there.
4. **THPS flips straight from the ground.** X on the ground pops a kickflip (`jumpPressed = olliePressed || trick`).
   In THPS a flip needs air, so it comes after the ollie. Also, the ollie fires on press instead of on release, so a
   longer hold cannot pop higher.
5. **The keyboard copies the gamepad schemes.** Key sequences such as "K, J, I, L, K" for a 360 shove-it and "K then
   W+A" for a kickflip are hard to perform. Skater XL steers with U / O. Space does not ollie in Session or Skater XL.
6. **B opens the pause menu.** Both reference families use B as a riding button (brake, or a grab in THPS) and pause
   on Start.
7. **Session and Skater XL are near duplicates.** The only differences are push on LT versus A and steering on the
   stick versus the triggers. Number 2 above removes the second difference.

## Proposal

The pause menu offers three schemes. A scheme saved under the old Session or Skater XL id loads as Feet.

| Gamepad | **Flick-it** (EA Skate, default) | **Feet** (Session / Skater XL) | **Buttons** (THPS) |
|---|---|---|---|
| Push | A (hold) | A (hold) | left stick forward (hold) |
| Steer | left stick | LT / RT | left stick / D-pad |
| Brake | X | X | left stick back |
| Ollie | right stick back, then up | right stick down, then left stick up | A: hold to crouch, release to pop |
| Kickflip / heelflip | right stick back, then up-left / up-right | right stick down, then left stick up-left / up-right | X + left / right, in the air |
| Shove-it / 360 | right stick half / full circle from the back | right stick half / full circle from down | X + down / up, in the air |
| Manual | LB (kept: we have no half-stick manual yet, see Q3) | LB | LB |
| Spin | left stick at the pop | LT / RT at the pop | left stick at the pop |
| Get on / off | Y | Y | Y |
| Pause | Start | Start | Start |

The left stick no longer pushes in any scheme. In Feet the sticks are only feet: no steering, pushing or braking.
Lean on a manual or grind comes from the front foot's y.

**Keyboard, the same for every scheme.** A keyboard cannot play two analog feet, so it gets a single button layout.
W: push. S: brake. A / D: steer, and spin at the pop. Space: ollie (hold and release). Ctrl: manual. J + A / D / S / W
in the air: kickflip / heelflip / shove-it / 360 shove-it. E: get on or off. The IJKL flick sequences are removed. The
hint and `docs/controls.md` shrink to one keyboard table.

Code impact, all in `game/input` and `game/player`:

- `ControlSchemes` drops to 3 entries with an id alias for the old ones. Push leaves `SkateIntent` (`stickPush` goes).
- A scheme can stop the stick braking. Feet gets `steerWithAction` back. `FRONT_*` stops feeding `move`.
- THPS flips are accepted only when airborne, and its ollie fires on release.
- Hints and strings are updated (EN + FR).
- New binding tests per scheme × device, updates to `MainSceneControlSchemesTest`, and `docs/testing/GPL-81.md` steps
  on MainScene.

Grabs, grinds on a button, nollie and goofy stance are not in this task. They are new tricks, not bindings.

**Needed from other domains:** moving the in-game pause from B to Start (keeping Esc) is not in my files. It needs
GUI/INP: `UiNavigationActions.CANCEL` is also menu back, so the pause action needs its own binding. Until then, X is
the brake and B stays pause.

## Questions for the human

1. **Schemes:** three schemes (Flick-it, Feet, Buttons), merging Session and Skater XL? *Recommended: yes.* The
   alternative is to keep four, with Session steering on the triggers as well.
2. **Keyboard:** one button layout for every scheme (Space ollie, J + direction flips)? *Recommended: yes.* The
   alternative is to keep the IJKL flick sequences for the stick schemes.
3. **Flick-it manual:** keep LB? *Recommended: keep LB now; a half-pulled right stick manual can come later as a
   tuning option.* The alternative is the half-pulled right stick only, as in Skate.
4. **Pause on Start instead of B,** which frees B for the brake? *Recommended: yes (needs GUI/INP).* The alternative
   is to keep B as pause and brake on X.
5. **The reference mappings above:** anything I remembered wrong, especially the lines marked (?)?

## Decisions (human, 2026-12-13)

1. Three schemes: Flick-it, Feet, Buttons. Yes.
2. One keyboard layout for every scheme (Space ollie, J + direction flips). Yes.
3. Flick-it manual: **not LB**. The half-pulled right stick, as in Skate (back: manual, forward: nose manual). There is
   no manual button on the gamepad in Flick-it. Feet and Buttons keep LB, and the keyboard keeps Ctrl.
4. Pause on Start / Esc, and B is the brake. GUI-34 (skate-gameui) adds the pause action. The brake is bound on B now,
   so until GUI-34 lands, B also opens the pause menu.
5. The (?) reference mappings: go ahead as written and tune after playtesting.
