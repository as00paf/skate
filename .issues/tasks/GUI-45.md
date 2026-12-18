id: GUI-45
title: UiFactory.kindOf(go) replaces TemplateScreens' own marker map
status: doing
priority: P3
assignee: skate-gameui
deps: 
note: 
created: 2026-12-17
updated: 2026-12-18
---
- Do: (SMP-27 nit) add UiFactory.kindOf(go): UiKind? and use it in TemplateScreens so the marker list lives in one place.
- Done when: a test covers kindOf for each screen kind; TemplateScreens has no marker map.
