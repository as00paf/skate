# Lead handoff (2026-12-18, Claude to Copilot)

The herd moves from Claude to Copilot (human, 2026-12-18: token budget). This note lets the next skate-lead pick up.
Delete it once read.

## Rules in force from the human

- Human testing is suspended: merge a round's PR yourself once CI is green; keep writing the test checklists.
- Local multiplayer input is 2 gamepads; the keyboard stays single player.
- Never hold or relay `ADMIN_TOKEN` / `SKATE_ONLINE_ADMIN_TOKEN`: the human runs `skate online sync-boards` himself,
  from PowerShell (WSL works after TLG-150 merges and the dist is rebuilt).
- No paid code signing; never change Windows security settings.
- The crashbang repo stays public; agents commit there locally only, never push.
- Default editor tool keys chosen by the lead: W move, E rotate, R scale, Q select (EDT-244); the human may override.

## State at handoff

- master: round 60b-52 merged (PR #228). Dist rebuilt from it at
  `C:\Users\as00p\AppData\Local\skate-builder\dist\skate` (on the human's PATH, Windows and WSL).
- Online service live: https://skate-online.onrender.com (free tier, sleeps after 15 min). Render env:
  `CLIENT_IP_HEADER=CF-Connecting-IP`, `TRUSTED_PROXY_HOPS=1` (NET-35 writes them into render.yaml). CrashBang's five
  boards are synced. Remaining: the human's two-machine check (`../crashbang/docs/testing/CB-4.md`).
- Next round (60b-53) is everything done since 60b-52 on the agent branches: `issues list -s done`, then check each
  task's commit is not an ancestor of master. It includes ECS-64 (windowed mode fix), GUI-50, TLG-150 (WSL launcher),
  NET-35, CLI-36/40/43/45/46, EDT-207/215/216/217/231, SCR-54/55, SMP-20/29, CB-side engine gaps. Pin each branch's
  finished commit (`integrate.sh 60b-53 <domain>=<sha> ...`). builder.py may have changed: restart the builder after
  the merge. After merging: archive (restore unmerged done tasks), graph.sh update, build.sh dist.
- UX review (EDT-223): batches 1-2 done (reports on agents/ux-reviewer). Paused until the editor queue (~33 EDT tasks)
  shrinks. The human may want a second editor agent; not decided.
- Order of the editor queue: P2 audit majors first (EDT-243 in progress, then EDT-242, 241, 247, 232, 235, 237, 239,
  250, 248), then EDT-218..229, then P3s.
- CB-3 (CrashBang full game) continues with the online modes now that ctx.net and join codes are on master.

## Waiting on the human

- Two-machine leaderboard check (CB-4), Steam checks (NET-29/30), phone checks (AND-30/36), GUI-42 editor steps, and
  the fullscreen/windowed toggle by hand (F11, Alt+Enter, pause Display row) once 60b-53 merges.
