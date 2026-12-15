# GPL-85: AiSystem drives the humanoid controller's combat parameters

What changed: an AI character that animates (it has an `Animator`, or a `CharacterAnimationComponent`) now plays the
humanoid controller's combat layers (ANI-57):

- **Aim**: the `aim` bool is on while the AI attacks with a ranged attack; `aimPitch` follows its aim at the target's
  chest (`LocomotionSystem` forwards `PlayerController.aimPitch` after its request).
- **Fire / melee**: one `fire` trigger per shot, one `melee` trigger per melee blow.
- **Hit**: one `hit` trigger per damaging hit while alive.
- **Death**: with no (enabled) `RagdollComponent`, the AI requests the `DEATH` state (the death clip) and drops the aim.
  With a ragdoll it goes limp as before.

The visible part needs enemies whose Animator uses `engine:Animations/humanoid.controller.json` (Animator >
Controller). The Feature Showcase [AI] enemies get it in a samples follow-up (SMP); until then, set it by hand.

## Steps (editor)

1. Open the Feature Showcase, select the [AI] area's guard (Shooter) and, in its Animator, set the Controller to
   `engine:Animations/humanoid.controller.json` if it is not already set. Do the same for the Rusher.
2. Press Play and take control of the Walker. Walk into the guard's view.
3. Expected: once it attacks, the guard raises its pistol (upper body aims while the legs keep their walk or idle),
   its arms pitch up or down as you move above or below it, and each shot kicks the arms (recoil).
4. Shoot or hit the guard (if the Walker has an attack). Expected: it flinches on each hit.
5. Get close to the Rusher. Expected: it punches (melee swing) at each blow, without the pistol aim.
6. Remove (or disable) the guard's Ragdoll component, Play, and kill it. Expected: it plays the death clip instead of
   going limp, and is removed after 5 s as before. With the ragdoll on: it goes limp, as before.

## Covered headless

- `AiSystemTest`: aim bool and `aimPitch` against the attack state, one fire/melee trigger per attack, the hit trigger
  (not when dead or for no damage), the death request without a ragdoll, none with one, and the real humanoid
  controller on James reaching the aim and recoil layers from an attacking AI.
- `LocomotionSystemTest`: `aimPitch` forwarded after the request.

Not run by the agent: steps 1-6 (running GUI).
