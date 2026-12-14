id: TLG-56
title: Android export (TLG-12 slice 15): skate export --target android
status: doing
priority: P2
assignee: skate-cli
deps: AND-7, TLG-84
note: 
created: 2026-12-08
updated: 2026-12-14
---
- Do: (TLG-12 Android, docs/design/TLG-12.md §6, approved by the human 2026-12-07) headless cook + AND-6 from the CLI; SampleExportTest-style coverage for the FeatureShowcase.
- Done when: skate export --target android produces an installable Showcase APK in a test.
- Owner: skate-cli (TLG split, 2026-12-13).
- EDT-166 added ExportTarget.ANDROID and the Android branch of project.export (round 60b-23); once on master, skate-cli verifies the CLI path end to end.
