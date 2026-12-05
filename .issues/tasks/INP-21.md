id: INP-21
title: Input: device switch must not eat the first press; read pads via glfwGetGamepadState
status: doing
priority: P1
assignee: skate-input
deps: GPL-47
note: 
created: 2026-12-05
updated: 2026-12-05
---
- Do: (NEEDS from skate-gameplay, GPL-47): apply the two changes gameplay sent (ActionInputReader.update() revision key without schemes, so the press that switches device counts; gamepad reading via glfwGetGamepadState), then remove @Disabled from MainSceneControlSchemesTest.AutoDevice_TheFirstPressOnTheOtherDeviceCounts. Also review GPL-47's edits to InputStateComponent.kt, InputSampleSystem.kt, CharacterInputs.kt.
- Done when: the disabled test passes; engine.input.* and game.* green; review verdict.
