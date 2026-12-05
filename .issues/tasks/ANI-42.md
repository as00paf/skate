id: ANI-42
title: Pushing: the push foot leaves the deck and plants on the ground
status: doing
priority: P1
assignee: skate-animation
deps: 
note: 
created: 2026-12-05
updated: 2026-12-05
---
- Do: (human 2026-12-05, PR #99): with the ANI-41 deck lock, the skater's back foot stays on the board while pushing, which makes no sense. During a push the push foot must release the deck lock, follow the push animation, plant on the ground (ground raycast target) and return to the deck; the front foot stays locked. Expose the push phase or foot weight API that gameplay drives. Base on integration/48c-2.
- Done when: Push foot reaches the ground during the push and goes back to the deck after; front foot stays on the deck; tests on the IK weights and targets per phase. Gameplay wiring is a separate GPL task if the API needs a call from the controller.
