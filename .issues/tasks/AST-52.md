id: AST-52
title: Exported games keep each sound's .meta settings (AUD-14 stream mode, bus, loop points)
status: done
priority: P2
assignee: skate-assets
deps: AUD-14
note: 
created: 2026-11-28
updated: 2026-11-29
---
- Do: (NEEDS from skate-audio, round 44) in exported games keep each sound's sound.* settings from its .meta file: pack the sidecar and extract it next to the sound in AssetPaths.localPath, or a packed table. Without it exported games ignore AUD-14 stream mode and loop points.
- Done when: an exported game plays a streamed, looped sound with the .meta settings; pack/export tests cover the sidecar or table.
- Round 45a (PR group: round-44 follow-ups) dispatched 2026-11-28.
