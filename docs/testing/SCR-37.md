# SCR-37: module systems run unwrapped; Code/ status and errors

What changed: a project's game module systems are added to the `SystemManager` as themselves, with an error hook
(ECS-56), instead of inside a `GuardedSystem` wrapper. `ProjectModuleHost.status()` reports the module, its build
errors, its systems that failed in Play and the project scripts; `loadErrors` is what must stop a Play.

## Covered by headless tests (run by the agent)

`ProjectModuleHostTest` and `ProjectModuleHostScriptsTest` (real Kotlin compile of a `Code/` module, real Lua host):

- A module system that throws in `update` is disabled (`enabled == false`, `SystemManager.isFailed`), reported once
  with `Code/Game.kt` and the line of the throw, and listed in `status().failedSystems` / `runErrors` until the next
  Play.
- Two module systems order by `runsAfter` naming a module type (`First` runs after `Second`).
- Installing the same module system type twice is a conflict naming `<project>/Code (Play)`.
- Stop Play removes and destroys module systems.
- A failed build followed by a rebuild back to the loaded sources (`Unchanged`) clears `lastErrors`.
- A failing project script is a load error until it is fixed.

## Manual check in the editor (not run by the agent)

1. Open a project with a `Code/` module whose system throws in `update` (e.g. `error("boom")`).
2. Press Play: the console shows one error with `Code/<File>.kt:<line>`, the editor keeps running, other systems run.
3. Stop and Play again: the system runs again (and fails again), one new error.
4. Break `Code/` (a type error), save: the console shows the compile error. Undo the change, save: no error remains,
   the module is unchanged.

`code.status` / `scene.run` use the new API once CLI wires it (NEEDS CLI).
