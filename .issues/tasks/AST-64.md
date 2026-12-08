id: AST-64
title: CpuMeshSource.forRegistry accepts absolute paths inside the project (TLG-46)
status: doing
priority: P2
assignee: skate-assets
deps: 
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (NEEDS from TLG-46) CpuMeshSource.forRegistry resolves absolute model paths inside the project, e.g. registry.resolve(AssetPaths.relativize(it, registry.root)); loaded scenes store absolute paths, so today nothing made from a project model shatters at runtime in the editor.
- Done when: a test reads the CPU mesh of a model given by its absolute project path; asset tests green.
