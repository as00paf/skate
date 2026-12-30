id: CLI-98
title: component.set with a material field on a linked RenderComponent is lost on save
status: doing
priority: P1
assignee: skate-cli
deps: CLI-97
note: 
created: 2026-12-30
updated: 2026-12-30
---
- Do: reproduce first: component.set (and any other operation that writes RenderComponent material fields) on an entity whose material is linked to a .skmat says changed, but the scene saves only the link, so the change is gone after a reload (read in the code by skate-cli during CLI-97, not reproduced). Give it the behaviour of material.edit from CLI-97: write the .skmat, or refuse with the way out. If it does not reproduce, close it with the reason.
- Done when: a test sets a material field with component.set on a linked entity and either finds it after save and reload or gets a refusal naming material.edit or unlink; the docs of the operation agree.
