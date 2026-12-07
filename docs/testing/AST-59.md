# AST-59: surface placeholder sounds are engine defaults

`EngineDefaults.Sounds.SURFACES` (= `SurfaceSounds.ALL_PLACEHOLDERS`, 126 clips under `engine:Sounds/Surfaces/`) is
now part of `Sounds.ALL` and so of the engine default catalog: projects get them like the other default sounds,
and exports pack them.

## Human test

No new scene content: the surface sounds themselves are AUD-19's demo. To check this part, export the default
project (File > Export) and run the exported game: walking or rolling on a surface still plays its placeholder
sounds, which needs these clips in the pack.

Automated: `EngineDefaultsSoundsTest` (the list, catalog membership, every file present).
