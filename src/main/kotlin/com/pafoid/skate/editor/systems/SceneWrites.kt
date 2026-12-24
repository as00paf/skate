package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.core.Engine

fun Engine.afterSceneWrites(proceed: () -> Unit) {
    jobSystem.runIO {
        sceneManager.flushSaves()
        jobSystem.runOnMain { proceed() }
    }
}
