id: AUD-39
title: Replay voices play WAV clips
status: doing
priority: P2
assignee: skate-audio
deps: 
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: from CLI-58 (agents/cli edfa0fc90): PcmDecoders.open refuses WAV, so replays and exported videos are almost silent, since most of the engine's and templates' sounds are WAV. Add the WAV decoder there (8/16/24-bit and float PCM, mono and stereo), reusing the engine's existing WAV reading instead of a second one, on desktop and Android.
- Done when: a replay of a scene with WAV sounds is heard and an exported video's sound track holds them, by test; formats that stay unsupported are named in the log once.
