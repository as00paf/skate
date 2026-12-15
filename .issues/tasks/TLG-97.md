id: TLG-97
title: TLG-86 P1+P4: tools/scripts README and metal_texture move; jar diff into verify-game-jar.sh, delete module-split.py
status: doing
priority: P2
assignee: skate-tooling
deps: 
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: slices P1 and P4 of docs/design/TLG-86.md (approved 2026-12-15): move assets/Textures/sources/generate_metal.py to tools/scripts/metal_texture.py with the standard header, add __pycache__/ to .gitignore, write tools/scripts/README.md (one row per generator); add --diff BEFORE AFTER to tools/scripts/verify-game-jar.sh, delete tools/herdr/module-split.py and module_split_test.py, update docs/testing/TLG-91.md.
- Done when: no .py file under assets/, the README lists every generator, verify-game-jar.sh --diff reproduces the TLG-91 jar diff, module-split.py is gone.
