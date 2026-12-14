id: TLG-73
title: Speed up slow sample and CLI tests
status: doing
priority: P2
assignee: skate-cli
deps: QA-38
note: 
created: 2026-12-13
updated: 2026-12-14
---
- Do: (QA-38) FeatureShowcaseDrivingTest 40 s, FeatureShowcaseCreateAndPlayTest 26 s, tools:cli CreateTemplatesTest 47 s, SampleExportTest 33 s. Share generated projects per JVM, narrow what each test builds.
- Done when: those four run under half their current time with the same assertions.
- Owner: skate-cli (TLG split, 2026-12-13).
