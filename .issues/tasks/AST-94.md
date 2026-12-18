id: AST-94
title: AssetRegistry.scan skips the project's Scenarios/ folder
status: doing
priority: P2
assignee: skate-assets
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (CLI-31) scan walk and isScannedFile skip the project root's Scenarios/ like Builds/, so scenario files and baselines get no .meta and stay out of exports.
- Done when: a test scans a project with Scenarios/ and finds no .meta there and no scenario files in the pack.
