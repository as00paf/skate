# ANI-68: slow walk when the stick is slightly bent

Use a new project (or the Parkour / FPS / Skate templates) so the current engine and controller are used.

1. Open the Parkour template and press Play.
2. Bend a gamepad stick just past the dead zone (about 20%): the character walks slowly and the walk animation plays slowly, feet not sliding.
3. Bend the stick progressively: walk speed and animation rate rise together; past about 65% the character runs.
4. Repeat in the FPS and Skate (on foot) characters.
5. With keyboard keys the character always walks at full walk speed and rate.

Not run by the agent: gamepad stick input (needs hardware); covered by `LocomotionStepTest` and `CharacterAnimationSystemTest`.
