id: TLG-32
title: Feature Showcase: Victor Mono sample overlaps the widget list
status: doing
priority: P2
assignee: skate-tooling
deps: 
note: 
created: 2026-12-05
updated: 2026-12-05
---
- Do: (human 2026-12-05, PR #99): the GUI-25 Victor Mono sample line still overlaps the List widget in the showcase widget panel, even after the integrator moved it to y -360. Lay the panel out so no widget overlaps at the reference resolution and others. Base on integration/48c-2.
- Done when: Font sample and list don't overlap in Play; FeatureShowcaseTest asserts the panel's widget rects don't intersect.
