# CLI-45: `scene.run --clients` runs the game module on every peer

## Setup
1. `skate create NetDemo --dir <dir> --template empty`, then `cd <dir>/NetDemo`.
2. Write `Code/Game.kt`:
   ```kotlin
   package netdemo

   import com.pafoid.skate.engine.core.Engine
   import com.pafoid.skate.engine.ecs.systems.System
   import com.pafoid.skate.engine.modules.EngineHooks
   import com.pafoid.skate.engine.modules.GameModule

   class Hello : System() {
       private var ran = false
       override fun update(dt: Float) {
           if (!ran) println("PASS module system ran")
           ran = true
       }
   }

   object NetDemoGame : GameModule {
       override fun install(engine: Engine, hooks: EngineHooks) {
           println("PASS module installed")
           hooks.system(Hello())
       }
   }
   ```
3. `skate op code.build .`: `ok: true`, `entry: netdemo.NetDemoGame`.

## Run with two clients
1. `skate run . --frames 10 --clients 2` (or `skate op scene.run . --frames 10 --clients 2`).
2. The run passes (`PASS` lines, no `FAIL`) and the output has `PASS module installed` three times and
   `PASS module system ran` three times: once for the host and once for each client. Before CLI-45 each appeared once
   (the host only). (`println` is used because the peers' engine log reaches the console only for errors.)
3. Project scripts (`Code/*.lua`, `Code/*.kts`) and the input timeline still run on the host only.
4. docs/cli.md (`scene.run`) and the kit's `skate-testing` operations reference: the `--clients` description says the game module installs on every
   peer.

## Automated
`CodeOpsTest.SceneRunClients_InstallsTheModuleOnEveryPeer_AndReleasesIt` runs the same scenario headless with engine logs and
checks the `[Host] `, `[Client 1] ` and `[Client 2] ` lines, then that the module is released on every peer afterwards.
