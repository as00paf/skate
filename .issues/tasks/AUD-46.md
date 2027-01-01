id: AUD-46
title: Footstep sounds match the new walk and run
status: doing
priority: P2
assignee: skate-audio
deps: ANI-96
note: 
created: 2027-01-01
updated: 2027-01-01
---
- Do: ANI-96: the run is 4 steps of 2.0 m per second, the walk 2.5 of 1.0 m. maxStrideLength in SurfaceAudio.kt is 1.6 m. Play a footstep when a foot lands (the clip's own contact), not by distance, if that is possible for every rig; else set the strides from the fitted clip.
- Done when: a test that each step of walk and run on Jimbo and James gives one sound within 2 frames of the contact.
