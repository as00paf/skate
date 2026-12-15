id: AST-85
title: TLG-86 P2+P3: name metal_texture.py in EngineDefaults; delete split_james.py
status: doing
priority: P2
assignee: skate-assets
deps: TLG-97
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: slices P2 and P3 of docs/design/TLG-86.md (approved 2026-12-15): the EngineDefaults KDoc for metal.png names tools/scripts/metal_texture.py; delete tools/scripts/split_james.py and point docs/testing/AST-66.md at the removing commit for reproduction.
- Done when: both edits are committed and JamesBodyPartsTest still passes.
- TLG-97 NEEDS AST: also remove the split_james.py row from tools/scripts/README.md.
