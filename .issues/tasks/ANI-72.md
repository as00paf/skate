id: ANI-72
title: Translatable failure reasons from animator controller editing
status: doing
priority: P3
assignee: skate-animation
deps: 
note: 
created: 2026-12-21
updated: 2026-12-22
---
- Do: engine controller edits return reason codes or string keys ("already exists", "at least one state", ...) instead of English text, so the editor's Animator window can show them in EN and FR (EDT-263 follow-up).
- Done when: the Animator window shows translated reasons, with a test.
