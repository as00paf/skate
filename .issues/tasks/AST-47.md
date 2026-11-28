id: AST-47
title: Decode scene assets in the background, upload on main
status: doing
priority: P1
assignee: skate-assets
deps: 
note: 
created: 2026-11-28
updated: 2026-11-28
---
- Do: (QA-19 audit, `docs/design/QA-19.md`, rule 10): when a scene opens, collect and decode its models, textures and sounds on a worker through the `AssetLoadService` decode functions; the main step only uploads, in per-frame batches with progress (or move `RenderComponent` and the sky to `requestModel`/`requestTexture` tickets with placeholders). Measured 0.6–0.8 s per new project.
- Done when: Opening the new-project scenes runs no STB or Assimp decode on the main thread (fake-loader test).
