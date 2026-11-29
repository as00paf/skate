# PHY-38 — DestructibleComponent inspector: manual test

Needs a **new project** (it ships the `FeatureShowcase` scene). Inspector only: breaking props at runtime is not wired into the scene yet.

1. Create a new project, open `FeatureShowcase` and select `[Physics] Destructible` (brown crate in the Physics area) in the Hierarchy.
2. In the Destructible section, check that all 15 fields have a readable label (no `!!component...!!`) and that hovering each label shows a tooltip.
3. Open **Destruction Mode** and **Fracture Source**: values read Remove / Swap / Shatter and Auto / Pre-fractured / Runtime.
4. Drag **Max Runtime Pieces** below 4 and above 16: it stops at 4 and 16. Drag **Integrity**, **Impact Threshold** or **Break Impulse** below 0: they stop at 0.
5. Click the picker next to **Broken Prefab** (lists Prefabs) and **Fracture Asset** (lists Models). **Fracture Seed** accepts a typed whole number.
6. Switch the editor language to French: labels, tooltips and enum values are translated. Tick **Broken**, save, reopen the scene: it is still ticked.
