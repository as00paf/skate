id: CLI-82
title: component.set accepts values the Properties fields refuse
status: doing
priority: P2
assignee: skate-cli
deps: PHY-104
note: 
created: 2026-12-25
updated: 2026-12-25
---
- Do: found in PHY-104. The editor's fields refuse a value outside the field's @Range and a Collision Layer that is not exactly one layer (LayerMask single); component.set in the CLI and MCP still takes them, and only skate validate reports them. Refuse them there with a message that names the field and its range, through the same rule as the fields.
- Done when: component.set refuses Margin 0, a negative Half Extents and two layers on Rigid Body and Character Body, names the field and what is allowed, and still repairs a bad value; by test.
