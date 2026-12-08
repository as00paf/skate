# AST-69: exports pack the swim sounds

`EngineDefaults.Sounds.SWIM` (= `SwimSounds.ALL`: the three `engine:Sounds/Water/stroke_*` clips and
`engine:Sounds/Swim/` underwater ambience, two gasps and the heartbeat) is part of `Sounds.ALL`, so of the engine
default catalog. A scene or prefab with a `SwimComponent` brings them into the pack, like water brings its sounds.

## Human test

1. Open a project whose scene has a player with a Swim component and some water deep enough to swim in.
2. Export it (File > Export) and run the exported game.
3. Swim: the strokes, the underwater ambience when diving, the heartbeat when breath runs low and the gasp when
   surfacing all play, as they do in the editor. Before this change they were silent in the exported game.

Automated: `SwimPackingTest` (catalog membership, every file present, a swimmer's scene packs the clips, a scene
without one does not).
