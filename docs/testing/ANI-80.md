# ANI-80: Manual test steps (renaming a clip that an animator controller lists)

A `.controller.json` lists the project clips it brings (its `clips`) by GUID, not by path. Clips named
`engine:Animations/...` stay references. Controllers saved before this change still load, and hold GUIDs once saved.

## 1. Add a clip to a controller

1. Start the editor and create a new project from the **Feature Showcase** template.
2. In the Hierarchy, select `[Animation] Blend tree`. In the Inspector, on its Animator, click **Edit** next to the
   controller: the Animator window opens.
3. Click the `locomotion` state. In **Clip**, under **Project files**, pick `ShowcaseIkWeights`.
4. Click an empty part of the graph: **Clip files** lists `Assets/Animations/ShowcaseIkWeights.skanim`.
5. Click **Save**.

## 2. Rename the clip

1. Keep the Animator window open. In the Project window, open `Assets/Animations`, select `ShowcaseIkWeights.skanim`,
   press **F2** and rename it to `Walk2.skanim`.
2. In the Animator window, **Clip files** now lists `Assets/Animations/Walk2.skanim`, and no problem is shown.
3. Save the scene (**Ctrl+S**), close the project and reopen it.
4. Press **Play**: `[Animation] Blend tree` walks. The Console has no "clip not found" line.

## 3. Exported game

1. Export the project (**File > Export Project**) and start the game: the same character walks.

## Covered by tests (no window)

- `AnimatorAssetRenameTest`: the saved GUIDs, and a renamed clip played after a reopen and from an exported pack.
- `AnimatorRenameShowcaseTest`: a renamed clip of the showcase controller, after a reopen in a headless editor session.
- `AnimatorWindowControllerTest`: a rename while the controller is open in the Animator window.
- `AnimationAudioScriptOpsTest`: the create, edit, save and set controller operations (CLI and MCP).
