# QA-51 plan: full autonomous QA pass (awaiting approval)

Status: plan only. The pass runs after SMP-3 (its dependency) lands, so it tests the final samples.

## Scope
- The editor: every window and menu, driven through the real editor on the Windows host (run lane, `tools/herdr/run-host.ps1`).
- A test game: CrashBang! (CB-*) plus the Feature Showcase and each template, played with synthetic input.
- Export: desktop export of a new project, launched and played; Android/Vulkan only if their tasks are done.

## Method
1. One window per session, as `skate-ux-reviewer` does (`docs/audit/ux/<window>.md`): screenshot, act, screenshot, compare.
2. Per area checklist: create/open a new project, scene edit (add, move, undo/redo, save/reload), inspector, assets import, play mode, console errors, strings (EN and FR), tooltips, layout persistence, export.
3. Game pass: start, play each template's in-game instructions to the end, pause menu, input (keyboard and gamepad), audio, resize, quit.
4. Cross-check with the CLI/MCP: the same operation via `skate` must match the editor result (rule 15).
5. A defect is filed once: `issues add <PREFIX>` on the owner's domain, with repro steps, expected vs actual, a screenshot path and severity. Duplicates are searched first (`issues search`).

## Agents and skills
- Reuse `skate-ux-reviewer` (read-only) for editor windows and `skate-gamedev` for the game. No new agent is needed.
- Use `find-skills` only if a screenshot-diff or input-driving skill is missing on the first run.

## Output
- `docs/audit/qa-51-report.md`: areas covered, defects filed (ID, owner, severity), areas not reachable.

## Done when
The plan is approved, the pass has run, and every defect is filed.
