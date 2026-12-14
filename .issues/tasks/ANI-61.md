id: ANI-61
title: Review AND-20's Animation and SkeletonComponent changes (channel grouping, per-skeleton bone binding)
status: doing
priority: P1
assignee: skate-animation
deps: 
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (AND-20 NEEDS ANI) review agents/android commit c9d0c7859.
- Done when: approve or a list of required changes.
- Review verdict: code correct; required: unit test in AnimationUpdateTest for per-skeleton bone binding (one clip on two skeletons with different bone indices; rebinding after skeleton.bones[i] is replaced). Lead: skate-animation adds it on agents/animation after merging agents/android.
