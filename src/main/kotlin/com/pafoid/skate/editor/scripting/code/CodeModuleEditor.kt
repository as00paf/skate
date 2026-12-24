package com.pafoid.skate.editor.scripting.code

import com.pafoid.skate.engine.ecs.Scene

class CodeModuleEditor(
    val scenes: () -> List<Scene>,
    val onState: (CodeState) -> Unit = {},
    val dropOldSteps: () -> Int = { 0 },
    val log: (String, isError: Boolean) -> Unit = { _, _ -> },
)
