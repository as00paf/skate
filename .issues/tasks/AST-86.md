id: AST-86
title: TLG-93 S3: MissingComponent for unknown component types
status: doing
priority: P1
assignee: skate-assets
deps: 
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: slice S3 of docs/design/TLG-93.md (approved 2026-12-15: Q1 A whole public :engine-runtime API, Q2 A live reload in Play; §13 lead decisions accepted): Serializer decodes an unknown component type as MissingComponent(typeName, rawJson), saves it back unchanged; systems skip it; the inspector label string.
- Done when: a scene with an unknown type loads, saves byte-identical JSON for it, and no system sees it; tests.
