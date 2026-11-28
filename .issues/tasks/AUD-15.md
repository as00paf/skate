id: AUD-15
title: Water audio fields on WaterComponent (splash and ambience editable in the inspector)
status: blocked
priority: P1
assignee: skate-audio
deps: AUD-13, EDT-90
note: waiting for REN-52 water inspector Audio section
created: 2026-11-28
updated: 2026-11-28
---
- Do: (human, 2026-11-18): move splash and ambience audio settings out of `AudioSystem.waterAudio` and onto `WaterComponent` itself, so a designer can edit them in the Properties window without touching any system. Add these optional fields to `WaterComponent` (nulls mean "use engine default"): `ambienceClip: String?`, `ambienceVolume: Float?`, `ambienceMinDistance: Float?`, `ambienceMaxDistance: Float?`, `splashClips: List<String>?`, `splashVolume: Float?`, `splashMinDistance: Float?`, `splashMaxDistance: Float?`. `AudioSystem.updateAmbience` and `startSplashes` read per-entity values when set, falling back to `AudioSystem.waterAudio` defaults. Remove the `AudioComponent` escape-hatch check (`go.getComponent<AudioComponent>() != null → skip`) — a `WaterComponent` with its own audio fields is now the override path; an `AudioComponent` on the same entity still works for other sounds but no longer suppresses water audio. Update `FeatureShowcase.nature()`: set `ambienceClip`, `ambienceVolume` and `splashClips` on the pool's `WaterComponent` to their current defaults so they appear in the inspector. Inspector: the water inspector (EDT-90) already renders the `WaterComponent`; ensure the new audio fields show up in a collapsible "Audio" section with the same label/undo treatment as other fields.
- Done when: Selecting the pool in Properties shows an Audio section on `WaterComponent`; editing `ambienceClip` or `ambienceVolume` changes the runtime sound without restarting the editor; splashes still fire on `WaterEntered`; tests cover the per-entity override and the system-default fallback.
- Round 43a: runtime overrides, fallback, live edits, splashes, tests and showcase pool fields done (a01f2992); the Properties Audio section waits for REN-52.
