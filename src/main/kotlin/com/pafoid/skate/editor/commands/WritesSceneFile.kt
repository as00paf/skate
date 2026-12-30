package com.pafoid.skate.editor.commands

import com.pafoid.skate.engine.ecs.Scene

interface WritesSceneFile : Command {
    val writtenScene: Scene?
}
