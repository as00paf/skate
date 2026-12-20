# GPL-86: Achievements system

Status: **approved** 2026-12-19: Q1 per save slot, Q2 one `.achievements` asset per game, Q3 each owner does their slice. Slice 86a is done (GPL-86).

## 1. Goal

A game declares achievements (data), the engine tracks progress, unlocks them, tells the player (toast), keeps them
across runs, and lets scripts report progress. The editor edits the definitions. The Feature Showcase demonstrates it.
Steam achievements (NET) are a later mirror, so unlock events must be a stable seam.

## 2. What exists

| Need | Existing piece |
|---|---|
| Persistence | `GameSaves` + `SaveParticipant` (`assets/save`): a participant writes/reads one `SaveSections.game` section. `ScriptSaveData` is the model. |
| Events | `EventSystem.publish/subscribe` (typed `Event`). |
| Script API | `ScriptBindings` / `ctx.saves` (`scripting/runtime`). |
| Runtime UI | `engine/gameui` canvas and widgets, strings under `assets/Data/strings/game/`. |
| Data assets | `assets/data` definitions with serialization. |

Missing: any definition, progress store, unlock event or notification.

## 3. Design

### 3.1 Definitions (`engine/gameplay/achievements`)
`AchievementDefinition` (a data asset `.achievements`, one file per game, list of entries):
`id` (stable string), `titleKey` / `descriptionKey` (StringManager keys, never literal text), `icon` (asset ref,
optional), `hidden` (description masked until unlocked), `goal` (Int, 1 = one-shot), `stat` (optional counter name
that feeds progress automatically), `points` (Int, optional).

### 3.2 Progress and unlock (`AchievementService`)
- `progress(id): Int`, `isUnlocked(id)`, `report(id, amount = 1)` (adds, clamps to goal), `set(id, value)`, `unlock(id)`.
- Reaching `goal` unlocks once, stamping the time, and publishes `AchievementUnlocked(id)`; progress steps publish
  `AchievementProgressed(id, value, goal)`. Unlocking twice is a no-op (idempotent).
- Unknown ids log a warning once and are ignored.
- Pure Kotlin, no window; owned by `Engine` like other services, created per game from the definitions asset.

### 3.3 Persistence
`AchievementService` is a `SaveParticipant` writing section `achievements` (id → progress, unlockedAt). Reading a
save for definitions that changed drops unknown ids and keeps the rest. Progress is **per save slot** (recommended);
a global profile file (Steam style) is deferred to NET.

### 3.4 Toast
`AchievementToastSystem` listens to `AchievementUnlocked` and shows a queued runtime-UI toast (icon, title, description,
slide in/out, one at a time, configurable duration and anchor). Uses `game/hud` strings. Optional unlock sound by
audio asset ref. An `AchievementListWidget` (runtime UI) shows all achievements for a menu screen.

### 3.5 Script API
`ctx.achievements.report(id, n)`, `.unlock(id)`, `.progress(id)`, `.isUnlocked(id)`, `.onUnlocked { id -> }`.
Kotlin script bindings first; other hosts follow the script API (SCR) generically.

### 3.6 Editor and CLI/MCP (rule 15)
An Achievements window/inspector to add, edit and reorder definitions (all edits are `Command`s), plus a debug
panel to unlock/reset in play mode. Operations `achievements.list/unlock/reset` in the operation framework so CLI/MCP
have parity. All labels and `.tooltip` keys EN+FR.

### 3.7 Showcase (rule 9)
A Feature Showcase room: a few triggers/pickups that call `report`, one counter achievement ("Collect 3 stars") and
one one-shot, plus the list widget, strings under `game/showcase`.

## 4. Slices (each ≤50 files, ≤2 domains)

| Slice | Content | Domains |
|---|---|---|
| 86a | Definitions asset + `AchievementService` + events + save section + unit tests | engine |
| 86b | Script API (`ctx.achievements`) + tests | engine, scripting |
| 86c | Toast system + list widget + strings EN/FR | engine, gameui |
| 86d | Editor window, commands, CLI/MCP ops | editor, cli |
| 86e | Feature Showcase room + docs (user docs, AI kit) | samples |

86b–86e depend on 86a; 86c and 86b are independent of each other.

## 5. Questions for the lead

- Q1: progress per save slot (recommended) or a global profile? 
- Q2: definitions as one `.achievements` asset per game (recommended) or one asset per achievement?
- Q3: slices 86b/86d/86e belong to other agents (scripting, cli, samples): do I dispatch them through you, or do I
  do the engine side only (86a, 86c) and file follow-up tasks?
