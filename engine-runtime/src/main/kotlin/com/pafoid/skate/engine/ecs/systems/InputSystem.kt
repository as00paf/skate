package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.events.ActionEvent
import com.pafoid.skate.engine.events.ActionPhase
import com.pafoid.skate.engine.events.EngineAction
import com.pafoid.skate.engine.events.GamepadConnected
import com.pafoid.skate.engine.events.GamepadDisconnected
import com.pafoid.skate.engine.events.PlayerDeviceConnected
import com.pafoid.skate.engine.events.PlayerDeviceLost
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionInputReader
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.ActionRecording
import com.pafoid.skate.engine.input.BindingListener
import com.pafoid.skate.engine.input.CursorCapture
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputContextStack
import com.pafoid.skate.engine.input.InputHistory
import com.pafoid.skate.engine.input.InputMappings
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.input.InputReader
import com.pafoid.skate.engine.input.InputSchemeTracker
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.input.InputTimelinePlayer
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.LocalPlayers
import com.pafoid.skate.engine.input.MouseButtons
import com.pafoid.skate.engine.input.PlayerBindingStore
import com.pafoid.skate.engine.input.PlayerBindings
import com.pafoid.skate.engine.input.ProjectActions
import com.pafoid.skate.engine.input.ProviderRawInput
import com.pafoid.skate.engine.input.RumbleManager
import com.pafoid.skate.engine.input.ScriptedActions
import com.pafoid.skate.engine.input.TypingGate
import com.pafoid.skate.engine.input.UiNavigationActions
import com.pafoid.skate.engine.input.profile

/**
 * Device and action plumbing: refreshes gamepads (hot-plug events), advances action edges, samples the
 * [history], publishes opt-in [ActionEvent]s and ticks rumble. It knows no game actions; gameplay code reads
 * [reader] (e.g. `InputSampleSystem`, the writer of `InputStateComponent`).
 */
class InputSystem(
    val inputProvider: InputProvider,
    private val eventSystem: EventSystem,
    readText: (String) -> String? = { null },
    warn: (String) -> Unit = {},
    val schemes: InputSchemeTracker = InputSchemeTracker(),
    private val activeCamera: () -> CameraComponent? = { null },
) : System() {
    override val phase: SystemPhase get() = SystemPhase.PRE_UPDATE

    override val runsInEditMode: Boolean get() = true

    /** So the pause menu can be driven. */
    override val runsWhilePaused get() = true

    /**
     * Action definitions and live bindings: the engine's UI navigation plus whatever presets and games register.
     * Rebind here, then call `mappings.storeBindings(actionMap)` to persist.
     */
    val actionMap: ActionMap = UiNavigationActions.register(ActionMap())

    /** Action values pressed from outside the devices: [playTimeline] fills them, [reader] reads them. */
    val scripted = ScriptedActions()

    /** Captures the next press for a rebind; every reader of this system sees the devices through its gate. */
    val bindingListener = BindingListener(ProviderRawInput(inputProvider))

    /** Where the player's own bindings are kept, read at each use; null keeps them in memory. */
    var playerBindingStore: () -> PlayerBindingStore? = { null }

    /** The bindings the player changed in the game; in effect while the scene plays. */
    val playerBindings = PlayerBindings(actionMap) { playerBindingStore() }

    /** True while the player types into a game text field: keys then press no action (see [TypingGate]). */
    var typing: () -> Boolean = { false }

    private val typingGate = TypingGate(ProviderRawInput(inputProvider)) { typing() }

    private val actionReader = ActionInputReader(
        bindingListener.gate(ProviderRawInput(inputProvider)), actionMap,
        deadZones = { mappings.deadZones }, schemes = schemes, scripted = scripted,
    ).also { it.typingGate = typingGate }

    /** The timeline [playTimeline] started, or null. */
    var timeline: InputTimelinePlayer? = null
        private set

    /**
     * Plays [timeline] from the next [update] on (its frame 0), replacing any timeline playing; each update steps it
     * once, before the devices and actions are sampled. Returns the actions it names that the
     * action map does not define (yet): the
     * caller reports them; those events change nothing.
     */
    fun playTimeline(timeline: InputTimeline): List<String> {
        stopTimeline()
        inputProvider.scripted.pads = timeline.pads
        this.timeline = InputTimelinePlayer(
            timeline, scripted, inputProvider::typeText, inputProvider.scripted,
        ) { player ->
            players.readerOrNull(player)?.scripted
        }
        return timeline.unknownActions(actionMap)
    }

    /**
     * The most simulated seconds one [update] advances the timeline by: the fixed loop's catch-up limit
     * (SystemManager `maxFixedSteps` x `fixedTimeStep` by default). A long real frame (the first Play frame after a
     * project load takes seconds) then cannot make a press and its release due on the same frame.
     */
    var maxTimelineStep: Float = DEFAULT_MAX_TIMELINE_STEP

    /** While true (the loading screen holds the game), [timeline] and [recording] wait with it. */
    var isGameLoading: () -> Boolean = { false }

    /** Stops the timeline and lets go of every scripted action, key and button. */
    fun stopTimeline() {
        timeline = null
        inputProvider.scripted.clear()
        scripted.clear()
        players.clearScripted()
    }

    /**
     * Records the resolved actions on each [update], after they are sampled: `recording.start()` ... `recording.stop()`
     * gives an [com.pafoid.skate.engine.input.InputActionRecorder] whose timeline [playTimeline] replays.
     */
    val recording = ActionRecording(actionMap)

    /** The single-player input: keyboard/mouse or the first pad. Menus and the pause menu read it in every game. */
    val reader: InputReader get() = actionReader

    /** Local multiplayer: each player's gamepad input (`players.reader(1)` is the second gamepad's). */
    val players =
        LocalPlayers(inputProvider, actionMap, actionReader.contexts, bindingListener::gate) { mappings.deadZones }

    /** The base stack is `gameplay` with `ui` above it. */
    val contexts: InputContextStack get() = actionReader.contexts

    val history = InputHistory()
    private var time = 0f

    /** The platform's motors ([InputBackend.rumble]): a no-op on desktop, where GLFW has no haptics API. */
    val rumble = RumbleManager(inputProvider.backend.rumble)

    /** Mouse look without a held button in player scenes; a game that manages the cursor itself turns it off. */
    val cursorCapture = CursorCapture()

    /**
     * Plays the project's rumble profile [id] ([InputMappings.rumbleProfiles]) on [pad]. False when no profile has
     * that id; nothing plays then.
     */
    fun playRumble(pad: Int, id: String): Boolean {
        val profile = mappings.rumbleProfiles.profile(id) ?: return false
        rumble.play(pad, profile)
        return true
    }

    val projectActions = ProjectActions(actionMap, readText, warn)

    var mappings: InputMappings = InputMappings()
        set(value) {
            field = value
            actionMap.loadProfile(value.bindings)
            projectActions.load(value.actionsPath)
        }

    fun reloadProjectActions() = projectActions.load(mappings.actionsPath)

    private var wasPlaying = false

    private var eventActions: List<String> = emptyList()
    private var eventActionsRevision = -1
    private val eventDown = HashMap<String, Boolean>()

    /** Gamepad init and the hot-plug listener run on the first [init] only: init runs again on every scene load. */
    private var gamepadsInitialized = false

    init {
        eventSystem.subscribe<EngineAction.ApplyMappings> { event -> mappings = event.mappings }
    }

    override fun init(scene: Scene) {
        super.init(scene)
        if (!gamepadsInitialized) {
            gamepadsInitialized = true
            inputProvider.initializeGamepad()
            inputProvider.gamepadListener.registry.addListener { e ->
                if (e.connected) {
                    eventSystem.publish(GamepadConnected(e.jid, e.name))
                } else {
                    rumble.stopAll()
                    eventSystem.publish(GamepadDisconnected(e.jid))
                }
            }
            inputProvider.players.addListener { e ->
                val event = if (e.connected) {
                    PlayerDeviceConnected(e.player, e.jid, e.name)
                } else {
                    PlayerDeviceLost(e.player, e.jid)
                }
                eventSystem.publish(event)
            }
        }
        eventDown.clear()
    }

    override fun update(dt: Float) {
        syncPlay()
        inputProvider.refreshGamepadState()
        val loading = isGameLoading()
        if (!loading) timeline?.step(simulatedStep(dt, maxTimelineStep))
        bindingListener.update(dt)
        typingGate.update()
        actionReader.update()
        players.update()
        if (!loading) recording.frame(dt, actionReader)
        time += dt
        history.sample(time)
        rumble.update(dt)
        publishActionEvents()
        syncCursorCapture()
    }

    private fun syncCursorCapture() {
        val mode = cursorCapture.update(
            wanted = playerLooking(),
            escapePressed = actionReader.wasKeyPressed(Keys.ESCAPE),
            clickedInView = actionReader.wasMouseButtonPressed(MouseButtons.LEFT),
        ) ?: return
        inputProvider.setCursorMode(mode)
    }

    /** The scene plays and the active camera follows (or is the eyes of) an enabled, locally driven character. */
    private fun playerLooking(): Boolean {
        if (!scene.isRunning || scene.isPaused || !actionReader.isContextActive(InputContext.GAMEPLAY)) return false
        val camera = activeCamera()?.gameObject ?: return false
        val target = camera.getComponent<FollowCameraComponent>()?.takeIf { it.enabled }?.targetName
            ?: camera.getComponent<FirstPersonCameraComponent>()?.takeIf { it.enabled && it.look }?.targetName
            ?: return false
        val state = scene.findFirstByName(target, exclude = camera)?.getComponent<InputStateComponent>() ?: return false
        return state.enabled && state.source == InputSource.LOCAL
    }

    /**
     * Holds the project's "active at start" contexts, and the player's bindings, exactly while the scene plays (editor
     * Play or export).
     */
    private fun syncPlay() {
        val playing = scene.isRunning
        if (playing && !wasPlaying) playerBindings.start()
        if (!playing && wasPlaying) {
            bindingListener.cancel()
            playerBindings.stop()
        }
        if (playing && !wasPlaying && projectActions.loadPending) reloadProjectActions()
        wasPlaying = playing
        if (playing && !projectActions.holdsStartContexts) projectActions.pushStartContexts(contexts)
        else if (!playing && projectActions.holdsStartContexts) projectActions.popStartContexts(contexts)
    }

    private fun publishActionEvents() {
        if (eventActionsRevision != actionMap.revision) {
            eventActions = actionMap.definitions().filter { it.publishEvents }.map { it.id }
            eventActionsRevision = actionMap.revision
        }
        for (id in eventActions) {
            val down = reader.isActionDown(id)
            val was = eventDown[id] ?: false
            if (down && !was) eventSystem.publish(ActionEvent(id, ActionPhase.STARTED, reader.actionValue(id)))
            else if (!down && was) eventSystem.publish(ActionEvent(id, ActionPhase.CANCELED, 0f))
            eventDown[id] = down
        }
    }

    companion object {
        /** SystemManager's default catch-up limit: 5 fixed steps of 1/60 s. */
        const val DEFAULT_MAX_TIMELINE_STEP = 5f / 60f

        /** The simulated seconds a frame of real length [dt] advances by: [dt] capped to [max], never negative. */
        fun simulatedStep(dt: Float, max: Float): Float = dt.coerceIn(0f, max.coerceAtLeast(0f))
    }
}
