# GPL-87: Stats system

Status: **approved** 2026-12-19 (modifier formula accepted; 87c-87e filed by the lead). Slices 87a and 87b are done (GPL-87). `StatsComponent.stats` is a list of `name=base[:min:max]` or `name=other*factor` lines so the generic inspector edits it until the editor slice.

## 1. Goal

Numeric attributes (health, speed, strength...) on any game object, with base values, timed and stacking modifiers,
derived stats, change events, a script API and editor support. Skills are a separate system (GPL-97).

## 2. What exists

| Need | Existing piece |
|---|---|
| Events | `EventSystem` typed `GameplayEvent`s. |
| Components | ECS components with inspector labels (`component.<Type>.*`). |
| Script API | `ScriptBindings` / `ctx`. |
| Persistence | `SaveParticipant` sections. |

Missing: any attribute store, modifier stack or derived value.

## 3. Design

### 3.1 Core (`engine/gameplay/stats`, pure Kotlin)
- `StatSet`: `base(name)`, `setBase`, `value(name)` (final value), `addModifier(StatModifier): Handle`,
  `removeModifier(handle)`, `removeBySource(source)`, `update(dt)` (expires timed modifiers).
- `StatModifier(stat, op, amount, source, duration?, stackKey?, maxStacks)`; ops: `ADD`, `PERCENT_ADD`, `MULTIPLY`.
- Final value = `(base + ΣADD) * (1 + ΣPERCENT_ADD) * ΠMULTIPLY`, then clamped to the stat's `min`/`max`.
- Stacking: modifiers sharing a `stackKey` count up to `maxStacks` (extra applications refresh the duration).
- Derived stats: `define(name, min, max, derive: ((StatSet) -> Float)?)`; a derived stat's base comes from `derive`
  and recomputes when a dependency changes. Cycles are rejected at define time.
- Events: `StatChanged(owner, name, old, new)` published only when the final value changes.

### 3.2 Component (`StatsComponent`)
Holds a `StatSet` plus serialized definitions and base values; ticked by a `StatsSystem`.

### 3.3 Script API
`ctx.stats.get/setBase/addModifier/removeBySource/onChanged`.

### 3.4 Persistence
Base values and active timed modifiers in a save section.

### 3.5 Editor and CLI/MCP (rule 15)
Inspector for definitions and base values (Commands), play-mode modifier list, `stats.list/set/modify` operations.
Labels and tooltips EN+FR.

### 3.6 Showcase (rule 9)
A room with buff/debuff pads (timed speed boost, stacking strength) and a live stat readout.

## 4. Slices

| Slice | Content | Domains |
|---|---|---|
| 87a | `StatSet`, modifiers, derived stats, events, unit tests | engine |
| 87b | `StatsComponent` + system + save section | engine, ecs |
| 87c | Script API + tests | scripting |
| 87d | Inspector, commands, CLI/MCP ops, strings | editor, cli |
| 87e | Feature Showcase room + docs (done: SMP-34) | samples |

## 5. Questions for the lead

- Q1: is the modifier formula above (add, then percent-add, then multiply) acceptable?
- Q2: slices 87c/87d/87e belong to other agents: dispatch through you, or file follow-ups?
