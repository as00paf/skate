package com.pafoid.skate.editor.imgui

import com.pafoid.skate.engine.ecs.Scene

class SceneTabSync {
    private var lastActive: Scene? = null
    private var syncing = false

    fun beginFrame(active: Scene?) {
        if (active !== lastActive) {
            lastActive = active
            syncing = active != null
        }
    }

    fun forceSelect(scene: Scene): Boolean = syncing && scene === lastActive

    fun onTabShown(scene: Scene): Scene? {
        if (syncing) {
            if (scene === lastActive) syncing = false
            return null
        }
        return scene.takeIf { it !== lastActive }
    }
}
