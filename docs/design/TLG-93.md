# TLG-93: Project `Code/` modules and script bindings for the engine hooks

Status: **approved 2026-12-15** (lead: Q1 A, Q2 A; §13 decisions accepted). Slice S8 of [TLG-85](TLG-85.md) §3. Author: skate-scripting. Human decisions
(2026-12-14): games create their own components and systems; the engine hooks get script bindings; users never
need a JDK or Gradle. Measured on `agents/scripting` at `9f12c931b`.

## 1. Summary

A project gets a `Code/` folder. It holds the game's own code, at project level, beside the per-entity scripts in
`Assets/Scripts`:

- **`.kt` files** form the project's **game module**: Kotlin classes (components, systems, rules) compiled in the
  editor's JVM by the embedded Kotlin compiler the script host already ships, loaded in a child class loader, and
  reloaded when they change. The export packs the module as a jar (desktop) or a dex (Android), as
  `PrecompiledScripts` does for scripts today.
- **`.kts`, `.lua`, `.ts` files** are **project scripts**: they run once when the project loads and register hooks
  through a script facade (`ScriptHooks`), with the same behavior in every language.

Both register through one **hook ledger** over the engine's registries (`GameComponents`, `ActionPresets`,
`ItemSets`, `PredictionModels`, `GameOptions`, `SystemManager`, `EventSystem`). The ledger records who registered
what. Unloading or reloading a module or a script releases everything it registered, so user code never writes
cleanup.

Nothing needs a JDK or Gradle: the compiler and the serialization compiler plugin run inside the editor's JVM (only
the Java runtime is needed), and exported games only load classes that were compiled during the export.

## 2. What exists today

| Piece | Where | What it gives this design |
|---|---|---|
| `KotlinScriptHost` | `engine/scripting/host` | embedded compiler (`kotlin-scripting-compiler-embeddable`, which pulls in `kotlin-compiler-embeddable` with `K2JVMCompiler`), compile lock, content-hash caches in memory, in the project and in a shared folder, `ScriptError(path, line, column)` |
| `SharedScriptCache` | same | an API fingerprint (script API class files, Kotlin version, compile options) that misses the cache when the engine changes (SCR-22) |
| `PrecompiledScripts`, `KotlinScriptCooker`, `JvmScriptLoader` | same | pack layout `skate/scripts/<sha>.jar` plus `index.json`, export-time compile, in-memory jar class loader |
| `ScriptDexer` + `D8`, `DexScriptLoader` | `engine-desktop/export/android`, `android/scripts` | jar to dex at Android export, `InMemoryDexClassLoader` in the player |
| `ScriptRuntime` | `engine/scripting/runtime` | async compile, hot reload, an error disables only its own script, `ScriptErrorEvent` sent to the console |
| `GameComponents` | `engine/ecs/components` | runtime component registry; `Serializer` rebuilds its polymorphic module when the registry's `version` changes; `AddableComponents` lists the entries in Add Component |
| `ActionPresets`, `ItemSets` | `engine/gameplay` | have `register`/`unregister` |
| `PredictionModels`, `GameOptions` | `engine/net`, `engine/ui` | have `register` only: **no unregister** |
| `SkateGameplay.register/install` | `game/player` | the shape TLG-85 S1 dissolves. A module's `register`/`install` follows it |

Gaps this design fills: user code cannot add `@Serializable` components (scripts are compiled without the
serialization plugin); nothing tracks who registered a hook; a scene that names a component type that is not
registered cannot load; scripts only see AI, animation and UI engine events (`scriptEventOf` maps 2 of the ~25
`GameplayEvent` types).

## 3. The game module API

Package `com.pafoid.skate.engine.modules` in `:engine-runtime`.

```kotlin
interface GameModule {
    fun register(hooks: GameHooks) {}                      // before any scene loads; types, presets, data
    fun install(engine: Engine, hooks: EngineHooks) {}     // per engine (editor Play, exported game)
}

interface GameHooks {
    fun <T : Component> component(type: KClass<T>, serializer: KSerializer<T>, create: () -> T)
    fun actionPreset(id: String, preset: (ActionMap) -> Unit)
    fun itemSet(id: String, paths: List<String>)
    fun predictionModel(id: String, model: PredictionModel)
}
inline fun <reified T : Component> GameHooks.component(noinline create: () -> T) =
    component(T::class, serializer<T>(), create)

interface EngineHooks {
    fun system(system: System)                         // ordered by its phase / runsAfter / runsBefore
    fun option(option: GameOption)
    fun <E : Event> on(type: KClass<E>, handler: (E) -> Unit)
}
```

A module's `Code/` with one component and one system:

```kotlin
@Serializable
class Spinner(var degreesPerSecond: Float = 90f) : Component()

class SpinnerSystem : System() { /* query Spinner, rotate Transform */ }

object MyGame : GameModule {
    override fun register(hooks: GameHooks) = hooks.component { Spinner() }
    override fun install(engine: Engine, hooks: EngineHooks) = hooks.system(SpinnerSystem())
}
```

Rules:

- **One module per project.** Its entry point is the only non-abstract class or `object` in `Code/` that implements
  `GameModule`. None or more than one is a compile error naming the files. New projects get a `Code/Game.kt` stub
  only when the user adds a first code file (editor *New > Code file*).
- **`HookLedger`** (`engine/modules`) implements both hook interfaces over the real registries, records every
  registration under an owner (the module, or a project script's path), and `release(owner)` undoes it in reverse
  order. A registration whose id or type is already held by the engine or by another owner is refused with an
  error that names both owners. It never silently replaces the other registration, unlike today's
  `ActionPresets.register`. `PredictionModels` and `GameOptions` get `unregister`.
- `register` or `install` that throws rolls back that owner's partial registrations, and the error reaches the
  console.
- The built-in features (skate after TLG-85 S1, swim, traversal) are not modules and do not go through the ledger.

**Visibility (TLG-85 §7 rule 4).** `Code/` compiles against `:engine-runtime` and the libraries it exposes as
`api` (JOML, joml-primitives, kotlinx-coroutines, kotlinx-serialization-json) plus the Kotlin stdlib. Nothing else is
on the compile classpath, so the editor, `:engine-desktop`, LWJGL, libbulletjme, Jolt, ImGui and LuaJ do not
resolve. Kotlin enforces `internal`, because the module has its own module name and gets no `-Xfriend-paths`. After
compiling, a bytecode check scans the module's constant pools and refuses any reference to `com/pafoid/skate/editor/`,
`com/pafoid/skate/templates/`, `org/lwjgl/`, `imgui/`, `com/jme3/` and `org/luaj/`, which reflection or a stray
jar could otherwise reach at run time. (Q1 asks whether the public API should be narrower.)

## 4. Compile pipeline

`ProjectCodeCompiler` (`engine/scripting/modules`, `:engine-runtime` next to the script host, because the CLI and
the editor both use it):

1. **Inputs:** every `Code/**/*.kt`, sorted by relative path. **Key** = SHA-256 of (relative path + content) for
   each file, combined with the `SharedScriptCache` API fingerprint and the serialization plugin version.
2. **Cache:** `.skate/cache/code/<key>.jar` (the hidden folder already ignores `cache/`). A hit loads at once.
3. **Compile** in process with `K2JVMCompiler.exec(collector, Services.EMPTY, args)`:
   `-d <tmp>.jar -module-name game_<project> -jvm-target 17 -no-stdlib -no-reflect -classpath <§3 classpath>
   -jdk-home <java.home> -Xplugin=<serialization plugin jar>`. The JDK home is the running runtime, so jrt-fs
   serves the platform classes and no JDK is needed. It runs under the **same lock** as `KotlinScriptHost`, because
   both drive the embeddable compiler's shared state, and on a background coroutine (rule 10).
4. **Classpath and plugin discovery:** each jar comes from the `CodeSource` of one of its classes (`Engine`,
   `Vector3f`, `Json`, ...). In a Gradle `run` that is a classes folder; in a distribution, a jar. The plugin is the
   new runtime dependency `org.jetbrains.kotlin:kotlin-serialization-compiler-plugin-embeddable:$kotlinVersion`
   (editor and CLI only; the game jar and the APK do not carry it).
5. **Diagnostics:** the `MessageCollector` turns every error into `ScriptError(path, line, column, message)`,
   relative to the project. Warnings go to the log at debug level.
6. **Post-checks:** entry-point discovery (§3) and the forbidden-reference scan. Both report as compile errors.
7. **Output:** `<key>.jar`; older jars in the folder are deleted. A cache hit scans the jar for its entry again
   (cheap: no class loading). `module.json` is only written into the pack, by the export (S10).

Measured (SCR-28, `ProjectCodeCompilerTest`, root test JVM through the build queue): the first compile in a JVM
takes **4.6 s** (compiler warm-up plus the classpath fingerprint walk); after that a two-file module with a
`@Serializable` component compiles in **0.5–0.7 s**, a compile that stops on a type error in **0.1–0.2 s**, and a
cache hit takes **19 ms**. The editor shows a status bar spinner while it compiles. There is no incremental compile
in v1: `Code/` is small, and the whole module recompiles.

## 5. Loading, Play and hot reload

`ProjectModuleHost` (`engine/scripting/modules`) owns the loaded module:

- **Load at project open, not at Play.** This changes TLG-85 §3 ("for Play"). Edit mode needs the module's
  component types to deserialize scenes, to list them in Add Component and to inspect them. So the host compiles or
  loads the module before the first scene opens and calls `register`. `install` (systems, options, event handlers)
  runs per engine, when Play starts, and `release` runs when Play stops, as for scripts. Module systems never run
  in edit mode.
- **Class loader:** `ModuleClassLoader(jarBytes, parent = engine loader)`, the same as `JvmScriptLoader`'s jar
  loader, which moves to a shared `JarBytesClassLoader`. On Android it is an `InMemoryDexClassLoader`. A
  `ModuleLoader` interface (`extension`, `load(bytes)`) mirrors `ScriptLoader`.
- **Unknown component types** (the module failed to compile, or a class was renamed): the scene loads anyway.
  `Serializer` decodes each unknown `type` as a `MissingComponent(typeName, rawJson)`, which saves back with its JSON unchanged,
  shows in the inspector as "Missing type X (fix Code/ to restore)" and is skipped by every system. Rule 8 does not
  apply here: this is not a migration of old content, but the normal state while code has errors.
- **Hot reload** (watcher on `Code/**/*.kt`, 300 ms debounce, off the UI thread):
  1. compile; on failure the **old module keeps running** and the errors go to the console;
  2. on success, between two frames on the main thread: encode every module component of the open scenes to JSON
     with the old serializers, detach them, `release` the old owner, drop the old loader, load the new one, `register`
     (and `install` if playing), then decode the JSON with the new serializers and reattach. Fields that still exist
     keep their values. A component whose type is gone becomes `MissingComponent`;
  3. undo entries that hold old module instances are dropped, and the console says so;
  4. scripts compiled against the module recompile (S9).
  The same steps run in Play (Q2): module components keep their saved fields, and module systems start again from
  their constructors.
- **Leak check:** after a reload, no registry, scene object or ledger entry may reference a class from the old
  loader. A unit test checks this by type, not with `System.gc()`.

**Errors never crash the editor.** `install`, `register` and event handlers are called through the ledger, which
catches `Throwable`. A module `System` is wrapped in a guard: an exception disables that system until the next
reload or Play, and reports a `ScriptError` whose file and line come from the first stack frame loaded by the
module's loader (the class files keep `SourceFile` and line tables). Exported games behave the same: log, disable,
carry on.

As built (S4): `SystemManager` has no error hook, so `ProjectModuleHost` adds each module system wrapped in a
`GuardedSystem` (phase, order and pause flags forwarded) and records it with `HookLedger.track`, which also calls
`destroy()` on release. Two limits follow: `getSystem<ModuleSystem>()` does not find it, and `runsAfter`/`runsBefore`
naming a module system type match nothing. A guard hook in `SystemManager` (ECS) would lift both. The host uses two
ledger owners, `<project>/Code` (register) and `<project>/Code (Play)` (install), on the process-wide
`HookLedger.process`.

## 6. Script bindings for the hooks (project scripts)

Project scripts are the `.kts`, `.lua` and `.ts` files in `Code/`. They run in path order at project load, after the
module's `register`, and they reload when they change, releasing their ledger entries first. The facade is
language-neutral, built only from script API types, so no engine class reaches a script (SCR domain rule):

```kotlin
interface ScriptHooks {                                   // engine/scripting/api
    fun component(type: String, fields: Map<String, Any>): Boolean   // data-only component, see below
    fun system(name: String, requires: List<String>, phase: String = "update",
               update: (ScriptSystemContext, Float) -> Unit): Boolean
    fun actionPreset(id: String, actions: List<ScriptAction>): Boolean  // ScriptAction(id, keys, buttons, axes)
    fun itemSet(id: String, paths: List<String>): Boolean
    fun option(id: String, values: List<String>, default: String, labelKey: String,
               onChange: (String) -> Unit): Boolean
    fun on(event: String, handler: (Any?) -> Unit)                     // engine events, see S8
}
```

- Kotlin: `onRegister { hooks -> ... }` on `SkateScript`. Lua: a global `register(hooks)`. TypeScript: an exported
  `register(hooks)`. `ScriptSystemContext` gives the matching entities as `ScriptEntity` plus `scene`, `time`,
  `input`, `log`, `events`.
- **Script components are data-only.** `component("Coin", mapOf("value" to 1, "spin" to true))` registers a type
  id `script:Coin` backed by one engine class, `ScriptDataComponent(typeId, values)`. Field types are number, bool,
  string, `Vector3f`, entity reference and asset path, inferred from the defaults. They serialize as one map, appear
  in Add Component under *Scripts*, get a generic inspector, and scripts read and write them with
  `entity.data("Coin")["value"]`. Components with behavior or custom serialization belong in `Code/`.
- **Prediction models are `Code/` only.** They must be deterministic Kotlin steps, which the script hosts cannot
  guarantee.
- A failing project script disables only itself and releases its entries. The console shows file and line, as for
  entity scripts.

## 7. Export

- **Desktop:** the export compiles `Code/` (a cache hit in practice) and adds `skate/code/module.jar` and
  `skate/code/module.json` to the pack. **A module compile error stops the export**, unlike script errors, which skip
  only that script, because scenes depend on the module's types. Project scripts are cooked like entity scripts
  (`.kts` precompiled, Lua and TS as sources). The launcher (`engine/launcher` after TLG-85 S5) creates the host
  from the pack and calls `register` before the first scene and `install` after the engine starts.
- **Android:** `ScriptDexer` also dexes `skate/code/module.jar` to `skate/code/module.dex` with the same `D8`, and
  `EngineGame` loads it with a `DexModuleLoader`. A project script in TypeScript stops the Android export, as
  `androidUnsupportedScripts` already does for entity scripts.
- The game jar and the APK carry no compiler. A pack without `module.json` means the project has no module.

## 8. CLI and MCP parity (rule 15)

The same `ProjectCodeCompiler` and `ProjectModuleHost`, through new operations in `editor/operations/CodeOps.kt`,
generated as MCP tools:

| Operation | What |
|---|---|
| `code.build` | compile `Code/` now; returns `{ ok, key, entry, errors[{path,line,column,message}], millis }` |
| `code.status` | the loaded module (key, entry), its registered components, systems, presets, options, and the project scripts with their state and last errors |
| `file.create` (exists) | creates `Code/*.kt` and project scripts; the next `code.build` or the watcher picks them up |

`HeadlessEditorSession` loads the module at project open, as the editor does. `scene.run` fails when the module or a
project script has errors (consistent with SCR-25). `skate op code.build --project X` exits non-zero on errors, so CI
for a game repository needs no Gradle either.

## 9. Engine events for scripts

`ctx.events.on(name)` today receives AI, animation and UI events. S8 maps **every** `GameplayEvent` (inventory,
combat, interaction, swim, `TrickCompleted`, mounts, noise) through a table in `scripting/runtime/GameplayEventBindings.kt`
to its `eventName` and a payload of script types (`GameObject` becomes `ScriptEntity`, `ItemStack` becomes
`{itemId, count}`, vectors are copied). A test fails when a `GameplayEvent` subclass has no mapping. Project scripts
and entity scripts share this bridge, so a game builds its HUD from scripts (TLG-85 §10).

## 10. Slices

Sizes count changed files, main plus test. Every slice has unit tests only (no integration tests). The compile tests
compile a two-file module in a temporary folder, and the shared cache keeps them warm (SCR-22).

| Slice | Task | Owner (review) | What | Files | Deps |
|---|---|---|---|---|---|
| S1 | SCR-28 | SCR (TLG for the build file) | `ProjectCodeCompiler`: K2JVMCompiler in process, classpath and plugin discovery, diagnostics, cache, entry discovery, forbidden-reference scan; new runtime dependency on the serialization plugin (root, CLI and MCP only); measures cold and warm compile times | ~8 | – |
| S2 | SCR-29 | ECS (SCR) | `engine/modules`: `GameModule`, `GameHooks`, `EngineHooks`, `HookLedger`; `unregister` on `PredictionModels` and `GameOptions`; refused duplicates; rollback when an owner fails | ~10 | – |
| S3 | AST-86 | AST (SCR) | `MissingComponent`: unknown component types load, save back unchanged and are skipped by systems | ~6 | – |
| S4 | SCR-31 | SCR (ECS) | `ProjectModuleHost`: class loaders (shared `JarBytesClassLoader`), load at open, install and release around Play, hot reload with the JSON round trip, guarded systems, leak test | ~10 | S1, S2, S3 |
| S5 | CLI-14 | CLI (SCR) | `code.build`, `code.status`, module loading in `HeadlessEditorSession`, `scene.run` fails on module errors, MCP tools, parity guard entries | ~8 | S4 |
| S6 | EDT-197 | EDT (SCR) | Editor: `Code/` in the project browser, *New > Code file* templates (module, component, system), the watcher wired to the host, clickable compile errors, status bar compile state, generic inspector for module components and `ScriptDataComponent`, tooltips, help, EN and FR strings | ~14 | S4 |
| S7 | SCR-32 | SCR (ECS) | Project scripts and `ScriptHooks` in Kotlin, Lua and TypeScript; `ScriptDataComponent` and `entity.data()`; release on reload; API reference regenerated (SCR-25) | ~14 | S2, S3 |
| S8 | SCR-30 | SCR | Every `GameplayEvent` reaches scripts (§9), with the coverage test | ~4 | – |
| S9 | SCR-33 | SCR | Entity and project `.kts` compile against the module: module jar on the script classpath, module loader as the parent, module key in the script cache key | ~5 | S4 |
| S10 | AST-87 | AST (SCR, TLG for the launcher) | Desktop export: module and project scripts into the pack, a module error stops the export, the launcher loads the module | ~7 | S4, TLG-85 S5 |
| S11 | AND-23 | AND (SCR) | Android: `ScriptDexer` dexes the module, `DexModuleLoader`, `EngineGame` loads it; device test with the showcase module | ~6 | S10 |
| S12 | QA-56 | QA | `EngineBoundaryGuardTest` rule 4: the module classpath excludes editor and backends, and a fixture module that imports `editor` fails to build | ~3 | S1, TLG-85 S0 |
| S13 | SMP-9 | SMP (SCR) | Feature Showcase demo (rules 9 and 12): `Code/` with a `Spinner` component and system and a project option, a Lua project script with a `Coin` data component, a HUD text driven by `TrickCompleted` from a script; user doc `docs/user/game-code.md`; `docs/testing` steps | ~8 | S6, S7, S8 |
| S14 | done (lead) | lead | GameEngine.md ownership: SCR owns `engine/modules/**` and `engine/scripting/modules/**` | 1 | S2 |

Order: S1, S2, S3 and S8 in parallel; then S4 and S7; then S5, S6, S9 and S10; then S11, S12 and S13. S8 needs
nothing else and helps the HUD that TLG-85 S2 deletes, so it can go first. CrashBang! (phase 61 step 3) needs S1–S7
and S10 to start writing its own components.

## 11. Risks

| Risk | Mitigation |
|---|---|
| K2JVMCompiler and the scripting compiler disagree when they share one JVM | one compile lock; S1 tests a `.kts` compile after a module compile and the reverse |
| The serialization plugin and the embeddable compiler come from different Kotlin versions | both pinned to `$kotlinVersion`; the plugin version is part of the cache key |
| The old class loader stays alive after a reload (static caches, threads, the event system) | the ledger releases every registration; reload replaces every instance; the S4 test checks references by type |
| A public engine signature names a backend type (Bullet, LWJGL), and user code that calls it fails with "cannot access class" | that is an engine API bug and gets reported against the owner's domain; S1 lists such signatures with a scan |
| A cold compile takes several seconds on first project open | the cache in `.skate/cache/code` makes later opens instant; the compile runs in the background, and scenes still open with `MissingComponent`s until it finishes |
| User code blocks or loops forever on the game thread | same as scripts today: not guarded (it would need a watchdog thread); documented |

## 12. Questions for the human

None open. Decided by the lead (2026-12-15):

- **Q1: A.** `Code/` uses the whole public `:engine-runtime` API, with no backends (§3).
- **Q2: A.** `Code/` changes reload live in Play: components keep their fields, systems restart (§5).

## 13. Decisions for the lead (assumptions until overruled)

- `Code/` holds both the module (`.kt`) and the project scripts (`.kts`, `.lua`, `.ts`); `Assets/Scripts` stays for
  entity scripts.
- The module loads at project open (component types for edit mode); systems run only in Play (§5). This refines
  TLG-85 §3.
- A module compile error stops the export, unlike script errors (§7).
- Script components are data-only, and prediction models are `Code/` only (§6).
- Reloading drops undo entries that hold old module instances (§5).
- No incremental compile and no `Code/` library dependencies (Maven jars) in v1. A game that needs a library files a
  task.
