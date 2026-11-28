id: REN-50
title: Light, environment, render and sprite inspector gaps
status: doing
priority: P1
assignee: skate-render
deps: 
note: 
created: 2026-11-28
updated: 2026-11-28
---
- Do: (QA-20 gap, docs/design/QA-20.md) `DirectionalLightComponent.lightSpaceMatrix` becomes `@Transient`; `EnvironmentComponent.skyTexture` needs an asset picker; `RenderComponent.model` tooltip and `materialPath` label/tooltip; `SpriteRenderer.sprite` label/tooltip.
- Done when: every listed field is shown, editable with the right widget and range, tooltipped and translated (EN+FR); its entries leave `src/test/resources/architecture/component-inspector-allowlist.txt`; tests.
