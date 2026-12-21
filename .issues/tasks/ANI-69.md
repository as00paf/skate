id: ANI-69
title: Fix Mixamo jump animation (not in place) in templates; tell the human if a fresh download is needed
status: doing
priority: P1
assignee: skate-animation
deps: 
note: 
created: 2026-12-20
updated: 2026-12-21
---
- Do: the jump animation drifts as if exported without Mixamo 'In Place'. Fix by stripping root motion on import if possible; otherwise tell the lead which clips to re-download.
- Done when: jump is in place across templates, or the lead has a list of clips to re-download.
