# CLI-31: game text in captures, no .meta in Scenarios/

## Game text in captures (fixed in skate-cli)

Captures (`scene.capture`, `skate test` shots) loaded the engine's game strings from `assets/Data/strings/game`
relative to the working directory, so from a project folder or an installed `skate` the runtime UI showed raw keys
(`showcase.title`). They now load from the engine root (`EngineRoot`), as the exporter does.

1. Create a showcase: `skate create Showcase --dir <dir> --template feature-showcase` (or use an existing one).
2. From the project folder (not the engine checkout): `cd <dir>/Showcase` and
   `skate op scene.capture . --ui true --out shots` (the default scene).
3. Open the PNG in `shots/`: the showcase panel reads "Feature showcase" and "Demo areas", not `showcase.title`.
4. Same with `--language fr` added: "Vitrine des fonctionnalités".

Headless check: `SessionGameStringsTest` (the tables resolve from the engine root; a headless session and a French
capture resolve `showcase.title`).

## No .meta in Scenarios/

Not fixed here: the `.meta` files are written by `AssetRegistry.scan()` (engine-runtime, skate-assets), which every
project open runs (also the editor and the exporter). Requested from AST.

Not run by the agent: no installed `skate` on the agent's machine to run from a project folder; the steps run the
same code path the test covers.
