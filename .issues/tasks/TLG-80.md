id: TLG-80
title: dispatch.sh --await: block until the agent is done or blocked, then print its last status lines
status: doing
priority: P2
assignee: skate-tooling
deps: 
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: after sending the prompt, --await runs herdr agent wait <agent> --until done --until blocked and prints the status lines written after the dispatch (never older scrollback). The lead runs it with run_in_background.
- Done when: the lead file and herdr-dispatch name 'dispatch.sh --await' as the one dispatch command.
