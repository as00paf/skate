package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.ecs.systems.TerrainStreamingSystem
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector4f
import java.util.concurrent.CompletableFuture
import java.lang.System as JSystem

private const val SHOW_DELAY_NANOS = 150_000_000L
private const val TIMEOUT_NANOS = 30_000_000_000L
private const val SCRIPT_TIMEOUT_NANOS = 120_000_000_000L
private const val NANOS_PER_SECOND = 1_000_000_000L

/**
 * The runtime loading screen shown while the spawn area streams in and the scripts compile: an opaque canvas with a
 * title. [TITLE_KEY] lives in the game tables: the editor's own `loading.title` is not shipped in game.bin.
 */
object LoadingOverlay {
    const val NAME = "LoadingScreen"
    const val TITLE_KEY = "loading.game.title"

    fun create(): GameObject = GameObject(NAME).apply {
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

/** How long [SpawnLoadingSystem] waits, in nanoseconds of [now]. */
class LoadingTimer(
    /** A wait shorter than this shows no loading screen. */
    val showDelayNanos: Long = SHOW_DELAY_NANOS,
    val timeoutNanos: Long = TIMEOUT_NANOS,
    /** For the scripts: a cold Kotlin compile is slow. */
    val scriptTimeoutNanos: Long = SCRIPT_TIMEOUT_NANOS,
    val now: () -> Long = JSystem::nanoTime,
)

/**
 * Holds the first simulated frame until the spawn area is loaded, the scene's scripts have compiled (or failed to) and
 * the exported game's splash is gone ([splashShowing]; the loading goes on under it), identically in editor Play and in
 * the exported game. When the scene starts playing (Play, game start) or a scene
 * loads while playing (Restart, a scene switch), it calls [prefetch] (the terrain streaming prefetch around the camera
 * and every `StreamingFocus`) once and [loadScripts] each frame, freezes the simulation through [setFrozen] and waits.
 * Frozen, only the systems that run while paused update, terrain building and streaming among them, so chunks keep
 * arriving while physics, animation and gameplay wait. If the wait lasts longer than [LoadingTimer.showDelayNanos],
 * the [LoadingOverlay] covers the view, so a quick load does not flash it. After the [timer]'s limits it gives up
 * (reported once) rather than holding the game forever.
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
    /** Compiles the scene's scripts without running them; true once none is left to wait for. */
    private val loadScripts: () -> Boolean = { true },
    private val timer: LoadingTimer = LoadingTimer(),
    private val report: (String) -> Unit = {},
) : System() {
    override val phase: SystemPhase get() = SystemPhase.PRE_UPDATE

    override val runsInEditMode: Boolean get() = true

    override val runsAfter get() = listOf(TerrainStreamingSystem::class)
    override val runsWhilePaused get() = true

    val overlay: GameObject = LoadingOverlay.create().also { it.isRuntimeOnly = true }
    private val canvas = overlay.requireComponent<UICanvasComponent>()

    /** The exported game's splash still covers the view. */
    var splashShowing: () -> Boolean = { false }

    private var wasPlaying = false
    private var armed = false
    private var waiting: CompletableFuture<Unit>? = null
    private var waitsForScripts = false
    private var waitsForSplash = false
    private var held = false
    private var startedAt = 0L

    val isLoading: Boolean get() = waiting != null || waitsForScripts || waitsForSplash || armed

    val isOverlayVisible: Boolean get() = canvas.visible

    override fun init(scene: Scene) {
        super.init(scene)
        finish(unfreeze = false)
        if (overlay.parent != null && overlay.parent !== scene) overlay.parent?.removeChild(overlay)
        armed = playing()
        wasPlaying = armed
    }

    override fun update(dt: Float) {
        val now = playing()
        if (now && !wasPlaying) armed = true
        if (!now && wasPlaying) finish(unfreeze = false)
        wasPlaying = now
        if (!now) return

        if (armed) {
            armed = false
            waiting = prefetch()
            waitsForScripts = true
            waitsForSplash = true
            startedAt = timer.now()
        }
        if (!isLoading) return
        val elapsed = timer.now() - startedAt
        if (!waitsForTerrain(elapsed)) waiting = null
        waitsForScripts = waitsForScripts && waitsForScripts(elapsed)
        waitsForSplash = waitsForSplash && splashShowing()
        if (isLoading) {
            held = true
            setFrozen(true)
            if (elapsed >= timer.showDelayNanos) show()
        } else {
            finish(unfreeze = true)
        }
    }

    private fun waitsForTerrain(elapsed: Long): Boolean {
        val future = waiting ?: return false
        val late = !future.isDone && elapsed >= timer.timeoutNanos
        if (late) {
            report("Loading the spawn area took more than ${timer.timeoutNanos / NANOS_PER_SECOND} s; starting anyway")
            future.cancel(false)
        }
        return !future.isDone && !late
    }

    private fun waitsForScripts(elapsed: Long): Boolean {
        val ready = loadScripts()
        val late = !ready && elapsed >= timer.scriptTimeoutNanos
        if (late) {
            val limit = timer.scriptTimeoutNanos / NANOS_PER_SECOND
            report("Compiling the scripts took more than $limit s; starting without them")
        }
        return !ready && !late
    }

    private fun show() {
        if (overlay.parent !== scene) scene.addChild(overlay)
        canvas.visible = true
    }

    private fun finish(unfreeze: Boolean) {
        val wasHeld = held
        held = false
        waiting?.cancel(false)
        waiting = null
        waitsForScripts = false
        waitsForSplash = false
        armed = false
        canvas.visible = false
        overlay.parent?.removeChild(overlay)
        if (wasHeld && unfreeze) setFrozen(false)
    }

    override fun destroy() {
        finish(unfreeze = false)
        super.destroy()
    }
}
