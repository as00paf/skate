# ANI-33: Parkour IK (vault, stairs, ledge grab, motion warping)

Design note for ANI-28 slice **i**, written after slices b–h landed. **Status: awaiting the human's approval.** No code
is written until it is approved. The slices in §7 then go into the backlog.

## 1. Goal

An on-foot character can **vault** a waist-high obstacle, take **stairs** cleanly, **grab a ledge**, hang, shimmy
along it, climb up or drop. Hands and feet land on the real geometry, not on where the clip happened to put them. The
character must not slide through the obstacle or float above it, and the moves must work for any 3D game, not only the
skate game: a parkour template (TLG-13) uses them too.

Motion warping is the core new piece. It stretches a clip's root motion over a time window so that a contact frame
(the hand plant of a vault, the hands on the edge of a climb) lands on a target found in the world.

## 2. What exists now

| Piece | From | Use here |
|---|---|---|
| `IkTarget`, `IkSetup` chains (LIMB, LOOK), named **goals** (`IkSetup.setGoal`) | ANI-28b, ANI-31 | hands and feet reach goals that gameplay sets from probes |
| Solvers: two-bone with pole and foot roll, pelvis offset (`BoneOffsetConstraint`), FABRIK chain, look spread | ANI-28c | hips toward a wall while hanging; spine lean in a vault |
| Per-state IK weights in the controller | ANI-30 | "hands on" only in the vault, hang and climb states |
| IK weight curves in `.skanim` clips | ANI-32 | a hand only holds its goal during the clip's contact window |
| Edit-mode IK preview, target gizmos, IK debug lines | ANI-31 | authoring and checking the moves without Play |
| `IkProbes`: `groundNormal`, `findLedge` (edge point, wall normal, top normal, edge direction, height, room above), `handPlant` (sphere sweep), `ProbeHold` | PHY-35 | finding vault tops, ledges and wall plants |
| Foot IK on uneven ground: offsets, pelvis drop, foot roll | GPL-40g / ANI-34 | stairs already mostly work |
| On-foot locomotion: `LocomotionComponent` (IDLE, WALK, RUN, TAKEOFF, AIR), `PlayerController`, `CharacterAnimationComponent` | GPL | the moves add states next to these |
| Kinematic bodies (`BodyType.Kinematic`, `BodyFreezer`) | PHY | the body follows the warped path during a move |
| `HumanoidPoseBuilder` procedural poses | ANI | placeholder poses until real clips exist |

What is missing:

- **Root motion at runtime.** Clips play in place. Only the mocap import has a root-motion option, and it bakes the
  root. Nothing extracts a clip's root movement to move the character.
- **IkSetup cannot use the HIPS and CHAIN solvers.** `IkChainKind` has only LIMB and LOOK, although the solvers exist
  (its KDoc says slice c would add them).
- **Traversal detection and actions.** Nothing decides "this is a vault" and drives the move.
- **Clips.** The bundled clips have no vault, climb, hang or shimmy.

## 3. The moves

Heights are above the feet. All thresholds are fields with defaults; these numbers are the defaults.

| Move | Detected by | Contacts (IK goals) | Body |
|---|---|---|---|
| **Step / stairs** (< 0.45 m) | ground probe per foot (exists) | feet on the treads (foot IK) | normal locomotion; the controller steps up |
| **Vault** (0.5–1.2 m, top ≤ 1.0 m deep, ground beyond) | `findLedge` ahead, then a probe past the far edge | one or two hands on the top (`handPlant` down onto it); feet free | warped root: take-off → hand plant on the top → landing beyond |
| **Ledge grab** (1.2–2.3 m, room above for the hands) | `findLedge` with `clearance` | both hands on the edge, half a shoulder width either side of the edge point, aligned to the edge; feet on the wall (`handPlant` forward at knee height) when the wall is there | warped root to the hang pose under the edge, then kinematic, attached to the edge |
| **Shimmy** | while hanging, `findLedge` beside the hands along the edge direction | hands step along the edge | moves along the edge direction; stops at the edge's end |
| **Climb up** | while hanging, room on the top surface (`roomAbove`) | hands stay on the edge, then push; feet land on the top | warped root from the hang to standing on the top |
| **Drop** | input while hanging | hands release (weights ramp to 0) | back to dynamic, falls |

Wall run, free climbing of arbitrary surfaces, and swinging on bars are out of scope (§8).

## 4. Architecture

### 4.1 Root motion (ANI, pure)

- `RootMotion.extract(clip, rootBone, axes)`: the clip's root-bone translation (horizontal, plus vertical for climbs)
  and its yaw, as a delta between two times. Sampling the pose at the same time returns the root at its start
  position, so the pose plays in place and the movement goes to gameplay.
- `Animator.rootMotion` (off by default, saved) and `Animator.consumeRootMotion(): RootDelta` for the frame. When it is
  off, everything works as today.
- The root bone is the humanoid HIPS slot by default, with a name override (the same pattern as `IkSetup`).

### 4.2 Motion warping (ANI, pure)

- **Warp windows** in `.skanim`, next to events and IK curves: `SkWarpWindow(name, start, end, axes = XZ | Y | YAW)`.
  Inside the window, the root motion is scaled and rotated so that the root at `end` reaches the named **warp
  target** that gameplay sets (`Animator.setWarpTarget(name, position, yaw)`). Outside windows, the root motion plays
  as authored.
- `MotionWarp.solve(rootPath, window, target)` returns the per-time correction: a linear spread of the position error
  over the window, eased with smoothstep, with yaw turned the same way. It is pure: path in, path out, unit-tested.
- A window without a target set plays unwarped, so a clip is still usable outside parkour.
- Several windows chain. A vault has "plant" (take-off → hand on the top) then "land" (→ the landing spot).

### 4.3 IkSetup HIPS and CHAIN kinds (ANI)

- `IkChainKind.HIPS` (a `BoneOffsetConstraint` toward a goal: hips against the wall while hanging) and
  `IkChainKind.CHAIN` (FABRIK, n bones: the spine leaning over a vault).
- Wiring only: the solvers, solve order and debug lines exist. The inspector, presets and serialization get the two
  kinds, with EN/FR strings.

### 4.4 Traversal (GPL, engine gameplay, game-agnostic)

- `TraversalSensor` (pure, over `IkProbes`) classifies what is ahead of a moving character into STEP, VAULT, LEDGE or
  NONE, with the contact points. It keeps the last valid result for a few frames (`ProbeHold`), so a flicker does not
  cancel a move.
- `TraversalComponent` (the thresholds, which moves are allowed, the input action) and `TraversalSystem`, a state
  machine: NONE → VAULT / GRAB → HANG ⇄ SHIMMY → CLIMB_UP / DROP → NONE. On entry it:
  1. requests the controller state (`vault`, `ledge_grab`, `hang`, `climb_up`, ...);
  2. sets the warp targets and the IK goals (`leftHand`, `rightHand`, `leftFootWall`, ...);
  3. makes the body kinematic and moves it by the warped root delta each frame;
  4. turns `FootIkComponent` off in the air (it already does while airborne).

  On exit it hands back to the dynamic body and `LocomotionComponent`, keeping the velocity.
- The clip's IK weight curves (ANI-32) give the contact windows. The state's IK weights (ANI-30) keep hands off in
  locomotion states.

### 4.5 Stairs (GPL, with ANI review)

Foot IK already puts feet on treads. What is left:

- **Foot placement lookahead:** for the swing foot, probe where it will land (from the stride length) instead of under
  where it is, so it does not catch the step's nose.
- **Speed and pelvis:** limit the pelvis drop on stairs going down, so the body does not bob.

## 5. Editor (super user-friendly)

- **Animation editor:** a **Warp** row under Events. Drag out a window, name its target, and set the axes in the
  inspector. While a window is selected, the preview draws the clip's root path, with the target end shown as a ghost.
- **TraversalComponent inspector:** the height and depth bands as sliders, with move toggles and tooltips (EN/FR).
- **Debug view** (the IK debug toggle from ANI-31 also shows these): the probed edge, the chosen move's contacts, the
  warp targets, and the warped root path.
- **Showcase:** a parkour course in the Animation area: a box to vault, a wall with a ledge to grab and climb, a
  ledge to shimmy along, and a flight of stairs. Each piece is labelled with what to do.

## 6. Risks

- **Bad warps:** a target far from the authored path stretches the clip visibly. The sensor only accepts targets
  within a band around each clip's authored contact (± 30 % in distance, ± 45° in yaw). Outside it the move is refused.
- **Collisions while kinematic:** the body passes through the obstacle it is vaulting. The move's warped path is
  checked with a shape cast at start, and the move is refused if it would end inside geometry.
- **Clips:** with no real vault or climb clips, the moves look wrong. Procedural poses (`HumanoidPoseBuilder`) can
  prototype the timing until real clips exist (Q6).
- **Root bone choice:** rigs whose motion is on a separate root bone and not the hips need the name override.
- **Networking:** traversal states must replicate like other locomotion states. That is not in these slices; a NET
  follow-up is noted.

## 7. Slices (proposed tasks; IDs to be assigned by the lead)

| Slice | Owner | Content | Deps |
|---|---|---|---|
| **i1** | ANI | Runtime root motion: `RootMotion.extract`, `Animator.rootMotion` / `consumeRootMotion`, root bone by HIPS slot with override; tests. | — |
| **i2** | ANI | Warp windows in `.skanim`, the pure `MotionWarp` solver, `Animator.setWarpTarget`; the Animation editor's Warp row and root-path preview; tests and render test. | i1 |
| **i3** | ANI | `IkChainKind.HIPS` and `CHAIN` in IkSetup (wiring the existing solvers); inspector and EN/FR strings; tests. | — |
| **i4** | GPL | `TraversalSensor` (STEP / VAULT / LEDGE classification over `IkProbes`, with hold) and debug draw; tests with a fake physics backend. | — |
| **i5** | GPL | Vault: `TraversalComponent` and `TraversalSystem` (vault only), kinematic follow of the warped root, hand goals, controller states; tests; showcase box. | i1, i2, i4 |
| **i6** | GPL | Ledge grab, hang, shimmy, climb up, drop; wall feet and hips (HIPS chain); tests; showcase wall and ledge. | i3, i5 |
| **i7** | GPL (ANI reviews) | Stairs: swing-foot lookahead and pelvis limit in foot IK; tests; showcase stairs. | — |
| **i8** | ANI or TLG | Clips: vault, climb up, hang idle, shimmy left and right, drop. Bring them in with warp windows and IK curves authored (per Q6). | i2 |
| **i9** | TLG | The parkour template (TLG-13's parkour demo) built on i5–i7. | i5, i6, i7 |

Order: **i1, i3, i4, i7** can start in parallel; then **i2**, then **i5 → i6**; **i8** whenever clips are available;
**i9** last.

## 8. Out of scope

Wall run, free climbing, bars and swings, full-body IK, physics-based balance and ragdoll recovery, motion matching,
and networked replication of traversal (a NET follow-up after i6).

## 9. Questions for the human

Each question is one decision. My recommended option comes first.

1. **How does the body move during a move?**
   - **A (recommended):** kinematic, following the clip's warped root motion. It is exact and repeatable, and the
     pose and body never disagree.
   - **B:** stay dynamic and drive it with velocities toward the warped path. Collisions stay live, but it drifts and
     needs tuning per move.
2. **Where is root motion used?**
   - **A (recommended):** only while a traversal move plays (`Animator.rootMotion` stays off for locomotion), so
     today's walking and skating are untouched.
   - **B:** for all on-foot locomotion as well. This needs every locomotion clip checked for root motion.
3. **Where do warp windows live?**
   - **A (recommended):** in the `.skanim` clip, next to its events and IK curves, edited in the Animation editor.
     The window belongs to the clip's timing.
   - **B:** in the controller state, edited in the Animator window.
4. **First version's moves?**
   - **A (recommended):** vault, ledge grab with hang, shimmy, climb up and drop, plus the stairs polish.
   - **B:** vault and stairs only, with ledges later.
5. **How is a move triggered?**
   - **A (recommended):** contextual. The jump action near a valid edge vaults or grabs instead of jumping, and
     running into a vaultable box at run speed vaults on its own (a toggle, on by default).
   - **B:** always automatic on approach.
   - **C:** a dedicated "parkour" action.
6. **Where do the clips come from?**
   - **A (recommended):** the same source as the bundled locomotion clips (walking, running, jump, ...), with
     procedural `HumanoidPoseBuilder` poses as placeholders until they are in.
   - **B:** procedural poses only.
   - **C:** the human supplies them.
7. **Where does traversal live?**
   - **A (recommended):** the engine's gameplay layer (`engine/gameplay`, like locomotion), so any 3D game gets it;
     the skate game uses it on foot.
   - **B:** the skate game only.
