# AUD-21 manual test: break and crack sounds

Destructible props now sound when they break and when they take a hit that does not break them (PHY-29 §8). The sound comes from the prop's `DestructibleComponent.surface`. `wood`, `glass`, `stone` and `metal` have their own placeholder clips in `assets/Sounds/Destruction/<surface>/` (`break_01..03.wav`, `crack_01..02.wav`). Other keys use the closest of the four: `concrete`, `rock` and `brick` sound like stone, `ice` like glass, `coping` and `steel` like metal, and anything unknown like wood. The clips are synthetic placeholders, made to tell the surfaces apart, not to sound final.

1. In a file browser, open `assets/Sounds/Destruction/`. There are four folders, `wood`, `glass`, `stone` and `metal`, each with three `break_0N.wav` and two `crack_0N.wav`. Play a few in any audio player: wood thuds and splinters, glass tinkles, stone crumbles, metal clangs.
2. Open `FeatureShowcase` and select `[Physics] Destructible`, the brown cube in the physics area. Its `DestructibleComponent` has `surface` = `wood`, `integrity` = `50` and `impactThreshold` = `100`.
3. Press **Play** and skate into the cube at moderate speed. If the hit damages it without breaking it, you hear a short wooden crack from the cube. Light bumps (below about 110 N·s of impact) make no sound.
4. Hit it hard, or keep hitting it, until it breaks. You hear one wooden break sound where it broke, and no crack on that last hit. A harder hit breaks louder.
5. Press **Stop**. In the inspector, set the cube's `surface` to `glass` and press **Play** again. Its cracks and break now sound like glass. Try `metal`, `stone` and `concrete`; `concrete` sounds like stone.
6. Break it and press **Stop** while the break is still ringing. The sound stops at once.
