id: AST-55
title: CQ: asset store providers, hashing, engine.assets packages, StringTables, SchemaMigrations
status: doing
priority: P1
assignee: skate-assets
deps: 
note: 
created: 2026-12-05
updated: 2026-12-05
---
- Do: (code-quality round 49, human Discord 2026-12-05; GameEngine.md rules 13-14) editor/assetstore/providers: pass Json through constructors instead of companion objects, unify the repeated JSON parsing into one shared helper, extract CatalogPackProvider's classes into their own files; one hashing helper (MD5, SHA-1) used by every MessageDigest caller (AssetStoreService, StagingDownloader, BlenderImporter, TileSources, EngineAssetCopier, EngineDefaultResolver, PackBuilder, NativeExtractor, the script hosts); sub-packages for engine/assets top-level files; move engine/core/StringTables.kt into an assets package; remove SchemaMigrations if it only migrates versions that never shipped (rule 8), else state why it stays; resolve the AssetsManager multiple-animations TODO (or NEEDS ANI).
- Done when: one hashing helper, no MessageDigest elsewhere; providers share the JSON helper; engine/assets root holds only entry points; StringTables moved; assets and assetstore tests green.
