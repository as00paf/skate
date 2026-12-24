# ANI-82: first-person arms and a weapon in hand

In first person you see your own arms on the weapon: at the hip, aiming, firing, reloading, throwing, and as fists with
no weapon. Seen from outside, a character holds its weapon with both hands. Every pose is made in code; there are no
clips and no downloaded assets.

## Setup

1. **File > New Project > FPS arena**. An older project keeps its old scene and its `gun.kts`.
2. Open the scene `Arena` and press **Play**. Click in the viewport.

## Steps

1. Two hands hold the pistol at the bottom right, and it points at the crosshair, not up and to the left. Look up, down
   and around: it stays there.
2. Hold the **right mouse button**: the pistol comes to the middle and its sight sits on the crosshair. The hands stay
   on it. Fire: it kicks back and settles.
3. Fire a few rounds and press **E**: the gun tilts, the left hand leaves it, goes under it for the magazine, pulls down
   and comes back.
4. Press **Q**: the pistol goes down and the rifle comes up, held by the stock wrist and the fore end. Aim, fire and
   reload it as well.
5. Behind the start, along the south wall, walk over the SMG, the sniper rifle, the rocket launcher and the throwables.
   Keys **1** to **4** pick them. Each class is held in its own way.
6. With a frag grenade in hand, fire: the hand throws, comes back empty and brings up the next one.
7. Hold **Shift + W** towards the block in front of the start: while you vault, the arms go down, and come back after.
8. Look at a blue enemy (a Shooter): it holds an SMG, low while it runs and up when it aims at you. When it dies, the gun
   stays in its limp hand.
9. Die (an exploding barrel next to you is the quickest): your arms and gun disappear.

No weapon: stop, select `Player`, empty the **Weapons** list of its **Weapon Holder** and press **Play**. Two fists are
up in front of you.

Feature Showcase, `Weapons` lane: press **T** at `[Weapons] Player` for the same arms. Beside the start
`[Weapons] Pistol guard` and `[Weapons] Rifle guard` hold their weapon low.

With a gamepad (not run by the agent): left trigger aims, right trigger fires, LB changes weapon, X reloads.

## Known limits

- The magazine does not come off the gun, and the bolt and slide do not move.
- During a reload the left hand is held to a point on its way to the magazine and back, not to the front grip.
- The shotgun, SMG, launchers and throwables are simple generated shapes.

![arms](ANI-82/arms.jpg)

The arena with everything merged, SMG above and rocket launcher below, at the hip and aimed:

![merged arena](ANI-82/merged-arena.jpg)
