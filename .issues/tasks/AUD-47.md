id: AUD-47
title: The sounds of a scene's vehicles are loaded before they first play
status: doing
priority: P2
assignee: skate-audio
deps: 
note: 
created: 2027-01-02
updated: 2027-01-02
---
- Do: found in SMP-100 (docs/testing/SMP-100.md): AudioSystem.startEngineSound copies, opens and decodes the engine, gear-shift and tyre clips on the main thread the first time a car needs them: 17 to 61 ms at GO and 14 to 42 ms about 1.5 s later, around the first gear change. Load them ahead on a worker, with the scene; look whether other first plays (weapons, steps, surfaces) have the same fault.
- Done when: a test that the first engine, gear-shift and tyre sound of a vehicle in a loaded scene decodes nothing on the main thread; in an exported Racing game no frame over 20 ms at GO comes from audio, before and after in the DONE line.
