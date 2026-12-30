package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.Scene

internal fun Scene.startArenaAtOnce() {
    removeChild(children.single { it.name == Instructions.CANVAS })
}
