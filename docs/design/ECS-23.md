# ECS-23 — Prefab overrides (Apply) and prefab edit mode

Status: **approved** by the human 2026-12-06 with the recommended answers (§6) (skate-ecs, 2026-12-06). Source: EDT-106 audit (`docs/design/EDT-106.md`,
PrefabInstance row and `.prefab` row). The audit names the gap but not the edit-scene behaviour; this note fills it.

## 1. What exists (master 6d5ee6d9e)

- `PrefabInstance` marker with `prefabId` and stored `overrides` (`nodePath|Component#n|property` keys).
- `PrefabService`: `createAsset`, `instantiate`, `liveOverrides` (diff of live state vs template), `captureOverrides`,
  `revertOverride`, `update` (rebuild an instance in place from a template, root keeps identity).
- `PrefabLibrary`: project `.prefab` files by id, re-read when a file changes. It does not remember which file an id
  came from.
- Inspector (ECS-28): the overrides list with **Revert** per row, `RevertPrefabOverrideCommand` (undoable).
- Feature Showcase: `[Prefabs] Instance`, an instance of `Assets/Prefabs/ShowcaseCrate.prefab` (id `showcase.crate`)
  with three overrides (name, colour, place). This is where the human tests (rule 12).
- Missing: **Apply** (push an instance's change into the prefab), **edit mode** (double-click a `.prefab` opens it
  in the OS text editor), and any refresh of instances when a prefab changes. Scenes save each instance in full,
  so an instance only follows its prefab when something rebuilds it (today: Revert only).

## 2. Apply

Inspector, per override row: **Apply** next to **Revert**; above the list: **Apply all** and **Revert all**.

- Engine (ECS): `PrefabService.applyOverrides(asset, instance, keys): PrefabAsset` returns a new template with the
  instance's live values for `keys` merged in (pure, no I/O). `PrefabLibrary.fileOf(root, id): File?` so the editor
  knows which file to write.
- Editor: `ApplyPrefabOverridesCommand(file, before: PrefabAsset, after: PrefabAsset, …)`:
  - execute: write `after` with `PrefabStore.save`; capture overrides on every instance of that id in every open
    scene, then `PrefabService.update` each one (its own overrides survive; the applying instance loses the applied
    keys, which now equal the template); resolve models/animations (`SceneManager.resolveReferences`).
  - undo: write `before` back, restore each instance's captured overrides, rebuild again.
  - An instance that overrides the same key keeps its own value (overrides always win over the template).
  - Overrides dropped by a rebuild (`PrefabUpdateResult.droppedOverrides`) are logged as a warning naming the instance.
- Revert all is a `CompositeCommand` of the existing revert (one undo step).

## 3. Prefab edit mode

Double-click a `.prefab` in the Project window (`FileType.PREFAB`) publishes `PrefabAction.OpenEditScene(file)`.

- **A scene tab of its own.** A new `Scene` named `<file name> (Prefab)` is opened next to the others (the existing
  multi-scene tabs). It holds one top-level object: the decoded template (fresh ids, no `PrefabInstance` marker at
  the root). The scene carries a transient `prefabSource: File` (ECS field on `Scene`, never saved) that tells the
  editor this tab is a prefab. Opening the same file twice switches to the open tab.
- **Isolated.** Nothing from other scenes is visible. The stage gets runtime-only lighting (see Q2) so the prefab is
  not black; runtime-only objects are never saved (`isRuntimeOnly`).
- **One root.** The root cannot be deleted or reparented; Create / paste / drop in the hierarchy put new objects under
  the root instead of at top level. Every edit goes through the normal commands, so undo works as in any scene.
- **Play is disabled** on a prefab tab (button greyed, tooltip says why). Systems run in edit mode as in any scene.
- **Save (Ctrl+S)** on a prefab tab writes the `.prefab` (`PrefabService.createAsset(sameId, root)` then
  `PrefabStore.save` to `prefabSource`), never a `.scene`. Save As is disabled. Closing a dirty prefab tab uses the
  existing unsaved-changes prompt. Closing the project saves dirty prefab tabs to their `.prefab` like dirty scenes.
- **After save, open instances follow.** Every instance of the id in the other open scenes is rebuilt with
  `PrefabService.update` (overrides kept, dropped ones warned), and those scenes are marked dirty. See Q3 for undo.
- **Closed scenes** follow on open, see Q1.

## 4. Slices (each one commit, tests first)

- **ECS-23a (engine)**: `applyOverrides`, `PrefabLibrary.fileOf`, `Scene.prefabSource`, `PrefabEditScene` helpers
  (template → stage scene, stage scene → asset), instance refresh on scene open if Q1 = yes. Unit tests: apply one /
  all keys, other instances keep their overrides, round trip template → stage → asset is identical, refresh on open.
- **ECS-23b (editor)**: Apply / Apply all / Revert all buttons and commands; undo/redo tests (file content and
  instance state before/after).
- **ECS-23c (editor)**: edit tab (double-click, one-root guards, Play disabled, Save routing, propagation). Tests on
  the handlers without ImGui. `docs/testing/ECS-23.md` with the Showcase crate: Apply colour, Ctrl+Z; open
  `Prefabs/ShowcaseCrate.prefab`, change scale, save, the Showcase crate follows.

UI strings in the existing translation files (en/fr). skate-editor reviews 23b and 23c (task note).

Out of scope: nested prefab instances inside a prefab (the template strips markers, so a nested instance is saved as a
plain copy, as today). Added and removed children and components were out of scope here; since ECS-94 they are
overrides like the others (keys in `PrefabOverrideKey`), so a rebuild, Apply, Revert, undo and the scene file keep them.

## 5. Questions for the human

1. **Closed scenes and prefab changes.** A scene that is not open when a prefab is edited keeps its old copy.
   - (a) *Recommended:* when a scene opens, rebuild each prefab instance from its current `.prefab` (overrides kept;
     dropped ones warned). Scenes always show the current prefab; the scene is marked dirty only if something changed.
   - (b) Never refresh automatically; add a "Update from prefab" button per instance.
2. **Lighting on the prefab stage.**
   - (a) *Recommended:* a runtime-only neutral sky and sun (not saved into the prefab).
   - (b) Empty stage, the prefab is lit only by what it contains.
3. **Undo after an instance is rebuilt.** Undo commands keep direct references to components. Rebuilding an instance
   (Revert today, Apply and prefab Save with this task) replaces its components, so an older undo entry about that
   instance changes components that are no longer in the scene and does nothing visible. This already happens with
   Revert (ECS-28).
   - (a) *Recommended:* accept it for now and log it as a bug for ECS (undo entries become no-ops, never wrong
     edits); a later task makes commands resolve objects by guid.
   - (b) Clear the undo history whenever a prefab Save or Apply rebuilds instances (safe but loses history).
   - (c) Rebuild without replacing components (copy template values into the existing components); larger change in
     `PrefabService.update`, its own task.

## 6. Decisions (human, 2026-12-06)

1. Q1 (a): when a scene opens, each prefab instance is rebuilt from its current `.prefab`, overrides kept, dropped
   overrides warned; the scene is marked dirty only if an instance changed.
2. Q2 (a): the prefab stage gets a runtime-only neutral sky and sun, never saved into the prefab.
3. Q3 (a): undo entries that point at components replaced by a rebuild stay as no-ops for now; undo by GUID is ECS-34.

### Implementation notes

- To rebuild on open without losing inspector edits, the stored overrides must be current when the scene is saved:
  `SceneManager.saveScene` captures every instance's overrides against its prefab before writing, and each marker
  records the hash of the template it was captured against (`PrefabInstance.templateHash`). On open, an instance
  whose prefab still has that hash is left as it is (nothing to follow). One with no hash (saved before ECS-23) is
  captured against the current template and stamped without a rebuild, so its look never changes on open. Only an
  instance whose prefab changed since its last capture is rebuilt.
