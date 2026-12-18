id: SMP-29
title: TemplateScreens uses UiFactory.kindOf / MARKED_SCREENS (drop its marker map)
status: doing
priority: P3
assignee: skate-samples
deps: GUI-45
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: (GUI-45, on agents/gameui until merged) in TemplateScreens.kt delete the markers map and the PauseMenuComponent, InventoryScreenComponent, ContainerScreenComponent and KClass imports; addTo uses UiFactory.MARKED_SCREENS; holds(node, kind) = node.children.any { UiFactory.kindOf(it) == kind || holds(it, kind) }. Dispatch after GUI-45 is on master.
- Done when: TemplateScreens has no marker map; TemplateScreensTest passes unchanged.
