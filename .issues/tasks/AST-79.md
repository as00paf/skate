id: AST-79
title: Speed up slow export tests
status: doing
priority: P2
assignee: skate-assets
deps: QA-38
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: (QA-38) ExportSettingsTest 34 s, ExportLauncherTest 27 s, JarAppenderTest 22 s build real jars. Use small fixture jars or build once per JVM.
- Done when: the three classes run under half their current time with the same assertions.
