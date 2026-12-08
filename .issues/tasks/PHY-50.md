id: PHY-50
title: RuntimeFracture speed pass (PHY-29 29l)
status: doing
priority: P3
assignee: skate-physics
deps: 
note: 
created: 2026-12-07
updated: 2026-12-08
---
- Do: (PHY-29 29l measured 6.5 ms best / 14 ms median against the 4 ms target; lead accepted it for now since it runs on a worker within the 100 ms fallback) reduce the work: share each cutting plane between neighbouring pieces, or build cut faces per piece and drop triangles outside it early (options recorded in docs/design/PHY-29.md).
- Done when: the benchmark median is under 4 ms on the build host, output still byte-identical; physics tests green.
