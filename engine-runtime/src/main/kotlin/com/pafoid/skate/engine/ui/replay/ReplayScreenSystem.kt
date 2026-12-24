package com.pafoid.skate.engine.ui.replay

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.gameplay.replay.ReplayCameraMode
import com.pafoid.skate.engine.gameplay.replay.ReplayCameraSystem
import com.pafoid.skate.engine.gameplay.replay.ReplayOptions
import com.pafoid.skate.engine.gameplay.replay.SceneReplaySystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ContextBlocking
import com.pafoid.skate.engine.input.ContextHandle
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputContextStack
import com.pafoid.skate.engine.input.InputScheme
import com.pafoid.skate.engine.render.video.VideoPreset
import com.pafoid.skate.engine.ui.PauseMenu
import com.pafoid.skate.engine.ui.PauseMenuReplay
import com.pafoid.skate.engine.ui.PauseMenuSystem
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UiLayoutSystem

/** What the Replay screen reads from the engine. The replay systems are looked up on use: a project may lack them. */
class ReplayScreenSources(
    val recording: () -> SceneReplaySystem?,
    val cameras: () -> ReplayCameraSystem?,
    val inputContexts: () -> InputContextStack? = { null },
    val scheme: () -> InputScheme = { InputScheme.KEYBOARD_MOUSE },
    val options: () -> ReplayOptions = { ReplayOptions() },
)

/**
 * The Replay screen the pause menu opens: it plays the scene's recording back with a timeline, speeds, cameras and
 * clip marks, and exports the clip to a video through [video]. Closing it returns to the pause menu, with the game
 * where it was paused; a screen the game opened without the menu ([ReplayRequestSystem]) returns to the game. The
 * screen's object exists only while it is open and is never saved.
 *
 * The recording holds no UI, so the HUD shows the moment the game was paused. [ReplayOptions.hud] says whether the
 * screen opens with it; the player can change that.
 */
class ReplayScreenSystem(
    private val pauseMenu: PauseMenuSystem,
    private val video: ReplayVideoExport,
    private val sources: ReplayScreenSources,
) : System(), PauseMenuReplay {
    override val runsInEditMode: Boolean get() = true
    override val phase = SystemPhase.LATE_UPDATE
    override val runsBefore get() = listOf(UiLayoutSystem::class)
    override val runsWhilePaused get() = true

    private var session: ReplayScreenSession? = null
    private var modalInput: ContextHandle? = null
    private var openedFromMenu = false

    override val isAvailable: Boolean get() = sources.recording()?.recorder != null && !video.isRunning

    override val isOpen: Boolean get() = session != null

    /** The page shown; null while the screen is closed. */
    val page: ReplayPage? get() = session?.page

    override fun open() {
        if (isOpen || video.isRunning || !scene.isRunning) return
        val playback = scene.replay ?: sources.recording()?.playback() ?: return
        openedFromMenu = pauseMenu.freezesGame
        pauseMenu.close()
        scene.replay = playback
        modalInput = sources.inputContexts()
            ?.push(InputContext.UI, MODAL_PRIORITY, ContextBlocking.ALL, owner = "replay-screen")
        session = ReplayScreenSession(ReplayTransport(playback), scene.name, video, sources, ::close).also {
            it.root.isRuntimeOnly = true
            scene.addChild(it.root)
        }
    }

    /** One step back, as Esc or gamepad B: the controls, then out of the screen. */
    override fun back() {
        session?.back()
    }

    /** Leaves the replay, back to the pause menu when it was opened from there. */
    fun close() {
        val watched = session?.transport?.playback ?: return
        dismiss()
        if (scene.replay === watched) scene.replay = null
        if (!openedFromMenu) return
        pauseMenu.open()
        pauseMenu.menu?.let { PauseMenu.find(it, PauseMenu.REPLAY) }?.getComponent<UIElementComponent>()?.requestFocus()
    }

    /**
     * Whether [canvas] is drawn now: over a replay the game's own UI only when the player shows it, and in the video
     * never this screen.
     */
    fun shows(canvas: GameObject): Boolean {
        val open = session ?: return true
        return if (canvas === open.root) !video.isRendering else open.hud
    }

    private fun dismiss() {
        val open = session ?: return
        session = null
        open.end()
        open.root.parent?.removeChild(open.root)
        modalInput?.let { sources.inputContexts()?.pop(it) }
        modalInput = null
    }

    override fun init(scene: Scene) {
        dismiss()
        super.init(scene)
    }

    override fun update(dt: Float) {
        val open = session ?: return
        when {
            !scene.isRunning || scene.replay !== open.transport.playback -> dismiss()
            !video.isRendering -> open.update()
        }
    }

    override fun destroy() {
        dismiss()
        super.destroy()
    }

    private companion object {
        const val MODAL_PRIORITY = 1_000_000
    }
}

internal class ReplayScreenSession(
    val transport: ReplayTransport,
    private val sceneName: String,
    private val video: ReplayVideoExport,
    private val sources: ReplayScreenSources,
    private val onClose: () -> Unit,
) {
    private val view = ReplayScreenView(ReplayScreen.create())
    private val camera: ReplayCameraMode get() = sources.cameras()?.mode ?: ReplayCameraMode.GAME

    val root: GameObject get() = view.root
    val page: ReplayPage get() = view.page

    var hud = sources.options().hud
        private set

    /** The seconds the scene asked for, when the recording had no memory for them all. */
    private val askedSeconds: Double? = sources.recording()?.recorder
        ?.takeIf { it.buffer === transport.playback.buffer && it.limitedBy != null }
        ?.settings?.seconds?.toDouble()

    init {
        wireControls()
        wireExport()
        show(ReplayPage.WATCH)
    }

    private fun wireControls() {
        root.getComponent<UICanvasComponent>()?.onCancel = ::back
        view.timeline.onValueChanged = { transport.scrub(it.toDouble()) }
        click(ReplayScreen.PLAY) { transport.togglePlaying() }
        click(ReplayScreen.MARK_START) { transport.markStart() }
        click(ReplayScreen.MARK_END) { transport.markEnd() }
        click(ReplayScreen.CLEAR_MARKS) { transport.clearMarks() }
        click(ReplayScreen.HUD) { hud = !hud }
        click(ReplayScreen.HIDE_CONTROLS) { show(ReplayPage.CLEAR) }
        click(ReplayScreen.SHOW_CONTROLS) { back() }
        click(ReplayScreen.BACK) { back() }
        click(ReplayScreen.SPEED) { transport.nextSpeed() }
        click(ReplayScreen.CAMERA) {
            val modes = ReplayCameraMode.entries
            sources.cameras()?.select(modes[(camera.ordinal + 1) % modes.size])
        }
    }

    private fun wireExport() {
        click(ReplayScreen.EXPORT) {
            transport.pause()
            showPresets()
        }
        click(ReplayScreen.PRESETS_BACK) { back() }
        click(ReplayScreen.CANCEL) { back() }
        click(ReplayScreen.DONE) { back() }
        click(ReplayScreen.SHOW_IN_FOLDER) {
            (video.state as? ReplayVideoState.Saved)?.let { video.showInFolder?.invoke(it.video.uri) }
        }
        VideoPreset.entries.forEach { preset -> click(ReplayScreen.presetButton(preset)) { export(preset) } }
    }

    private fun click(name: String, action: () -> Unit) {
        view.button(name).onClick = action
    }

    private fun show(page: ReplayPage, focus: String = page.firstFocus) {
        view.show(page, focus)
        sources.cameras()?.acceptsInput = page == ReplayPage.WATCH || page == ReplayPage.CLEAR
    }

    private fun showPresets() = show(ReplayPage.PRESETS, ReplayScreen.presetButton(sources.options().preset))

    private fun export(preset: VideoPreset) {
        val clip = ReplayClip(transport.playback, transport.clipStart, transport.clipEnd, sceneName, hud)
        show(ReplayPage.PROGRESS)
        video.start(clip, preset)
        sources.cameras()?.cut()
    }

    fun back() = when (page) {
        ReplayPage.WATCH -> onClose()
        ReplayPage.CLEAR -> show(ReplayPage.WATCH, ReplayScreen.HIDE_CONTROLS)
        ReplayPage.PRESETS -> show(ReplayPage.WATCH, ReplayScreen.EXPORT)
        ReplayPage.PROGRESS -> video.cancel()
        ReplayPage.RESULT -> {
            val retry = video.state is ReplayVideoState.Failed
            if (retry) showPresets() else show(ReplayPage.WATCH)
        }
    }

    fun update() {
        when (page) {
            ReplayPage.WATCH -> view.watch(
                transport, ReplayWatchView(camera, hud, video.isAvailable, sources.scheme(), askedSeconds),
            )
            ReplayPage.PRESETS -> view.presets(transport.clipSeconds, camera, hud)
            ReplayPage.PROGRESS -> followExport()
            ReplayPage.CLEAR, ReplayPage.RESULT -> Unit
        }
    }

    private fun followExport() {
        when (val state = video.state) {
            is ReplayVideoState.Running -> view.progress(state)
            is ReplayVideoState.Saved -> {
                view.saved(state, video.showInFolder != null)
                show(ReplayPage.RESULT)
            }
            is ReplayVideoState.Failed -> {
                view.failed(state)
                show(ReplayPage.RESULT)
            }
            ReplayVideoState.Idle -> showPresets()
        }
    }

    fun end() {
        video.cancel()
        sources.cameras()?.acceptsInput = true
    }
}
