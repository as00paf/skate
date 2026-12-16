# GPL-96: skate components registered like swim's

The three skate components (`SkateStateComponent`, `SkateComboComponent`, `SkateTrickInputComponent`) are now engine
component types (`ComponentType.SKATE_STATE`, `SKATE_COMBO`, `SKATE_TRICK_INPUT`) in the Serializer's polymorphic
module, like `SwimComponent`. `SkateFeature` no longer registers them through `GameComponents`. Their saved name (the
class name) is unchanged, so existing scenes load as before.

## Steps

1. Open (or create) a project from the Skate template and open **MainScene**.
   Expected: the scene loads with no missing-component warning in the console.
2. Select the skater. Expected: the inspector shows **Skate State**, **Skate Combo** and **Skate Trick Input** with
   their saved values.
3. Select any other object and open **Add Component**. Expected: the three skate components are listed in the
   **Gameplay** group (beside Swim), not in **Game**.
4. Press Play and ride. Expected: skating works as before (push, ollie, a combo).
5. Save the scene, close and reopen the project. Expected: MainScene loads and the skater keeps its components.

## Covered headlessly

- `SkateFeatureTest.SkateComponents_AreEngineTypesLikeSwim_SavedUnderTheirClassName`: type mapping, Add Component
  flag, not in `GameComponents`, saved under the class name and loaded back.
- `MainScenePlayTest`, `SceneSaveDeterminismTest.MainScene_LoadSaveLoadSave_GivesIdenticalBytes`,
  `AddComponentMenuTest` (Gameplay group), `GameComponentsCliTest` (CLI load and MainScene pack).
- `ComponentRegistrationGuardTest`: engine sources register no component through `GameComponents`.

Steps 1-5 need the running editor: not run by the agent.
