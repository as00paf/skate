id: CLI-92
title: Agents can search the asset store and download from it
status: done
priority: P3
assignee: skate-cli
deps: 
note: 
created: 2026-12-30
updated: 2026-12-30
---
- Do: (found in CB-15) skate ops --grep store lists only asset.importStoreAsset, which needs files that are already on disk, so an agent searches the sites by hand; the user docs do not say which stores the editor offers. Add operations that search the stores of the editor's Asset Store window and download a result (GameEngine.md rule 15), with the licence, the author and the page of each result. A result without a clear licence says so.
- Done when: a test against a fake store searches, shows the licence and imports a result with its credit; the kit and docs/cli.md name the stores.
- Not run against the live stores: the lead runs docs/testing/CLI-92.md steps 2 to 4 with the next engine install.
