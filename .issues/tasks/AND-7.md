id: AND-7
title: APK assembly in engine/export/android
status: doing
priority: P2
assignee: skate-android
deps: AND-4, AND-5, AND-6
note: 
created: 2026-12-08
updated: 2026-12-14
---
- Do: (TLG-12 Android, docs/design/TLG-12.md §6, approved by the human 2026-12-07) template APK + game.bin (STORED) + dex + manifest (label, icon, package id, version) + zipalign + apksigner (debug keystore by default).
- Done when: an assembled Showcase APK installs and launches on the emulator.
- From SCR-19: stop the Android export with androidUnsupportedMessage(androidUnsupportedScripts(paths)) when that list is not empty.
- Note (AND-4): APK assembly must call ScriptDexer.dexPack(game.bin, <apk assets dir>) so exported APKs carry assets/skate/scripts/<key>.dex (today only the test APK has them); also used by TLG-56 skate export --target android.
