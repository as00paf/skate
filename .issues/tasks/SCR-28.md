id: SCR-28
title: TLG-93 S1: ProjectCodeCompiler (Code/ .kt compiled in process)
status: doing
priority: P1
assignee: skate-scripting
deps: 
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: slice S1 of docs/design/TLG-93.md (approved 2026-12-15: Q1 A whole public :engine-runtime API, Q2 A live reload in Play; §13 lead decisions accepted): K2JVMCompiler in process, classpath and serialization-plugin discovery, diagnostics as ScriptError, .skate/cache/code cache, entry discovery, forbidden-reference scan; new runtime dependency kotlin-serialization-compiler-plugin-embeddable (editor, CLI, MCP only; build file change reviewed by TLG); measure cold and warm compile.
- Done when: a two-file module with a @Serializable component compiles to a cached jar with no JDK; errors carry path/line/column; tests.
