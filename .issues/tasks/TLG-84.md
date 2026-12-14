id: TLG-84
title: Ship the release player APK as the Android export template
status: doing
priority: P2
assignee: skate-tooling
deps: AND-7
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (AND-7 NEEDS TLG) build the :android release player APK (unsigned) as part of the editor/CLI distribution so Android export (TLG-56, EDT-166) uses it as its template.
- Done when: the distribution contains the template APK at a documented path; the exporter finds it from both the editor and the CLI; test.
