# Phase 61 plan (agreed with the human, 2026-12-14)

Source: docs/plans/owner-goals-2026-12-14.txt (the owner's goals). The order below replaces the document's order.

1. **Cleanup** (step 2 of the chat): Kotlin linters (detekt, ktlint) in the build and CI; dead-code and duplicate-code
   detection, fixes only where the tools point; Python audit (keep, port to Kotlin, or delete); design note on the
   engine/game split (TLG-85). Design notes are approved before code changes.
2. **Project AI kit rewrite**: the generated `skate-project` skill becomes a set of focused skills (and possibly
   user-side agents), generated from the engine's operation registry and script API where possible, with a sync test
   (CLI-5 design note first).
3. **CrashBang!**: a separate private GitHub repo, built by a new game-developer agent that uses only what an engine
   user gets (New Project, the AI kit, editor, CLI, MCP, docs). It never edits engine source; gaps come back to the
   lead as engine tasks.
4. Editor UX pass driven by what the game work hit, then grow the game, the remaining goal-2 features (achievements,
   a stats system and a separate skills system (GPL-87, GPL-97; human 2026-12-15), quests, currency, guns and ammo with the FPS template, cutscenes, multiplayer server export and
   join codes, aspect ratio), the samples overhaul, and the full autonomous QA pass last.
