id: GUI-37
title: UI inspector: @Range bounds and @AssetRef pickers for UI components
status: doing
priority: P3
assignee: skate-gameui
deps: QA-21
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (QA-21 NEEDS GUI) @Range lower bounds on fontSize, referenceWidth/referenceHeight, width/height, itemHeight; draw @AssetRef pickers in the UI inspector and annotate UIImageComponent.texturePath and UITextComponent.fontPath; then delete their pendingGaps lines in ComponentInspectorWidgetTest (QA-21).
- Done when: ComponentInspectorWidgetTest has no GUI pendingGaps line and passes.
