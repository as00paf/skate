id: AND-32
title: Full Android device run: ShowcaseSplashTest Java heap OOM (GlesTexture.upload from TerrainLayerArrays, 576 MB)
status: doing
priority: P2
assignee: skate-android
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (AND-31 report) the full device run fails ShowcaseSplashTest with a Java-heap OutOfMemoryError in GlesTexture.upload <- TerrainLayerArrays; it passes alone. Find whether master has it too, what holds heap across tests (leaked engines, texture staging buffers), and fix or size the heap.
- Done when: build.sh android device full run green twice in a row; the cause named in the DONE line.
