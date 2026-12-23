# GPL-97: Skills system

Status: approved by the lead 2026-12-23, all seven questions as recommended. No code changed yet.

## 1. Goal

A game declares skills and skill trees as data. Characters earn XP and points, unlock skills whose prerequisites are
met, get permanent bonuses from passive skills and trigger active ones. Progress is saved, scripts drive it in Kotlin,
Lua and TypeScript, and the editor, CLI and MCP edit it. It works for any game: no skill, stat or key is built in.

## 2. What exists

| Need | Existing piece | Used for |
|---|---|---|
| Bonuses | `StatSet`, `StatModifier`, `StatsComponent` (GPL-87) | Passive bonuses, timed buffs, resource costs |
| Definitions as one asset per game | `QuestSet` (`game.quests`), its `validate()` and `definitionSetOperation` | Same shape for `game.skills` |
| Quest state and rewards | `QuestService.state`, `QuestCompleted`, `QuestReward(kind, id, amount)` | Quest prerequisites, XP and point rewards |
| Saving | `SaveParticipant`, `SaveSections.game(...)` | One `skills` section per save slot |
| Adding a feature without editing `Engine` | `BuiltInFeature` (as `SkateFeature`, `ReplayFeature`) | Registers the component, system and input preset |
| Input | `ActionPresets`, `InputStateComponent` | Skill slots |

**Two gaps in today's code affect this task:**

1. **No engine system reads a `StatsComponent`.** Only scripts, saves and the editor do. A passive "+10% speed" would
   change a number and nothing else. Slices 97e and 97f fix that (question 3).
2. **`ctx.stats` and `ctx.quests` exist in Kotlin scripts only**, and so do `ctx.currency`, `ctx.shop`,
   `ctx.achievements` and `ctx.weapons`. The Lua and TypeScript hosts build their `ctx` by hand and have none of them.
   A Lua game could unlock a skill but not read the stat it raises. Slice 97h covers stats and quests (question 7).

## 3. Design

### 3.1 Definitions (`engine/gameplay/skills`, pure Kotlin)

`SkillSet` is the `.skills` asset, one per game, at `Assets/Data/game.skills`.

| Type | Fields |
|---|---|
| `SkillSet` | `trees`, `skills`, `levels`, `refunds` (default true) |
| `SkillTree` | `id`, `nameKey`, `icon` |
| `SkillDefinition` | `id`, `tree`, `nameKey`, `descriptionKey`, `icon`, `column`, `row` (place in the tree), `maxRank` (1), `cost` (points per rank, 1), `requires`, `requiresAny` (false), `requiresLevel` (1), `requiresQuests`, `excludes`, `hidden`, `modifiers`, `active` (null for a passive skill) |
| `SkillRequirement` | `skill`, `rank` (1) |
| `SkillModifier` | `stat`, `op` (`StatOp`), `amount` |
| `ActiveSkill` | `cooldown` (s), `costStat`, `costAmount`, `duration` (s), `modifiers` (timed, on the caster) |
| `LevelCurve` | `maxLevel`, `baseXp`, `growth`, `pointsPerLevel`, `startingPoints` |

- The graph is the `requires` lists, so a tree, a web and links between trees need nothing more. `requiresAny` means one
  of the listed skills is enough. `excludes` makes either/or choices and works both ways.
- XP from level *n* to *n + 1* is `baseXp * growth^(n - 1)`, rounded. A game without XP leaves `maxLevel` at 1 and
  gives points directly.
- `validate()` refuses: blank or repeated ids, unknown trees or skills, a requirement cycle, a required rank above the
  skill's `maxRank`, a skill that requires one it excludes, two skills in one cell, and negative or non-finite numbers.
  Unknown quests and stats are warnings, because they live in other files.

### 3.2 Progress (`SkillService`)

- Progress belongs to a named **profile** (`player` by default), not to a game object, so it survives a scene change. Two
  local players use two profiles. A profile holds XP, level, unspent points, the rank of each skill, the skill in each
  slot and the running cooldowns.
- `canUnlock(profile, skill)` returns the reason it is refused (`LOCKED_BY_SKILL`, `LEVEL`, `QUEST`, `EXCLUDED`,
  `POINTS`, `MAX_RANK`, `UNKNOWN`), so the UI, scripts and CLI all explain a refusal the same way.
- `unlock` spends points and adds one rank. `grant` adds a rank for free and skips the checks (story rewards, cheats).
- `refund(skill)` returns the points of its last rank, and is refused while another unlocked skill needs that rank.
  Granted ranks (story rewards) are never taken back by a refund or a respec (lead, 2026-12-23).
  `respec(tree?)` clears a tree, or every tree. A granted rank refunds nothing.
- `addXp` can pass several levels at once and publishes one `SkillLevelUp` for each.
- Events: `SkillUnlocked`, `SkillRefunded`, `SkillXpGained`, `SkillLevelUp`, `SkillActivated`, `SkillReady`. They
  extend `Event`, not `GameplayEvent`: each `GameplayEvent` needs a row in the scripting package in the same commit, or
  `GameplayEventBindingsTest` fails. 97g forwards them to scripts.

### 3.3 On a character (`SkillsComponent`, `SkillsSystem`)

`SkillsComponent` has a `profile`, `granted` (skills it starts with) and `slots` (`action=skill` lines, such as
`skill.slot1=dash`, like the stat lines). An empty `profile` means private progress that is not saved, for NPCs.
`SkillsFeature` registers all of it. It adds the input preset `skill.slot1` to `skill.slot4`, which players can rebind.

**Passive skills.** Each rank adds the skill's modifiers once to the object's `StatSet`, with source `skill:<id>`. Two
ranks of `ADD 5` give +10, and two ranks of `MULTIPLY 1.1` give x1.21. The system keeps the modifier handles and adds or
removes only what changed, so a rank-up never makes the stat dip. It applies them again when the component's `StatSet` is
rebuilt (scene restart) or its progress is loaded. A skill whose stat the object does not declare warns once.

**Active skills.** Activation comes from a slot's action or from a script. In order, it checks: rank above 0, cooldown
finished, enough of `costStat`. If all pass, it takes the cost from the stat's base value, adds the timed modifiers,
starts the cooldown and publishes `SkillActivated(owner, skill, rank)`. The engine stops there: the dash, fireball or
heal itself is game code reacting to the event (question 4). A refused activation changes nothing and returns the reason.
Using a skill again while its buff runs refreshes the buff and does not stack it.

The system runs in Play only, after `StatsSystem`, and cooldowns stop while the game is paused.

### 3.4 Points from quests

When a quest completes, rewards of kind `xp` or `skillPoints` go to the profile named by the reward's `id` (empty:
`player`). `QuestCompleted` is published once per completion and not on load, so loading never pays twice (question 2).

### 3.5 Saving

The `skills` section holds each saved profile. Unknown skills are dropped on load and their points returned. If a new
version of the game makes a saved skill's prerequisites fail, the skill is kept. An unreadable section warns and loads as
no progress, as quests do.

Passive modifiers are not saved: `StatsSaves` already skips permanent modifiers, and the system puts them back from the
ranks. Timed buffs and the spent resource are already in the `stats` section. Cooldowns are saved, so reloading does not
reset them.

### 3.6 Built-in stats

Movement and combat read a few stats as multipliers. An object opts in by declaring the stat with base 1. Without it,
the factor is 1 and every existing scene behaves as before.

| Stat | Effect | Slice |
|---|---|---|
| `moveSpeed` | Walk and run speed, with the walk and run clips kept in step | 97e |
| `jumpHeight` | Jump height | 97e |
| `attackDamage` | Damage of the object's attacks and weapons | 97f |
| `maxHealth` | `HealthComponent.max`; the health fraction is kept when it changes | 97f |

Skateboard tuning is left out: it needs its own choice of stats and a play test, so it would be a separate task.

### 3.7 Script API

`ctx.skills` is the script's own entity, and `ctx.skills.of(entity)` is another one, as in `ctx.stats`. Names and
results are the same in all three languages. As with stats, nothing throws; a problem is logged once.

| Member | Result |
|---|---|
| `level`, `xp`, `xpToNext`, `points` | Numbers |
| `rank(skill)`, `canUnlock(skill)` | Rank; `""` when allowed, else the reason |
| `unlock(skill)`, `refund(skill)`, `respec(tree)` | True when it changed something |
| `grant(skill)`, `addXp(n)`, `addPoints(n)` | Nothing |
| `activate(skill)`, `cooldown(skill)`, `setSlot(slot, skill)` | True when it fired; seconds left; nothing |
| `onUnlocked`, `onLevelUp`, `onActivated` | Handlers, removed with the script |

```kotlin
onCreate { ctx -> ctx.skills.onActivated { skill, rank -> if (skill == "dash") dash(ctx, rank) } }
```
```lua
function onCreate(ctx) ctx.skills.onActivated(function(skill, rank) if skill == "dash" then dash(ctx, rank) end end) end
```
```ts
export function onCreate(ctx: any) {
    ctx.skills.onActivated((skill: string, rank: number) => { if (skill === "dash") dash(ctx, rank); });
}
```

### 3.8 In-game UI

`SkillTreeView` (gameplay, no widget code) lists each visible node with its state, rank, cost and refusal reason, as
`QuestJournal` does for quests. The UI package draws it as a grid of buttons with links, usable by mouse and gamepad, with
the points left and the selected skill's description. A skill bar shows slots and cooldowns. Both are optional.

### 3.9 Editor, CLI and MCP (rule 15)

A **Skills** window: trees as tabs, skills as nodes on a grid that you drag to move, links drawn from `requires`, and a
form for the selected skill. A Progress section gives XP or points, unlocks, refunds and resets a profile, for trying a
tree without playing. Every edit is one undo step and runs one of these operations, which the CLI and MCP also get:

| Operation | Does |
|---|---|
| `skills.list` | Definitions, with a profile's level, points, ranks and refusal reasons |
| `skills.define` | Replaces the whole set; refused with the reasons when invalid |
| `skills.unlock`, `skills.refund`, `skills.reset` | Change a profile's ranks |
| `skills.grant` | Gives XP, points or a rank |

`SkillsComponent` itself is edited with the existing component operations.

### 3.10 Feature Showcase (rule 9)

A **Skills** station in the Systems zone, beside Stats and Quests, with its own `game.skills`:

- One tree: *Quick feet* (passive, 3 ranks, `moveSpeed`), then *Dash* (active, costs `mana`, 3 s cooldown) or *Focus*
  (active, 5 s buff), which exclude each other.
- Actions give XP, unlock, use and respec. A panel shows the tree widget, the skill bar and the live stat values.
- The station's script is in Lua, so the demo also proves a language other than Kotlin.
- Scenario `areas/skills` plays it headless.

Skills are not specific to skateboarding, so nothing goes in `MainScene` (rule 12).

## 4. Slices

One owner per row; every file is within that owner's paths. Each slice brings its own unit tests.

| Slice | Owner | Content and paths | After | Done when |
|---|---|---|---|---|
| **97a** Core | GPL | `engine/gameplay/skills/`: definitions, `validate()`, `SkillService`, events, save section, `SkillTreeView` | | Tests cover each refusal reason, multi-level XP, refund and respec rules, save round trip, dropped ids |
| **97b** Engine wiring | ECS | `engine/core/Engine.kt` (`Engine.skills`, save participant), `engine/project/ProjectRuntime.kt` (loads `game.skills`) | 97a | A project's `game.skills` is defined on open; a bad file warns |
| **97c** Packing | AST | `engine/utils/AssetsPacker.kt`: `.skills` is packed and found by name | 97a | A pack test finds `game.skills` |
| **97d** On a character | GPL | `engine/gameplay/skills/`: `SkillsComponent`, `SkillsSystem`, `SkillsFeature`, input preset, quest rewards; strings in `editor/strings/gameplay*` and `game/hud*` | 97b | Headless: a passive raises its stat, survives save, load and restart; an active skill spends, cools down and expires |
| **97e** Movement stats | GPL | `engine/gameplay/LocomotionStep.kt`, `engine/gameplay/stats/` | | `moveSpeed` 1.2 gives 1.2 times the measured speed; results without the stat are unchanged |
| **97f** Combat stats | ECS | `engine/ecs/systems/` `CombatSystem.kt`, `WeaponSystem.kt`, `HealthSystem.kt` | 97e | `attackDamage` scales melee, hitscan and projectile hits; `maxHealth` keeps the fraction |
| **97g** `ctx.skills` | SCR | `engine/scripting/**`, `ScriptingSystem.kt`, the TypeScript host and its prelude, `docs/scripting-api.md` | 97d | The same test script passes in Kotlin, Lua and TypeScript |
| **97h** Stats and quests in Lua and TypeScript | SCR | Same files: `ctx.stats`, `ctx.quests` | | The same test script passes in all three |
| **97i** Tree and bar | GUI | `engine/ui/**`: `SkillTreeWidget`, `SkillBarWidget`, their system and `BuiltInFeature` | 97d | Unlock with a gamepad only; layout tests at 16:9 and 4:3 |
| **97j** Editor | EDT | `editor/**`: `SkillOps.kt`, commands, Skills window, slot picker in the component inspector, help article, EN and FR strings | 97d | Each edit undoes; run-lane screenshot of the window |
| **97k** CLI and MCP | CLI | `EditorOperations.kt` entry, headless tests in `tools/cli` and `tools/mcp`, `docs/cli.md`; headless runs start with no skill progress, as CLI-64 does for quests | 97j | A tree is defined, unlocked and listed through the CLI and MCP; the parity guard passes |
| **97l** Showcase | SMP | `templates/showcase/**`, `game/showcase*` strings, `docs/samples.md`, AI kit scripting and scene skills | 97g to 97k | Scenario `areas/skills` passes; `docs/testing/GPL-97.md` steps checked in a window |

- **Order:** 97a, then 97b and 97c, then 97d. After that 97g, 97i and 97j run in parallel. 97e and 97h can start at once.
- The shared `BuiltInFeature` service file in `engine-runtime/src/main/resources/META-INF/services` has no owner. 97d and
  97i each add one line to it.
- 97j writes `SkillOps.kt` although the ownership map gives an area's operations to the area owner: its window, its
  commands and the operations cannot be tested apart. EDT-255 did the same for quests.

## 5. Risks

- **Online games:** skill progress is not replicated, and `SkaterPredictionModel` steps from its config, not from
  stats. If only one side has a skill, client and server disagree on speed. The docs will say that `moveSpeed` is for
  offline play until a NET task adds replication.
- **Resource stats:** the cost comes off the base value. A percentage modifier on `mana` itself would distort it, so the
  docs advise a plain stat, and `validate()` warns when an active skill's own modifiers change its cost stat.
- **Same key on two features:** the preset's default keys must not clash with the skate, combat and weapon presets. 97d
  adds a test for it.

## 6. Questions for the human

1. **Where does progress live?** (recommended) *In each save slot*, like quests and currency: a new game starts with no
   skills. Alternative: one progress shared by all slots, which suits arcade games but makes a new game start strong.
2. **Do quests pay XP and points by themselves?** (recommended) *Yes*, for the reward kinds `xp` and `skillPoints`: a
   quest can feed a tree with no script. Alternative: game code applies them, as for every other reward today.
3. **Should stats change movement and combat directly?** (recommended) *Yes*, the four stats in 3.6, only on objects that
   declare them. Alternative: scripts read the stat and apply it, which drops 97e and 97f, but then a passive speed skill
   does nothing until someone writes that script.
4. **How much does an active skill do by itself?** (recommended) *Cooldown, cost, timed buffs and an event*; scripts do
   the rest. Alternative: also built-in effects (damage area, projectile, heal, dash) set up in the editor. That is easier
   for non-programmers, but about doubles the work, and can be added later without changing the asset.
5. **Can players take skills back?** (recommended) *Yes, free, with a switch per game* (`refunds`). Alternatives: never,
   or for a currency price.
6. **What do skills cost?** (recommended) *Skill points only.* Alternative: also currencies such as coins, through the
   existing currency system. It is a small addition to 97a if you want it now.
7. **Bring stats and quests to Lua and TypeScript in this task?** (recommended) *Yes*, slice 97h, because skills are hard
   to use there without stats. Currency, shops, achievements and weapons have the same gap and would get their own task.
