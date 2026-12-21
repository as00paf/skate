id: AST-97
title: Dedup: shared JSON helpers (lenientJson, prettyJson, JsonAccess)
status: doing
priority: P2
assignee: skate-assets
deps: 
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: docs/audit/duplication.md (agents/qa d9ad20a26) §3 slice AST-1: add lenientJson, prettyJson and public JsonObject accessors (from ProviderJson) in engine/assets/serialization (EngineJson.kt, new JsonAccess.kt); migrate own users (GltfReferences, AiProfile, AttributionLedger, AssetsPacker, PackedGuids, PackedGameModule, PrefabStore, SchemaMigrations, MissingComponent).
- Done when: helpers exist with tests, own files migrated, green.
