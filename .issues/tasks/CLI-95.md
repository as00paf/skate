id: CLI-95
title: The Tests window runs scenarios without the project's Code/ (BUG-046)
status: doing
priority: P2
assignee: skate-cli
deps: EDT-378
note: 
created: 2026-12-30
updated: 2026-12-30
---
- Do: Run All on a fresh Feature Showcase fails swim-take-control and weapons-take-control, because the Tests window runs scenarios inside the editor, without the project's compiled Code/. Run the window's scenarios in their own process, the way `skate test` does (lead's decision; not a shared code module with locks). Image checks are then captured and compared too, so remove the no-capture skip of EDT-378 if nothing else uses it. A scenario that crashes must not take the editor down.
- Done when: Run All on a fresh Feature Showcase, seen in a window, shows no failure, image checks included; stopping a run ends its process; BUG-046 is closed in docs/bugs.md.
