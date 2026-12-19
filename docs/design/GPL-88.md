# GPL-88: Quest system

Status: **approved** 2026-12-19: Q1 per save slot, Q2 one `.quests` asset per game, Q3 rewards as data read by game code through events, Q4 the lead files the other-domain slices. Slice 88a and the core of 88c (`QuestJournal`) are done.

## 1. Goal

A game declares quests (data) made of objectives. The engine tracks quest state and objective progress, tells the player
(toast and journal), keeps it across runs, and lets scripts start quests and report progress. The editor edits the
definitions. The Feature Showcase demonstrates it. It mirrors the achievements design (GPL-86) so both share patterns.

## 2. What exists

| Need | Existing piece |
|---|---|
| Persistence | `GameSaves` + `SaveParticipant`; `AchievementService` is the model (one `SaveSections.game` section). |
| Events | `EventSystem.publish/subscribe`, `GameplayEvent`. |
| Counters | `StatSet` (GPL-87) and `AchievementService.addStat`. |
| Script API | `ScriptBindings` / `ctx.saves`. |
| Runtime UI | `engine/gameui` canvas and widgets, strings under `assets/Data/strings/game/`. |

Missing: quest definitions, quest state, objectives, journal.

## 3. Design

### 3.1 Definitions (`engine/gameplay/quests`)
`QuestSet` is the `.quests` asset, one per game. `QuestDefinition`: `id`, `titleKey`, `descriptionKey`, `objectives`,
`ordered` (objectives unlock one after another; default true), `requires` (quest ids that must be completed first),
`autoStart`, `hidden` (kept out of the journal until started), `rewards` (list of `{kind, id, amount}` read by game
code, e.g. a stat or a currency, applied through an event, not by the quest service).
`ObjectiveDefinition`: `id`, `descriptionKey`, `goal` (Int, 1 = one-shot), `stat` (optional counter name that feeds
progress), `optional`, `hidden`.
Validation: unique non-blank ids, `goal >= 1`, `requires` references exist, no requirement cycle.

### 3.2 State (`QuestService`)
Quest state is `LOCKED` (requirements unmet), `AVAILABLE`, `ACTIVE`, `COMPLETED` or `FAILED`.
- `start(id)`, `fail(id)`, `abandon(id)` (back to AVAILABLE, progress cleared), `reset(id?)`.
- `report(questId, objectiveId, amount = 1)`, `complete(questId, objectiveId)`, `addStat(stat, amount)` (feeds every
  active objective bound to that stat).
- In an ordered quest only the first unfinished objective accepts progress. When every non-optional objective is done
  the quest completes, then locked quests whose requirements are now met become AVAILABLE (and `autoStart` ones start).
- Events: `QuestStarted`, `QuestObjectiveProgressed(quest, objective, value, goal)`, `QuestObjectiveCompleted`,
  `QuestCompleted`, `QuestFailed`. Completion and unlock are idempotent. Unknown ids warn once and are ignored.
- Pure Kotlin, owned by `Engine` (`engine.quests`), no window.

### 3.3 Persistence
`QuestService` is a `SaveParticipant` writing section `quests` (quest state, objective progress, stats). Reading a
save for definitions that changed drops unknown ids and keeps the rest; an unreadable section loads as no progress.
Per save slot, as achievements.

### 3.4 Journal and tracker UI
Runtime-UI `QuestJournalWidget` (active, completed and failed lists, objective checklist with progress) and a
`QuestTrackerWidget` HUD (the tracked quest's current objectives). A toast on start/objective/complete reuses the
achievement toast queue. Strings under `game/hud`, EN+FR.

### 3.5 Script API
`ctx.quests.start(id)`, `.report(quest, objective, n)`, `.complete(quest, objective)`, `.fail(id)`, `.state(id)`,
`.progress(quest, objective)`, `.onCompleted { id -> }`. Kotlin script bindings first.

### 3.6 Editor and CLI/MCP (rule 15)
A Quests window to add, edit, reorder quests and objectives (all edits are `Command`s), a play-mode debug panel
(start/complete/fail/reset), operations `quests.list/start/complete/fail/reset` for CLI/MCP parity. Labels and
`.tooltip` keys EN+FR.

### 3.7 Showcase (rule 9)
A Feature Showcase room: an NPC-less trigger starts "Collect 3 stars" (counter objective), then "Reach the platform"
(second objective, ordered), the journal widget and tracker visible, strings under `game/showcase`.

## 4. Slices (each at most 50 files, at most 2 domains)

| Slice | Content | Domains |
|---|---|---|
| 88a | Definitions asset + `QuestService` + events + save section + unit tests + `Engine.quests` | engine (GPL) |
| 88b | Script API (`ctx.quests`) + tests | scripting (SCR) |
| 88c | Journal and tracker widgets, toasts, strings EN/FR | gameplay, gameui (GUI) |
| 88d | Editor window, commands, CLI/MCP ops | editor (EDT), cli (CLI) |
| 88e | Feature Showcase room, user docs, AI kit | samples (SMP) |

88b to 88e depend on 88a; 88b and 88c are independent.

## 5. Questions for the lead

- Q1: per save slot (recommended, as achievements) or a global profile?
- Q2: one `.quests` asset per game (recommended) or one per quest?
- Q3: rewards as data read by game code through events (recommended) or applied by the service to stats directly?
- Q4: slices 88b/88d/88e belong to other agents: dispatch them through you?
