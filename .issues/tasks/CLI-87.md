id: CLI-87
title: component.set still accepts bad numbers inside nested structures and lists
status: doing
priority: P3
assignee: skate-cli
deps: 
note: 
created: 2026-12-25
updated: 2026-12-30
---
- Do: found in CLI-82 (FieldRefusal checks numbers and vectors of the component's own fields only). Wheel lists, terrain recipes and other nested @Range values are refused by the Properties fields but not by component.set. Walk nested values with the same FieldRange rule and name the path in the message.
- Done when: a test shows a bad value in a wheel list is refused with its path, and a good one is set.
