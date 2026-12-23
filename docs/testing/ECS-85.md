# ECS-85: a saved scene holds references, not loaded data

What changed: saving a scene that was opened in the editor, or by the CLI, wrote every loaded skeleton into the file,
twice per character. The Feature Showcase went from 3.3 MB to 23.7 MB on its first save. Files now hold the path of a
model, clip, texture or linked material and the values you set. What loading fills in is left out:

| Component | No longer saved |
|---|---|
| Render | the model's bones; the values of a material linked to a `.skmat` file (kept when that file cannot be read) |
| Skeleton | the whole component: it is built when the model loads |
| Animator | the length of each clip |
| Any texture | width, height, depth and channels |
| Prefab instance | overrides that only came from loading, or from fields added to the engine after the prefab was saved |

A large file from before still opens, and gets small at its next save.

## Steps

1. **File > New Project > Feature Showcase**. In Explorer, note the size of `Scenes/FeatureShowcase.scene` (about 3.3 MB).
2. Open the scene. Select **Sun**, change its Y position in **Properties** and press **Ctrl+S**.
   - Expected: the file is still about 3.3 MB.
3. Press **Ctrl+S** again after changing the value back.
   - Expected: the size does not change by more than a few bytes.
4. Close the project and open it again. Go to the Animation, Physics and City areas and press **Play**.
   - Expected: the characters stand and move, the ragdoll falls, and the city has its colours, all as before.
5. Press **Stop**. Select an animated character, press **Ctrl+C** and **Ctrl+V**.
   - Expected: the pasted character is visible at 0, 0, 0. Before, a pasted model stayed invisible until the scene was
     opened again.
6. In the CrashBang project, or a copy of it, open **Bluebird**, change something and save.
   - Expected: `Bluebird.scene` shrinks from about 2.1 MB to 1.5 MB: its materials are saved as links. The sleds and
     riders keep their colours.

## Run by the agent

- `FeatureShowcaseSaveTest` on a new Feature Showcase with its real models: size per component type, the same bytes on a
  second save and after reopening, the same rigs, materials and overrides, the stepped save, and a file with skeletons
  in it.
- Four CrashBang scenes, copied into the build folder, saved twice: the same bytes both times.
- The showcase's two image scenarios on the saved and reopened scene: they match their baselines.
- `docs/testing/EDT-284.jsonl` in the run lane: the editor moved the Sun and saved by itself after a minute, 3.26 MB.

## Not run by the agent

- The steps by hand.
