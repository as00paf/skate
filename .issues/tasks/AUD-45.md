id: AUD-45
title: A project can replace the engine's surface sounds, and make its own surface files
status: doing
priority: P3
assignee: skate-audio
deps: 
note: 
created: 2026-12-31
updated: 2027-01-01
---
- Do: from CB-17: the copies in a project's Assets/Sounds/Surfaces are ignored (silent WAVs in Surfaces/snow change nothing in scene Bluebird: the engine's snow is still heard), so a game cannot replace rolling, sliding and landing sounds; it worked around it with a SurfaceZone over each run. Find out why the project's copies lose, fix it. The skate-audio skill names .sksurface files but not how to make one: document it, with the operation that creates it.
- Done when: a test with a project copy hears the project's file; skill and docs say how to replace, silence and create a surface.
