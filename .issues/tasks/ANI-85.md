id: ANI-85
title: Traversal moves play twice: the clip's own movement is added to the body's
status: doing
priority: P2
assignee: skate-animation
deps: 
note: 
created: 2026-12-29
updated: 2026-12-29
---
- Do: found in ANI-83. In the vault, step up, climb up, wall climb and ladder the root movement of the clip is played in the pose while the body moves as well (root motion is off on the Parkour runner), and climb clips go on playing while he holds still: on the climbing wall the hips go up and down 1.1 m and the hands come off by up to 27 cm. Say in a short note which of the two should move him in each state, and wait for approval: the look of every parkour move changes.
- Done when: a test holds hips and hands still (within 5 cm) while he holds still on the wall and the ladder, and the hips follow the body once in each move; before and after shots of each move.
- Design approved by the lead (docs/design/ANI-85.md, bbab739be): slice a first, then slice b. The three durations (running vault, climb up, shimmy) wait for the human's answer and only touch slice b.
- Human, 2026-12-29: running vault 0.35 s; climb up 1.2 s in Parkour, the Showcase Walker and the skater's climb out (engine default stays 0.7 s); shimmy 0.8 m/s in Parkour.
- 2026-12-29: slice a reviewed and accepted (6c968ea60, agents/animation), not landed: slice b follows, both land together.
