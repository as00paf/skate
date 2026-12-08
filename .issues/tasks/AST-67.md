id: AST-67
title: AssimpLoader reads glTF baseColorFactor (REN-38)
status: doing
priority: P3
assignee: skate-assets
deps: 
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (NEEDS from REN-38) AssimpLoader reads glTF baseColorFactor into the material colour; the bundled foliage trees render white without it.
- Done when: a test imports a glTF with a baseColorFactor and gets that colour; asset tests green.
