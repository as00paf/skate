id: NET-14
title: Steam during editor Play: app ID without a writable working folder; keep Steam running between Plays
status: doing
priority: P2
assignee: skate-online
deps: NET-13
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (NEEDS from EDT-146) (1) Play writes steam_appid.txt to the editor's working folder; when it is read-only Steam silently never starts. Choose how dev runs get the app ID and report a clear warning when Steam can't start. (2) Keep Steam running between Play sessions instead of shutting it down and starting it on every Play (SteamAPI init/shutdown more than once per process is unreliable); shut it down at editor exit.
- Done when: tests show a second Play reuses the running platform services and a read-only working folder gives a logged warning instead of silence; platform tests green.
