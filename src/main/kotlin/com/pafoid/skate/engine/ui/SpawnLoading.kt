package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.ecs.systems.TerrainStreamingSystem
import com.pafoid.skate.engine.getComponent
import org.joml.Vector4f
import java.util.concurrent.CompletableFuture

/**
 * The runtime loading screen shown while the spawn area streams in (GUI-19): an opaque canvas with a title. [TITLE_KEY]
 * lives in the game tables: the editor's own `loading.title` is not shipped in game.bin.
 */
object LoadingOverlay {
    const val NAME = "LoadingScreen"
    const val TITLE_KEY = "loading.game.title"

    fun create(): GameObject = GameObject(NAME).apply {
        // Above the pause menu (100): nothing of the scene shows until it is ready.
        addComponent(UICanvasComponent(sortOrder = 200, visible = false, modal = true))
        addComponent(UIElementComponent().stretched())
        addChild(GameObject("Background").apply {
            addComponent(UIElementComponent().stretched())
            addComponent(UIImageComponent(tint = Vector4f(0.05f, 0.05f, 0.07f, 1f)))
        })
        addChild(GameObject("Title").apply {
            addComponent(UIElementComponent().placed(0.5f, 0.5f, 0f, 0f, 800f, 90f))
            addComponent(UITextComponent(key = TITLE_KEY, fontSize = 64f, alignX = 0.5f))
        })
    }
}

/**
 * Holds the first simulated frame until the spawn area is loaded (GUI-19), identically in editor Play and in the
 * exported game. When the scene starts playing (Play, game start) or a scene loads while playing (Restart, a scene
 * switch), it calls [prefetch] (the terrain streaming prefetch around the camera and every `StreamingFocus`), freezes
 * the simulation through [setFrozen] and waits. Frozen, only the systems that run while paused update, terrain building
 * and streaming among them, so chunks keep arriving while physics, animation and gameplay wait. If the wait lasts
 * longer than [showDelayNanos], the [LoadingOverlay] covers the view, so a quick load does not flash it.
 * After [timeoutNanos] it gives up (reported once) rather than holding the game forever.
 *
 * Runs early, right after [TerrainStreamingSystem] in the same phase, so a terrain built this frame is prefetched this
 * frame and no fixed physics step runs before the freeze.
 */
class SpawnLoadingSystem(
    /** Whether the host is in Play (the engine's runtime flag; `Scene.isRunning` lags it by one frame). */
    private val playing: () -> Boolean,
    private val setFrozen: (Boolean) -> Unit,
    /** Starts loading the spawn area; null when nothing streams. */
    private val prefetch: () -> CompletableFuture<Unit>?,
    private val clock: () -> Long = java.lang.System::nanoTime,
    private val showDelayNanos: Long = SHOW_DELAY_NANOS,
    private val timeoutNanos: Long = TIMEOUT_NANOS,
    private val report: (String) -> Unit = {},
) : System(priority = ExecutionPriority.EARLY) {
    override val runsAfter get() = listOf(TerrainStreamingSystem::class)
    override val runsWhilePaused get() = true

    val overlay: GameObject = LoadingOverlay.create()
    private val canvas = overlay.getComponent<UICanvasComponent>()!!

    private var wasPlaying = false
    private var armed = false
    private var waiting: CompletableFuture<Unit>? = null
    private var startedAt = 0L

    /** True while the first frame is held for the spawn area. */
    val isLoading: Boolean get() = waiting != null || armed

    val isOverlayVisible: Boolean get() = canvas.visible

    override fun init(scene: Scene) {
        super.init(scene)
        // A new scene (Restart, a switch): drop the old wait, the overlay leaves the old scene.
        finish(unfreeze = false)
        if (overlay.parent != null && overlay.parent !== scene) overlay.parent?.removeChild(overlay)
        // Loading a scene clears the pause; while playing, the new scene's spawn area loads first.
        armed = playing()
        wasPlaying = armed
    }

    override fun update(dt: Float) {
        val now = playing()
        if (now && !wasPlaying) armed = true
        if (!now && wasPlaying) finish(unfreeze = false) // Stop restores the scene and clears the pause itself
        wasPlaying = now
        if (!now) return

        if (armed) {
            armed = false
            val future = prefetch()?.takeUnless { it.isDone } ?: return
            waiting = future
            startedAt = clock()
        }
        val future = waiting ?: return
        val elapsed = clock() - startedAt
        when {
            future.isDone -> finish(unfreeze = true)
            elapsed >= timeoutNanos -> {
                report("Loading the spawn area took more than ${timeoutNanos / 1_000_000_000L} s; starting anyway")
                finish(unfreeze = true)
            }
            else -> {
                // Held again every frame: closing the pause menu meanwhile must not start the game early.
                setFrozen(true)
                if (elapsed >= showDelayNanos) show()
            }
        }
    }

    private fun show() {
        if (overlay.parent !== scene) scene.addChild(overlay)
        canvas.visible = true
    }

    private fun finish(unfreeze: Boolean) {
        val held = waiting != null
        waiting?.cancel(false)
        waiting = null
        armed = false
        canvas.visible = false
        overlay.parent?.removeChild(overlay)
        if (held && unfreeze) setFrozen(false)
    }

    override fun destroy() {
        finish(unfreeze = false)
        super.destroy()
    }

    companion object {
        const val SHOW_DELAY_NANOS = 150_000_000L
        const val TIMEOUT_NANOS = 30_000_000_000L
    }
}
