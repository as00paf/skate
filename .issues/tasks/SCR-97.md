id: SCR-97
title: Compiled script jars are closed before their project folder is deleted
status: done
priority: P3
assignee: skate-scripting
deps: TLG-206
note: 
created: 2027-01-01
updated: 2027-01-02
---
- Do: found in TLG-206 (read from the code, reproduce first): skate-copy, skate-mcp, skate-parity and skate-cli29 folders stay in the temp folder with only compiled script jars in them, probably still open when the folder is deleted. Close the script hosts' class loaders when a session or project closes. ScriptHostDiscoveryTest never deletes its folder.
- Done when: a test that the project folder can be deleted on Windows right after the session closes; ScriptHostDiscoveryTest leaves nothing behind.
- Lead, 2027-01-02: accepted, NOT landed yet (work stops after batch 111): 1165eb44e on agents/scripting.
