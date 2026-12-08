id: ANI-51
title: Parkour clips still missing: vault, hang, shimmy, drop, step-up, ledge_grab
status: doing
priority: P3
assignee: skate-animation
deps: ANI-48
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (follow-up of ANI-48) source the clips the free Quaternius editions lack (vault, hang, shimmy, drop, step-up, ledge grab), retarget onto James as .skanim with warp windows and IK curves, add them to tools/scripts/quaternius_parkour.py or the chosen pipeline; replaces the placeholders GPL-55/GPL-56 use.
- Done when: each traversal state plays its own clip in the showcase parkour row; golden test updated.
- Source (human, 2026-12-07): Mixamo FBX files in ~/mixamo/parkour/ (16 clips: Braced Hang Drop, Braced Hang Hop Right, Free Hang Hop Left/Right, Freehang Climb, Hanging Idle, Jump To Freehang, JumpDown, Quick Roll To Run, Rope Swinging, Run And Swing, Vault, Vault2, GoodOllieBase, Skateboarding, Skateboarding_pushing). Never commit the raw FBX (Mixamo terms); ship only retargeted .skanim.
- Second batch (human, 2026-12-07) in ~/mixamo/parkour/: StepUp, Climbing Up Wall, Climbing Down Wall, Climbing Ladder, Sprint To Wall Climb.
