package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.events.SceneAction
import java.util.IdentityHashMap

/**
 * Restart for one run of `scene.run` or `scene.capture`, as the exported game's
 * `GameSceneRestart`: the current scene goes back to how it was when it first became current in the run,
 * so a restart after a script switched scenes restores that scene. Unlike the game's, which lives as long as its
 * engine, it is [close]d after the run: a session's play engine plays many runs and keeps no snapshot of an old one.
 */
class PlaySceneRestart(
    private val sceneManager: SceneManager,
    private val serializer: Serializer,
    private val events: EventSystem,
) : AutoCloseable {
    private val snapshots = IdentityHashMap<Scene, ScenePlaySnapshot>()
    private var restoring = false
    private val onChanged: (SceneAction.Changed) -> Unit = { if (!restoring) remember(it.scene) }
    private val onClosed: (SceneAction.Closed) -> Unit = { snapshots.remove(it.scene) }

    init {
        sceneManager.currentScene?.let(::remember)
        events.subscribe(SceneAction.Changed::class, onChanged)
        events.subscribe(SceneAction.Closed::class, onClosed)
    }

    /** Restores the current scene; false when no scene is open. */
    fun restart(): Boolean {
        val current = sceneManager.currentScene ?: return false
        val snapshot = snapshots.remove(current) ?: ScenePlaySnapshot.capture(current, serializer)
        restoring = true
        val fresh = try {
            snapshot.restore(sceneManager, serializer, current)
        } finally {
            restoring = false
        }
        // The restored scene is the snapshot's state: the next restart goes back to the same point.
        snapshots[fresh] = snapshot
        return true
    }

    private fun remember(scene: Scene) {
        snapshots.getOrPut(scene) { ScenePlaySnapshot.capture(scene, serializer) }
    }

    override fun close() {
        events.unsubscribe(SceneAction.Changed::class, onChanged)
        events.unsubscribe(SceneAction.Closed::class, onClosed)
        snapshots.clear()
    }
}
