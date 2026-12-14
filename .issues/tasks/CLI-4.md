id: CLI-4
title: CLI registers game Component serializers (SkateStateComponent) when loading a project pack
status: doing
priority: P1
assignee: skate-cli
deps: 
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (60b-25 integrator NEEDS) the showcase pack's scene load in the CLI fails: no serializer for com.pafoid.skate.game.player.SkateStateComponent. Register the game modules' Component serializers in the CLI the same way the editor/player does (ServiceLoader or the existing registry), without hand-listing game classes.
- Done when: the CLI loads and packs the Showcase and MainScene scenes with no missing-serializer error; a test covers a game component round trip through the CLI loader.
