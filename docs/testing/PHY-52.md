# PHY-52: Destructible and .skfracture inspectors, Break now preview (PHY-29 slice 29f)

You need a model with several mesh parts, for example a Blender Cell Fracture export (`.glb` or `.fbx`) in `Models/`.
Any model with two or more parts works for the inspectors.

## The .skfracture inspector

1. In the Asset Browser's Models tab, right-click the model and choose **Create Fracture Data** (EDT-154). A
   `<model>.skfracture` appears beside it.
2. Select the `.skfracture` in the Project window. Expected in Properties: the file name, the model, the interior
   material, a line "N pieces, A anchored, 0 persistent, … m3 in all", a dark box with the pieces' hulls turning as
   orange wireframes, and a table with one row per piece (part name, volume and hull point count, Anchored, Persistent).
3. Click a piece's name: it turns white in the view. Click it again to clear the highlight.
4. Tick **Persistent** on one piece: it turns blue, and Anchored clears if it was ticked (the two exclude each other).
   Tick **Anchored** on another: it turns grey. Revert and Apply become available.
5. Click **Revert**: the flags go back. Tick them again and click **Apply**. Select another file and come back: the
   flags are kept.
6. Press Ctrl+Z: the file goes back to what it was before Apply (re-select it to see the old flags).

## The Destructible inspector and its preview

1. Place the model in the scene, add a **Destructible** component. Expected under the fields: a **Shatter** section with
   "No fracture asset: pieces would be cut at runtime…", a greyed **Preview Break (hold)** button and
   "Live Debris: no debris system running".
2. Click the picker next to **Fracture Asset**: only `.skfracture` files are offered. Pick the model's one. Expected:
   "N pieces (A anchored, P persistent)." and the button becomes active.
3. Press and hold **Preview Break (hold)**. Expected in the viewport: the pieces' hulls as wireframes (orange, anchored
   grey, persistent blue) fly apart from the model's centre and fall, starting over every 1.5 s while you hold. Release:
   they disappear. The hierarchy and the undo history don't change.
4. Raise **Break Impulse** to 6 and hold the button again: the pieces fly farther. Ctrl+Z puts it back to 2 (one undo
   step per edit).
5. Set **Destruction Mode** to Remove: the section says only Shatter props break into pieces, and the button greys out.

## Not testable yet

- **Break Now** in Play mode and the live debris count need the destruction and debris systems registered (ECS-41).
  Until then Play shows "The game has no destruction system running…" under a greyed Break Now.
- Persistent pieces never expire, but they aren't saved with the scene yet (§9; per-part visibility, REN-32).

Headless coverage: `DestructibleInspectorModelTest`, `FractureFileInspectorTest`, `BreakPreviewTest`, `HullWireTest`,
`DebrisSystemTest.PersistentPieces_FlyOff_ButNeverExpireAndStayOutOfTheBudget`.
