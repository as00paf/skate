id: CLI-74
title: batch --dry-run undoes files other programs wrote in the project folder
status: doing
priority: P1
assignee: skate-cli
deps: 
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: found by CrashBang! (CB-18): skate batch . x.jsonl --dry-run > .work/out.txt leaves out.txt empty, because the dry run restores the whole project folder. A file saved by the editor or another program during the dry run is probably lost the same way: confirm it first. Restore only what the batch itself changed, or run the dry run on a copy.
- Done when: a test shows a file written by another process during a dry run keeps its content, and the batch's own changes are still undone.
- Also (from CLI-73): project.setGameLanguage still accepts any code; apply the LanguageCodes check of project.setLanguages.
