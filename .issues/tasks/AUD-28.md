id: AUD-28
title: PcmStreamDecoder in its own file
status: doing
priority: P2
assignee: skate-audio
deps: 
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: (AND-9 NEEDS AUD) move PcmStreamDecoder out of StreamingPlayer.kt into its own file in the same package, no API change, so the Android build includes it directly.
- Done when: file moved, audio tests green; AND can drop the copy step in android/build.gradle.kts.
