package com.pafoid.skate.engine.launcher

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.events.SceneAction
import java.util.IdentityHashMap

/**
 * The exported game's Restart (pause menu and `ctx.scene.restart()`): the current scene goes back to how it was
 * when it first became current, so a restart after a script switched scenes restores that scene, not the start
 * scene. Each open scene keeps its snapshot until it closes; a scene loaded again from the pack is a new scene
 * and gets a new one.
 */
class GameSceneRestart(
    private val sceneManager: SceneManager,
    private val serializer: Serializer,
    events: EventSystem,
) {
    private val snapshots = IdentityHashMap<Scene, ScenePlaySnapshot>()
    private var restoring = false

    init {
        sceneManager.currentScene?.let(::remember)
        events.subscribe<SceneAction.Changed> { if (!restoring) remember(it.scene) }
        events.subscribe<SceneAction.Closed> { snapshots.remove(it.scene) }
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
}
