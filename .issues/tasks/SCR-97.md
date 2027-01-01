id: SCR-97
title: Compiled script jars are closed before their project folder is deleted
status: blocked
priority: P3
assignee: 
deps: TLG-206
note: polish list (docs/polish.md): waits until the human picks it
created: 2027-01-01
updated: 2027-01-01
---
- Do: found in TLG-206 (read from the code, reproduce first): skate-copy, skate-mcp, skate-parity and skate-cli29 folders stay in the temp folder with only compiled script jars in them, probably still open when the folder is deleted. Close the script hosts' class loaders when a session or project closes. ScriptHostDiscoveryTest never deletes its folder.
- Done when: a test that the project folder can be deleted on Windows right after the session closes; ScriptHostDiscoveryTest leaves nothing behind.
