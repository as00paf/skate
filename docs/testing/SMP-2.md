# SMP-2: Feature Showcase [AI] enemies use the humanoid controller

What changed: in the Feature Showcase's `AI` area, `[AI] Patrol guard (Shooter)` and `[AI] Rusher (in its pen)` now
have their Animator's Controller set to `engine:Animations/humanoid.controller.json`. So they play the combat layers
that `AiSystem` drives since GPL-85: aim, recoil, melee, hit and death. The `[AI] Follower` has no attack and keeps its
old controller.

The showcase scene is generated when a project is created: use a **new** project (New Project > Feature Showcase), or
an existing one will still have the old scene.

## Steps (editor)

1. Create a new Feature Showcase project and open its main scene.
2. Select `[AI] Patrol guard (Shooter)`. Expected: its Animator > Controller reads
   `engine:Animations/humanoid.controller.json`. Same for `[AI] Rusher (in its pen)`. `[AI] Follower` is unchanged.
3. Press Play, select the Walker and press **T** to take control. Walk east out of the Animation area onto the AI pad,
   into the guard's view.
4. Expected: once the guard attacks, it raises its pistol (the upper body aims and the legs keep walking or idling),
   its arms pitch up or down as you move above or below it, and each shot kicks its arms (recoil).
5. Hit the guard with G, H or V. Expected: it flinches on each hit.
6. Walk to the Rusher's pen. Expected: it punches (a melee swing) at each blow, without the pistol aim.
7. Kill an enemy. Expected: it goes limp (ragdoll) and is removed after 5 s, as before.
8. Optional: stop Play, remove the guard's Ragdoll component, Play and kill it. Expected: it plays the death clip
   instead of going limp.

## Covered headless

- `FeatureShowcaseAiTest`: the saved showcase scene's guard and Rusher have the humanoid controller path. The Play
  test (bake, patrol, sight, pen) still passes with it.
- `AiSystemTest` (GPL-85): the real humanoid controller on James reaches the aim and recoil layers from an attacking AI.

Not run by the agent: steps 3-8 (running GUI).
