# EDT-264: Consolidate commands, operations, actions and events (design)

Status: **awaiting design approval** (skate-lead). Design only: no code changes until the lead approves it.

Baseline: master `0171784ca` (round 62a), merged into `agents/cli`. The callers were mapped with `graphify explain` /
`affected`, then checked against the sources with grep. All counts below are from that tree.

## 1. Today: five concepts for "the editor does something"

| Concept | Where | What it is | Size |
|---|---|---|---|
| **Command** | `editor/commands/` (`Command`, `CommandCategory`, `AsyncCommand`, `ExecuteOnlyCommand`, `ExecutionTrackedCommand`, `ReportsFailure`, `KeyedCommand`, `EditsComponentFields`, `CommandNames`, `CompositeCommand`, `SetValueCommand`) | One entry on the undo history: `execute()` / `undo()` plus a display name. | ~127 command classes in 11 area folders, plus 11 contract types |
| **Operation** | `editor/operations/` (`Operation<A>`, `OpKind`, `OpParam`, `OpArgs`, `OpResult`, `OpFailure`, `EditorOperations`, `EditorSession`, `runInEditor` in `SaveOps.kt`) | One thing the editor can do with project data, with typed and JSON arguments. The CLI (`skate op`) and MCP tools are generated from `EditorOperations.all` (TLG-62). An `EDIT` operation builds a Command and runs it through `EditorSession.execute`. | 37 `*Ops` lists |
| **Request event** (`*Action`) | `editor/events/*Action.kt`, plus the `*Requested` classes in `ProjectEvents.kt` and elsewhere | A UI widget publishes `XAction.Foo(...)` on `engine.eventSystem`, and an `XActionHandler` subscribes and does the work. | 174 `*Action` types, ~40 `*Requested` in `ProjectEvents.kt`, 534 `publish(` calls in `editor/` |
| **ActionHandler** | `editor/ui/handlers/` (`EditorActionHandler` + 31 area handlers; `CodeActionHandler`, `VcsActionHandler`, `PlayModeHandler`, `EditorEventHandler` built in `Editor.kt` directly) | Subscribes to request events and runs an operation, a command or inline code. | 37 files, 3,466 lines |
| **Notification event** | `editor/events/*Event*.kt` (`ProjectEvent.Opened`, `CodeEvent.StateChanged`, `LoadingEvent`, `FileSystemEvent`, ...) | Something happened; windows refresh. | ~73 types (mixed with requests in the same sealed classes) |
| **EditorAction** (search) | `editor/search/data/EditorAction.kt`, `ActionSearchProvider` | A search-palette entry: id, label key, keywords, icon, `execute` lambda. Each lambda publishes a request event. | 1 data class, ~25 entries |

There are two more half-concepts: `MenuEntry` (`ui/menus/MenuEntries.kt`), which holds **both** an operation id + args
**and** an `event` lambda for the same click, and `EditorShortcuts` / `EditorInputMappings`, which bind keys to request
events.

### 1.1 How one click travels today

```
widget ──publish(XAction.Foo)──▶ EventSystem ──▶ XActionHandler.init{ subscribe<XAction.Foo> }
                                                      │
                     ┌────────────────────────────────┼─────────────────────────────┐
                     ▼                                ▼                             ▼
     op.runInEditor(session, args)     undoRedo.executeCommand(Cmd)          inline code
     (Currency, Weapon, Quest,         (RenderGraph, Console,                (Project open/create,
      Achievement, Placement, Prefab,   PlayChanges, ComponentField,          loading, dialogs, Vcs
      Transform, InputSettings,         scene tabs in SceneActionHandler,     session, Code module)
      Water, Ocean, PostProcess,        TogglePhysicsDebug, ToggleIkDebug)
      Joint, Vehicle, Audio,
      Environment, KeyBindings, ...)
```

The CLI and MCP skip the first two boxes and call `Operation.invoke` directly. So for a data edit the editor has two
extra hops (event + handler) that the tools do not need, and each hop has its own way of reporting errors.

## 2. Overlaps

1. **Request event + handler duplicate the operation.** In 18 of the 31 area handlers (the EDT-b1 list), the
   subscriber bodies are `op.runInEditor(session, args)` (or the same thing through a local `run` helper, for example
   `CurrencyActionHandler.run`), with at most a little argument mapping. The event class repeats the operation's arguments field by field
   (`EnvironmentAction.SetSunColorRequested` ≈ `LookOps.EnvironmentEdit`). Adding a feature today means writing an
   op, an args class, an event class, a subscriber and a publish call: three of those five steps carry no logic.
2. **Two ways to say "what kind of change".** `CommandCategory {UNDOABLE, EXECUTE_ONLY, ASYNC}`, chosen by marker
   interfaces, and `OpKind {QUERY, EDIT, FILE, ASYNC}`. They describe the same thing at two levels, and nothing checks
   that an `EDIT` op builds an `UNDOABLE` command.
3. **Three failure channels.** `ExecutionTrackedCommand.wasSuccessful()/getFailureReason()`, `ReportsFailure`
   (an error dialog title key), and `OpFailure` / `OpResult.Failed`. `EditorSession.execute` turns the first into the
   third, `runInEditor` logs the third as WARN, and handlers log it again as ERROR (`CurrencyActionHandler.run`).
4. **Three naming schemes for one command.** `Command.getDisplayName()` (English literal), the `command.<Class>`
   string key (`CommandNames.key`), and `KeyedCommand.displayNameKey`. `CommandNames.displayName` tries them in turn.
5. **Three UI entry tables.** `MenuEntries` (operation **and** event), `ActionSearchProvider.actions` (lambdas that
   publish events) and `EditorShortcuts` (keys → events). The same verb ("save scene", "create empty") is declared up
   to three times, with labels resolved three ways.
6. **Requests and notifications share one bus and one naming.** `ProjectEvent` mixes `OpenRequested` (a request,
   one handler) with `Opened` (a notification, many listeners). `ViewportAction` holds 41 types of both kinds.
   Nothing in the type tells a reader which direction a type flows.
7. **Two handler lifecycles.** 34 handlers subscribe in a constructor `init {}`. `ViewportActionHandler`,
   `PlayModeHandler` and `EditorEventHandler` have an explicit `init()` that `Editor` must remember to call. None of
   them unsubscribes (no handler calls `EventSystem.unsubscribe`), so a second `Editor` in one JVM (tests) adds a
   second listener to every request.
8. **Handlers have no standard dependencies.** They take `engine`, or `eventSystem + session`, or
   `eventSystem + undoRedoManager + lambdas`, or 10 lambdas (`CityImportActionHandler`). Some edit data through the
   session (and so through the CLI's code path), others through `undoRedoManager` directly (and so outside it).

## 3. Dead code

| Item | Evidence | Action |
|---|---|---|
| `EditorActionHandler`'s 31 `val` handler fields | Only `sceneActionHandler` is read outside the class (1 use). The other 30 are kept only so their `init {}` subscriptions run. | Delete the aggregator (slice EDT-a). |
| 12 `EnvironmentAction.Set*Requested` + their subscribers in `EnvironmentActionHandler` | Published only by `EnvironmentActionHandlerTest`; no code in `src/main` publishes them. EDT-a confirms which path the Environment panel uses before deleting. | Delete events, subscribers and their test. |
| `CodeEvent.Rebuild` + subscriber in `CodeActionHandler` | Never published. A rebuild runs from the file watcher (`CodeModuleService.requestCompile`) or `code.build`. | Delete. |
| `ViewportAction.RenameComponent` + subscriber in `ViewportActionHandler` | Never published. | Delete. |
| `ViewportAction.TextureApplied` | Published by `ApplyTextureCommand`, no subscriber. | Delete the publish and the type. |
| `ProjectEvent.OpenProjectSucceeded/Failed`, `CreateProjectSucceeded/Failed` | Published by `ProjectActionHandler`. Only `ProjectOpenLoadingTest` subscribes to them. | Keep them only if a window will show them (the result toast). Otherwise delete them, and have the test assert on the session's state. |
| `EditorAction.execute` default `{ /* no-op */ }` | Every entry passes its own lambda. | Make it required (it disappears in EDT-d anyway). |
| `Command.getDisplayName()` literal on every command | Shown only when neither string key exists (`CommandNames.displayName` fallback). | Folded in CLI-b. |

The event survey was done with a script over `src/main` (subscriber with no publisher, publisher with no subscriber).
Its false positives (sealed base classes, `data object`s referenced only through `subscribe<>`) were checked by hand.
EDT-a reruns the survey before it deletes anything.

## 4. Target model: four concepts

```
            ┌──────────────── EditorAction (UI only) ────────────────┐
menus,      │ id, labelKey, icon, keywords, shortcut, enabled(ctx),  │
search,  ──▶│ run(ctx) ─────▶ session.run(op, args)  or a view verb │
shortcuts   └────────────────────────────────────────────────────────┘
                                    │
CLI / MCP ── Operation.invoke ──────┤
                                    ▼
                         Operation (the only verb on project data)
                                    │ EDIT
                                    ▼
                         Command (the undo record, built only by operations)
                                    │ after it runs
                                    ▼
                         Event (notifications only, past tense: Opened, Changed, StateChanged)
```

1. **Operation**: the one way to read or change project data, for the editor, the CLI and MCP alike (TLG-62,
   GameEngine.md rule 15). The editor calls it **directly** with `session.run(op, args)`: there is no event hop and
   no area handler. `runInEditor` moves from `SaveOps.kt` into the framework as `EditorSession.run`, and it is the
   single place where an editor-side failure is reported (logged once, and shown as a toast or error dialog when the
   command was `ReportsFailure`).
2. **Command**: the undo record. Operations build commands; UI code does not. The parity guard already lists the
   commands built outside `editor/operations` (`migrating`, empty today) and the exempt editor-only ones. The
   contract shrinks (CLI-b):
   - `OpKind` decides the kind of change, and the marker interfaces go: `EXECUTE_ONLY` = a `FILE` op,
     `ASYNC` = an `ASYNC` op.
   - One failure channel: `execute()` throws `OpFailure`, or `wasSuccessful` / `failureReason` stay on `Command`
     with defaults. `ReportsFailure` becomes an optional `errorTitleKey`.
   - One name: the `command.<Class>` key, or `labelKey` for a keyed command. `getDisplayName()` goes.
3. **Event**: notifications only, past tense, any number of listeners. Requests are no longer published on the bus.
   Each area's notifications get their own sealed class (`ProjectEvent.Opened`); request types are deleted as their
   area migrates.
4. **EditorAction**: the UI's catalogue of things a person can trigger. One registry, `EditorActions`, holds an id, a
   label key, an icon, search keywords, an optional default shortcut, `enabled(ctx)` and `run(ctx)`. The menus,
   search palette, shortcuts, toolbar buttons and the `editor.menu` operation all read it, which replaces
   `MenuEntries`' operation-plus-event pair, `ActionSearchProvider.actions` and the key→event wiring. An action runs
   an operation (data) or a view verb (show a window, toggle full screen, a debug overlay, switch scene tab). View
   verbs call the view's own service (the window manager, `ViewportFullScreen`), not the bus.

**What remains of the handlers.** Classes that own long-lived state stay, renamed to what they own and with one
lifecycle: `start()` subscribes to notifications, `close()` unsubscribes. They are `PlayModeHandler` →
`PlayModeController`, `CodeActionHandler` → `CodeModuleService` wiring, `VcsActionHandler` (VCS session), project
open/create loading (`ProjectActionHandler`'s `LoadingRunner` flows), and `SceneActionHandler`'s camera memory and
prefetch. `Editor` holds them in one `List<EditorService>` and starts and closes them in order. Every pure-routing
handler is deleted.

**Rules this gives (to guard):**
- Only `editor/operations` constructs a `Command` (outside the parity guard's exempt list).
- No new `*Action` request type and no new `*ActionHandler` (frozen allowlist that shrinks to zero).
- `EditorActions` ids are unique, and every action has a translated label (the existing translation guard).

## 5. Migration slices

Order: dead code first (risk-free), then the framework entry point, then the area migrations (independent, in
parallel), then the UI catalogue, then the command contract. Each area slice deletes its request types and its
handler in the same commit, and runs the area's existing handler tests rewritten as `session.run` tests. Most are
already op tests.

| Slice | Owner | Scope | Depends on |
|---|---|---|---|
| **EDT-a** Dead code | EDT | §3: delete the `EditorActionHandler` fields (keep construction in a list until EDT-c), the 14 unpublished request types and their subscribers, `TextureApplied`, and the test-only project outcome events (or wire them to a toast). Rerun the publish/subscribe survey. | none |
| **CLI-a** Editor entry point | CLI | `EditorSession.run(op, args)` (moves `runInEditor` into the framework, one failure report: log + toast, dialog for `errorTitleKey`), `EditorService` (`start`/`close`). Extend `CliMcpParityGuardTest`: `ActionHandlerAllowlist` (frozen list of the remaining `*ActionHandler` classes and `*Action` request types, with the slice task of each). | none |
| **EDT-b1** Pure-routing areas | EDT | Achievement, Quest, Currency/Shop, Weapon, Placement, Prefab, Transform, InputSettings, Water, Ocean, PostProcess, Joint, Vehicle, Audio, Environment (preset), KeyBindings, AiFiles, ScriptEditor: windows call `session.run`. Delete 18 handlers and their `*Action` files. | CLI-a |
| **EDT-b2** Async/IO areas | EDT | Material, Terrain (keeps `TerrainEditing`), CityImport, EngineAsset, AssetStore, Fracture (calls `FractureOps.generate.bake` and reports outcomes itself): move dialogs and IO hand-off into the window or a small service, and the data edit into `session.run`. An area that needs an op it lacks files `NEEDS <area>` through the lead. | CLI-a |
| **EDT-b3** Scene, Project, Viewport | EDT | The three large handlers (314, 419, 462 lines): data verbs → `session.run`, view verbs → EditorActions (EDT-c), lifecycle → `EditorService`s. ComponentField's `CompositeCommand` and `ApplyTextureCommand` go through `component.set` / an op. | CLI-a, EDT-c |
| **EDT-c** EditorAction registry | EDT | `EditorActions` replaces `MenuEntries`, `ActionSearchProvider.actions` and shortcut→event wiring. `WindowAction`, `PlayModeAction`, `UndoRedoAction` and the view-only part of `ViewportAction` become actions. `editor.menu` (in `EditorAutomationOps`) runs an action by id. Ask CLI to review the op's params. | CLI-a |
| **EDT-d** Events are notifications | EDT | Split the remaining mixed sealed classes (`ProjectEvent`, `ViewportAction`, `CodeEvent`) and rename what is left to past tense. `EditorActionHandler` and `EditorEventHandler` are deleted. The allowlist from CLI-a must be empty. | b1, b2, b3, c |
| **CLI-b** Command contract | CLI | §4.2: drop `CommandCategory` and the marker interfaces in favour of `OpKind`, one failure channel, one name. This is a mechanical bulk edit over ~127 command files in every area. The bulk-edit rules in the agent file apply, and the lead tells the area owners it is coming. | EDT-d (no handler left building commands) |
| **QA-a** Guards | QA | Move the rules of §4 into `guards/` where a source-only check suffices (no `*ActionHandler` outside the allowlist, no request type in `editor/events`, `Command` constructed only in `editor/operations`). | CLI-a |

Area agents (GPL, PHY, ANI, REN, AUD, ...) need to act only if a window verb has no operation yet. EDT-b2/b3 find
those cases and report them as `NEEDS`. The parity guard already proves every routed command has an operation, so
I expect few of them.

### 5.1 EDT-d as built (EDT-270)

- `VcsActionHandler` → `VcsController`, `CodeActionHandler` → `CodeModuleController`: `EditorService`s with
  `start`/`close`, reached through `EditorViews.vcs` and `EditorViews.code`. `EditorActionHandler` and
  `EditorEventHandler` had already gone with the earlier slices.
- `EditorEvent` and `VcsAction` are deleted. `ProjectEvent`, `CodeEvent` and `FileSystemEvent` hold notifications only.
  `ViewportAction` had already gone with EDT-b3.
- `SceneAction` keeps its name (an engine type) but lost its `*Requested` types, `OpenSceneFile` and `OpenCancelled`,
  which nothing published.
- `EditorActionModel.actionHandlers` and `requestTypes` are empty.
- `OpenAnimationClip` and `OpenAnimatorController`, two requests declared outside `editor/events` (where the guard does
  not look), became `EditorViews.animationClips` and `EditorViews.animatorWindow`.
- The survey of §3, rerun over `src/main` of every module: every event type under `editor/` has a publisher and a
  subscriber. **`SceneAction.Saved` has three subscribers (`VcsController`, `TerrainService`, `ScriptingSystem`) and no
  publisher**: `SceneManager` publishes only `SaveFailed`. This was so before EDT-270 and is left for the ECS owner.
  `SceneAction.Renamed` is published (`RenameSceneCommand`) with no subscriber. In the engine,
  `EngineAction.ApplyMappings` has a subscriber (`InputSystem`) and no publisher outside tests. The gameplay, physics,
  asset and cutscene events without an engine subscriber are the API for games' scripts.

### 5.2 CLI-b as built (CLI-54)

- `Command` is the whole contract: `opKind` (default `EDIT`), `labelKey` + `labelArgs` (default `command.<Class>`),
  `errorTitleKey`, `execute`, `undo`, `getTargetName`, `wasSuccessful`, `getFailureReason`, `undoFailure` and
  `getCompletionJob`. `CommandCategory`, `AsyncCommand`, `ExecuteOnlyCommand`, `ExecutionTrackedCommand`,
  `ReportsFailure` and `KeyedCommand` are deleted.
- `opKind` is the command's own: `FILE` leaves no undo step. Some `FILE` operations (saving a config file) still run an
  `EDIT` command, because that save is undoable.
- `AsyncCommand.didCompleteSuccessfully` is `wasSuccessful`. `shouldPushToHistoryOnSuccess` had one override, on a
  command without a completion job, where it was never read.
- Commands whose name was an English literal in Command History got keys in both languages; the English text is the same.
- A failure without a reason still answers "<Command name> failed", with the name taken from the class
  (`CommandNames.logName`).
- `DropsRedo`, `KeepsSceneData`, `KeepsChangedFiles`, `ChangesProjectFiles`, `WritesSceneFile` and
  `EditsComponentFields` stay: they state facts that `OpKind` does not.

## 6. Questions for the human

1. **View-only verbs** (show a window, full screen, debug overlays, scene tabs, Play/Stop):
   - **(a, recommended)** They become EditorActions that call the view's service. The event bus carries
     notifications only, so there is one rule to remember.
   - (b) They stay as request events on the bus, in a closed, guarded list. Less churn (about 60 types), but two
     kinds of event remain.
2. **Tools reach EditorActions?** **(a, recommended)** Yes: `editor.menu` becomes `editor.action <id>` (plus
   `editor.actions` to list them). An agent can then press any button a person can press, from one table.
   (b) No: keep `editor.menu` on menu paths only.
3. **Command contract cleanup (CLI-b)**: **(a, recommended)** Do it last, after EDT-d. It touches every area's
   command files and gives no user-visible gain until the handlers are gone. (b) Do it first, so that new commands
   written during the migration already use the small contract.
4. **Debug toggles on the undo history** (`TogglePhysicsDebugCommand`, `ToggleIkDebugCommand`,
   `SetRenderPassEnabledCommand`, `ClearLogsCommand`): **(a, recommended)** They stop being commands. They are view
   state, like full screen, which already adds no Undo entry. (b) They stay undoable.

## 7. Out of scope

- The engine's `EventSystem` itself (threading, ordering): unchanged.
- Runtime/game input actions (`InputSystem` action maps). The name "action" collides, so the editor's registry is
  called `EditorActions` and lives in `editor/ui/actions`.
- New operations for verbs that have none today, beyond what the migration needs.
