id: SCR-98
title: A script that swaps a model already loaded shows it in the same frame
status: doing
priority: P3
assignee: skate-scripting
deps: 
note: 
created: 2027-01-01
updated: 2027-01-01
---
- Do: setModel shows an already loaded model a frame or more later, and several parts do not change together, so CrashBang! keeps its hidden sled parts (it would save 180 of 879 objects and 0.2 to 0.3 ms a frame).
- Done when: an already loaded model shows in the frame of the call, several parts together; a headless test.
