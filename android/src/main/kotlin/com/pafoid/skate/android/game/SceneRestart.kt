package com.pafoid.skate.android.game

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.events.SceneAction
import java.util.IdentityHashMap

class SceneRestart(private val engine: Engine) {
    private val sceneManager = engine.sceneManager
    private val snapshots = IdentityHashMap<Scene, ScenePlaySnapshot>()
    private var restoring = false

    init {
        sceneManager.currentScene?.let(::remember)
        engine.eventSystem.subscribe<SceneAction.Changed> { if (!restoring) remember(it.scene) }
        engine.eventSystem.subscribe<SceneAction.Closed> { snapshots.remove(it.scene) }
    }

    fun restart() {
        val current = sceneManager.currentScene ?: return
        val snapshot = snapshots[current] ?: capture(current)
        restoring = true
        val fresh = try {
            snapshot.restore(sceneManager, engine.serializer, current)
        } finally {
            restoring = false
        }
        snapshots.remove(current)
        snapshots[fresh] = snapshot
    }

    private fun remember(scene: Scene) {
        snapshots.getOrPut(scene) { capture(scene) }
    }

    private fun capture(scene: Scene) = ScenePlaySnapshot.capture(scene, engine.serializer)
}
