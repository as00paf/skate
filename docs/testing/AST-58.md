# AST-58: engine-wide shared Json

Nothing for the human to test: `engineJson` (`com.pafoid.skate.engine.assets.serialization`) is an internal shared
JSON setting with no visible behaviour, so no scene content is added. `.meta` sidecars, `.skmat` materials and
`terrain.json` now use it with the same settings as before, so they load and save exactly as they did.

Automated: `EngineJsonTest` (pretty print, defaults encoded, unknown keys ignored).
