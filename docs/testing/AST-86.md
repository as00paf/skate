# AST-86: unknown component types load as MissingComponent

A scene that names a component type no class exists for (project code that does not compile, a renamed class) now
loads anyway. The component is kept as a `MissingComponent`, does nothing, and saves back with its JSON unchanged.
Before this change the whole scene failed to load.

No scene content: this is a fallback for broken project code, not a feature with a demo. The inspector label
("Missing type X (fix Code/ to restore)") exists in EN and FR, but the inspector that shows it is EDT-197. The
Feature Showcase demo with real project code is SMP-9.

Covered headlessly by `MissingComponentTest` (load, byte-identical save, object copy, no registered type matches it).

## Steps

1. Open any project in the editor, open the Feature Showcase scene, then close the editor.
2. Back up `<project>/Scenes/FeatureShowcase.scene` (any `.scene` file works).
3. In the file, pick any game object's component that is not its `Transform`, for example a light's, and change its
   `"type"` value to `"com.example.game.Spinner"`. Leave its other fields as they are, and save the file.
4. Open the project and the scene again.
   - Expected: the scene opens without an error. The object is still there, but the changed component has no
     effect (for example, the light is gone).
5. Move any other object a little and save the scene (Ctrl+S). Close the editor.
6. Compare the file with the one from step 3 (for example `git diff --no-index`).
   - Expected: the `com.example.game.Spinner` component is byte for byte as you left it in step 3; only the object
     you moved differs.
7. Restore the backup.

Until EDT-197 lands, the inspector may show the component with its raw fields or a generic name rather than the
"Missing type" label. That is expected.
