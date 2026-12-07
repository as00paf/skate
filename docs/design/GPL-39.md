# GPL-39: board sockets and the Skater IK preset (ANI-28 slice f)

## Decisions (lead, 2026-12-07)

1. **Q1: option A.** The deck lock drives the feet while riding, reading the board's `front foot` / `back foot`
   sockets. The `FootIkSystem` change is **ANI-44** (skate-animation); GPL does not touch `FootIkSystem`. The skater gets
   an `IkSetup` with the Skater preset's foot chains disabled and the look goal `landing` set while airborne.
2. **Q2:** the hands wait for the grab trick task: no hand goals now.

## Done

- The skater prefab carries `Skater.skaterIkSetup()`: the Skater preset's chains with the two foot chains off
  (`enabled = false`), so the inspector shows it as Custom. The hand chains stay; with no `grab` / `rail` goal set they
  have no target and keep weight 0.
- `SkateLandingLookSystem` (`game/player/SkateLandingLook.kt`) runs after `SkateStateSystem` and before
  `IkSetupSystem`. While the skater rides the board in the AIR state, it sets the `landing` goal to the point where the
  body's arc, under the scene's physics gravity, comes back down to the height it took off from (`LandingPoint`, pure).
  On the ground or on foot it clears the goal, and the look chain blends out over its ramp. Tests:
  `SkateLandingLookTest`.

- The board prefab (`Skateboard`) has four `IkTarget` children on the deck top: `front foot`, `back foot` (0.2 m either
  side of the centre, the deck lock's default spots), `nose grab` and `tail grab` (0.36 m, on the kicks). They are
  children, so they move with the board in every trick. The foot sockets have the names the Skater preset
  (`IkPreset.SKATER`) targets. Tests: `SkateboardSocketsTest`.

## The question: who drives the feet while riding?

ANI-28 slice f was written before ANI-41 and ANI-42. Since then, `FootIkSystem`'s **deck lock** keeps the feet on the
board while riding. It also does the following:

- the push step (ANI-42): the back foot steps off the deck, plants on the ground and comes back;
- it ignores the board's trick spin (`mountSpin`), so the feet do not turn with a kickflip;
- it adds the rig's ankle height, so the sole rests on the deck, not the ankle bone;
- it rolls the foot to the deck's normal instead of copying a rotation.

The Skater preset's foot chains (`IkSetup`, target `front foot` / `back foot`, `alignRotation`) would drive the same
legs a second time:

1. **Push:** the deck lock moves the back foot to the ground; the chain pulls it back onto the socket.
2. **Walking:** the chains glue the feet to the board, unless the skater controller sets their weight to 0 in every
   on-foot state (and in `bail`, and for the back foot in `push`).
3. **Foot rotation:** `alignRotation` gives the foot bone the socket's rotation. The rig's foot bone axes are not the
   board's, so the feet twist unless each socket's rotation is authored per rig. Generation keeps models as path
   references (GPL-37), so the rig is not known when the board is spawned.
4. **Spin:** the sockets are children of the board root, which turns with the trick spin. The deck lock removes the
   spin; the chains would follow it.

## Questions for the human

1. **Which system drives the feet while riding?**
   - **A (recommended): the deck lock, reading the sockets.** `FootIkSystem` takes its foot spots from the mount's
     `front foot` / `back foot` sockets when the board has them (their position in the board's frame), and falls back
     to `deckFrontFoot` / `deckBackFoot` / `deckHeight` otherwise. Moving a socket in the editor moves that foot. The
     push step, spin handling, ankle height and foot roll keep working. Needs a small ANI change in `FootIkSystem`
     (ANI owns it, ANI-41). The skater also gets an `IkSetup` for the hands (goals `grab` / `rail`) and the look
     (goal `landing`, which gameplay sets while airborne). Its foot chains are turned off (`enabled = false`), so the
     inspector shows the setup as Custom rather than the Skater preset.
   - **B: the Skater preset's foot chains, with the deck lock off.** The skater's `FootIkComponent.deckLock` goes off.
     The controller turns the foot chains down per state (on foot 0, bail 0, push: back foot 0). This loses the push
     step (ANI-42) and needs ANI changes for spin, ankle height and foot roll in `IkSetupBinder`; otherwise the feet
     twist and follow kickflips.
   - **C: both, split by gameplay weights.** The chains drive the feet while riding, and the deck lock only handles
     the push foot (gameplay sets the deck weights). This has the same rotation and spin problems as B, and two
     systems own one foot.
2. **Hands:** no grab or handplant states exist yet (`SkateboardController.grabPressed` is never set). Should the hand
   goals (`grab` → `nose grab` / `tail grab` socket, `rail`) land now as an API with tests only, or wait for the grab
   trick task? *Recommendation: wait for the grab task; land the look at the landing point now.*
