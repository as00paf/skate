id: NET-07
title: Publish to Steam from the editor (named NET-01 in commits; renumbered because NET-01 is archived)
status: blocked
priority: P2
assignee: skate-online
deps: AST-43, AST-31
note: 07b/07c done; 07a spike needs the human's Steamworks account time (decision Q6); 07d/07e/07f follow it
created: 2026-11-28
updated: 2026-12-08
---
- Do: (human, Discord 2026-11-17): publish an exported game to Steam from the editor (app and depot IDs, branch, build description, SteamPipe/steamcmd upload with progress and log). Design note `docs/design/NET-07.md` first (credentials handling, steamcmd install, Steamworks SDK licensing); ask for approval before code.
- Done when: The note is approved; a build uploads to a Steam branch from the editor.
- Decisions (human, 2026-11-18): steamcmd cached session only (no stored password); managed steamcmd download after confirmation; never set a branch live automatically; wait for AST-31 (native launcher) before Steam upload; one Windows depot; the Steamworks spike waits until the human has time (do everything else first); editor + `skate publish steam` CLI. Note renamed to `docs/design/NET-07.md`.
