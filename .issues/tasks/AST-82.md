id: AST-82
title: Texture cook cache keyed on source bytes and cooking-relevant import settings; parallel cooking
status: doing
priority: P2
assignee: skate-assets
deps: 
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: (EDT-186 NEEDS AST) key CookCache.contentKey / AssetsPacker on the source bytes plus only the import settings that affect cooking (not the GUID or copied-source bookkeeping); consider cooking textures in parallel. Exports are 29 of ProjectLifecycleEndToEndTest's 38 s and most of the AST export tests.
- Done when: re-export of an unchanged project with new GUIDs hits the cache; ProjectLifecycleEndToEndTest time before/after in the result.
