id: AND-39
title: Replay E: Android loopback audio and MediaCodec encoder
status: done
priority: P3
assignee: skate-android
deps: REN-133, AUD-38, AST-107
note: 
created: 2026-12-21
updated: 2026-12-22
---
- Do: docs/design/REN-130.md (agents/render fce74b6a8; approved 2026-12-21: state ring buffer, own minimal LGPL FFmpeg as a separate program using OS encoders, opt-in Build Settings option on in Skate, Videos/<Game>/, no .skreplay in the first cut, 1080p30 HUD hidden with audio) slice REN-130e: ALC_SOFT_loopback in OpenAlNatives, MediaCodecEncoder (input surface), MediaStore output.
- Done when: an Android export writes a playable MP4 to Movies/<Game>/
- Lead 2026-12-22: agents/android holds the local commit cdfa9bc7d, which adds the phone's serial; round 66d takes AND-40/AND-41 as one squashed commit. Never push agents/android as it is; integrate AND-39 as a squashed commit on the new master too, then restart the branch from master.
- Lead 2026-12-22: AND-39's public WavReader duplicates AUD-39's WavDecoder (engine-runtime, ae4d01519), which replaces WavReader: drop WavReader and use WavDecoder when AND-39 is squashed onto the new master.
- Lead 2026-12-22: code committed (206d2765b, 0aacc9202); open: a full export on a device, joining it with GUI-59's ReplayVideoExport.store and AUD-39's WavDecoder. Export frames go through a readback.
- Lead 2026-12-22: accepted at agents/android 0764fa01d. Integrate squashed (git merge --squash) in 66h; never push the branch.
