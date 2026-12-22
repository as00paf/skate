id: ANI-80
title: Animator controller files name their clips by GUID
status: doing
priority: P2
assignee: skate-animation
deps: ANI-76
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: (follow-up of ANI-76, AST-99 slice 5) a .controller.json lists its .skanim clips by path, so renaming a clip breaks the controllers that use it although scenes now survive. Save project clips as GUIDs in the controller file (AssetPaths.reference, as MaterialAsset does for textures) and resolve them in every reader: runtime load, controller editor, operations, export and pack. Clips inside a model file, engine: references and generated clips keep working. Rule 8: no migration.
- Done when: a test renames a .skanim used by a controller and the animator still plays it, in the editor and in an exported pack.
