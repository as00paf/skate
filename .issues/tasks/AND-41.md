id: AND-41
title: Remove the phone's serial number from the docs
status: doing
priority: P2
assignee: skate-android
deps: 
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: the repo is public and docs/android.md and docs/testing/AND-*.md (AND-1, 6, 27, 38, 40) hold the serial number and wireless adb name of the human's phone. Replace both with <serial> and <wireless serial>, and say once in docs/android.md how to find it (adb devices, or ANDROID_SERIAL in the builder's environment). Never write a real serial in a doc, test, commit message or status line again; add that to skate-android's agent file.
- Done when: git grep for the serial finds nothing in docs/ and android/; the device lane instructions still work.
