id: SMP-99
title: Retake the two showcase reference pictures from before MSAA (overview, surfaces)
status: blocked
priority: P2
assignee: skate-samples
deps: REN-164
note: waits for REN-164: the new pictures show white lines at the water's edges
created: 2027-01-01
updated: 2027-01-01
---
- Do: found by the integrator at 3ca1b8e74: since REN-162 and REN-163 captures draw with 2 samples, so shots/overview.baselines/frame-0040.png and shots/surfaces.baselines/frame-0040.png of the Feature Showcase no longer match (edges only; the lead looked at the sheets, nothing is missing or moved). Retake both with updateBaselines and look at them.
- Done when: CaptureThenHeadlessGpuTest passes; the two pictures are the only change.
