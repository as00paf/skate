id: CLI-50
title: Subcommand --help prints that command's usage (skate online sync-boards --help)
status: doing
priority: P3
assignee: skate-cli
deps: 
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: (TLG-150) skate online sync-boards --help and other subcommands' --help report Unknown option '--help' and exit 2; print the subcommand usage and exit 0.
- Done when: a tools:cli test runs --help on every subcommand and gets usage with exit 0.
