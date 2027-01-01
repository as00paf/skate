id: SMP-99
title: Retake the two showcase reference pictures from before MSAA (overview, surfaces)
status: doing
priority: P2
assignee: skate-render
deps: REN-164
note: 
created: 2027-01-01
updated: 2027-01-01
---
- Do: found by the integrator at 3ca1b8e74: since REN-162 and REN-163 captures draw with 2 samples, so shots/overview.baselines/frame-0040.png and shots/surfaces.baselines/frame-0040.png of the Feature Showcase no longer match (edges only; the lead looked at the sheets, nothing is missing or moved). Retake both with updateBaselines and look at them.
- Done when: CaptureThenHeadlessGpuTest passes; the two pictures are the only change.
- Lead, 2027-01-01: first give '[Animation] Head attachment' in the Feature Showcase BoneAttachment(scale = 0.05): since ANI-107 it is a red ball 1 m in radius (found in REN-164). The orange toy car of GPL-151 is new in the Vehicle area, so the overview may show it. Done by skate-render, which has the context.
