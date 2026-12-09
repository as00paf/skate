# GPL-79: review of the scripts' forceState hook on the enemy AI

SCR-20 lets a script put an **Enemy AI** in a state (`ai.forceState("chase")`). Reviewed in `AiSystem`:

- The state is entered on the next update, whatever the senses say. Its time restarts at 0, and the brain carries
  on from there (an Investigate with nothing to find gives up after Memory Time).
- Forcing the state it is already in enters it again: a fresh burst in Attack, a new flee point in Flee. No
  `ai.state_changed` event is sent for that.
- Dead cannot be forced, and an enemy whose Health reaches 0 dies even if a state was forced that frame.
- Fixed: a forced **Flee** with no target and no last known position used to run from the world's origin. It now
  stays where it is.
- Fixed: a forced Flee no longer uses up the enemy's own flee: it still flees once when its health falls below
  Flee Health.

There is nothing new to see in the editor; the script API itself is described in `docs/scripting-api.md`.

## Headless checks

`AiSystemTest`:

- `ForceState_EntersTheStateOnTheNextUpdate_ThenTheBrainCarriesOn`;
- `ForcingTheCurrentState_EntersItAgain_WithoutAStateChangeEvent`;
- `DeathWinsOverAForcedState_AndDeadCannotBeForced`;
- `AForcedFlee_RunsFromTheTarget_AndLeavesItsOwnFleeForLater`;
- `AForcedFlee_WithNoThreatKnown_StaysWhereItIs`.

SCR-20's `ScriptAiFacadesTest` and `ScriptNavigationAiTest` still pass.
