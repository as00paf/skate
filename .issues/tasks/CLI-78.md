id: CLI-78
title: Agents cannot find gamepad button numbers, and a capture's script logs are lost
status: doing
priority: P2
assignee: skate-cli
deps: 
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: found in CB-20: (1) nothing in the docs or skate ops lists the button numbers of input.editProjectActions (9 is right stick click, 10 is D-pad up): accept names and list them; (2) scene.capture leaves script logs out of logs.list.
- Done when: a button can be given by name and the names are in the docs; logs.list after scene.capture holds the script logs, covered by tests
