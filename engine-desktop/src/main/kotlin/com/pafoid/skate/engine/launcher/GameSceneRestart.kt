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
 * and gets a new one. The game's lives as long as its engine; a host that plays many runs on one engine (the
 * editor's `scene.run`) [close]s it after each run, so it keeps no snapshot of an old one.
 */
class GameSceneRestart(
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

    /**
     * Restores the current scene; false when no scene is open. The restored scene keeps the same snapshot, so the next
     * restart goes back to the same point.
     */
    fun restart(): Boolean {
        val current = sceneManager.currentScene ?: return false
        val snapshot = snapshots.remove(current) ?: ScenePlaySnapshot.capture(current, serializer)
        restoring = true
        val fresh = try {
            snapshot.restore(sceneManager, serializer, current)
        } finally {
            restoring = false
        }
        snapshots[fresh] = snapshot
        return true
    }

    private fun remember(scene: Scene) {
        snapshots.getOrPut(scene) { ScenePlaySnapshot.capture(scene, serializer) }
    }

    /** Stops following scene changes and drops every snapshot; [restart] then captures the current scene anew. */
    override fun close() {
        events.unsubscribe(SceneAction.Changed::class, onChanged)
        events.unsubscribe(SceneAction.Closed::class, onClosed)
        snapshots.clear()
    }
}
