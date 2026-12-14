id: AND-16
title: Player template keeps ic_launcher resource names so exports get the project icon
status: doing
priority: P2
assignee: skate-android
deps: 
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (EDT-166 NEEDS AND) :android:playerTemplate shortens resource paths in the release build, so ApkAssembler cannot replace res/mipmap-*/ic_launcher.png with the project icon. Turn off resource path shortening (or record the mapping) for the template.
- Done when: an exported APK carries the project icon; test.
