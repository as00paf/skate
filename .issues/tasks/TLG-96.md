id: TLG-96
title: build.sh run lane screenshots are black for every app
status: todo
priority: P1
assignee: skate-tooling
deps: REN-103
note: needs REN-103 in-app frame capture; black-capture check committed 9279df1de
created: 2026-12-15
updated: 2026-12-15
---
- Do: (found in TLG-91) the TLG-89 run lane's PNG screenshots are black for the editor and the game alike; find why (capture timing, GL front buffer, WSLg/window composition) and fix it, so agents can check a real window by eye.
- Done when: build.sh run editor and build.sh run game produce screenshots showing the rendered frame; a test or check guards against an all-black capture.
- REN-103 done (agents/render 89e6e541c): RunCapture writes shot PNGs and JPEG frames from SKATE_RUN_CAPTURE_DIR/_SHOTS/_FPS. Remaining (REN NEEDS TLG): builder.py run_session sets SKATE_RUN_CAPTURE_DIR (Windows path of the job dir), _SHOTS from --shot ({t:g}), _FPS from --video, lists them in WSLENV, builds video.avi from frames/frame-<ms>.jpg, and confirms non-black PNGs with build.sh run editor|game (merge agents/render first).
