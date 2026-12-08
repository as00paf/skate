package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.events.ActionEvent
import com.pafoid.skate.engine.events.ActionPhase
import com.pafoid.skate.engine.events.EngineAction
import com.pafoid.skate.engine.events.GamepadConnected
import com.pafoid.skate.engine.events.GamepadDisconnected
import com.pafoid.skate.engine.input.ActionInputReader
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputContextStack
import com.pafoid.skate.engine.input.InputHistory
import com.pafoid.skate.engine.input.InputMappings
import com.pafoid.skate.engine.input.profile
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.input.InputSchemeTracker
import com.pafoid.skate.engine.input.ProjectActions
import com.pafoid.skate.engine.input.InputReader
import com.pafoid.skate.engine.input.ProviderRawInput
import com.pafoid.skate.engine.input.RumbleManager
import com.pafoid.skate.engine.input.UiNavigationActions

/**
 * Device and action plumbing (INP-10): refreshes gamepads (hot-plug events), advances action edges, samples the
 * [history], publishes opt-in [ActionEvent]s and ticks rumble. It knows no game actions; gameplay code reads
 * [reader] (e.g. `InputSampleSystem`, the writer of `InputStateComponent`).
 */
class InputSystem(
    val inputProvider: InputProvider,
    private val eventSystem: EventSystem,
    /** Reads a project asset (`AssetsManager.readText`); used to load the project's own actions (INP-11). */
    readText: (String) -> String? = { null },
    warn: (String) -> Unit = {},
    /** Which device family drives the actions (INP-20): the last used one, or the one a setting pins. */
    val schemes: InputSchemeTracker = InputSchemeTracker(),
) : System(priority = ExecutionPriority.EARLY) {

    /** Keeps reading actions while paused so the pause menu can be driven. */
    override val runsWhilePaused get() = true

    /**
     * Action definitions and live bindings: the engine's UI navigation plus whatever presets and games register.
     * Rebind here, then call `mappings.storeBindings(actionMap)` to persist.
     */
    val actionMap: ActionMap = UiNavigationActions.register(ActionMap())

    private val actionReader =
        ActionInputReader(ProviderRawInput(inputProvider), actionMap, deadZones = { mappings.deadZones }, schemes = schemes)

    /** Editor-independent key/action read API for scripts and runtime code. */
    val reader: InputReader get() = actionReader

    /** Prioritized input contexts; the base stack is `gameplay` with `ui` above it. Push/pop to change. */
    val contexts: InputContextStack get() = actionReader.contexts

    /** Time history of tracked 2D sources (gestures); sampled once per update, nothing tracked by default. */
    val history = InputHistory()
    private var time = 0f

    /** Controller rumble. Unsupported (no-op) until a backend is assigned: GLFW has no haptics API. */
    val rumble = RumbleManager()

    /**
     * Plays the project's rumble profile [id] (INP-17, [InputMappings.rumbleProfiles]) on [pad]. False when no
     * profile has that id; nothing plays then.
     */
    fun playRumble(pad: Int, id: String): Boolean {
        val profile = mappings.rumbleProfiles.profile(id) ?: return false
        rumble.play(pad, profile)
        return true
    }

    /** The project's own actions and contexts (INP-11), loaded from [InputMappings.actionsPath]. */
    val projectActions = ProjectActions(actionMap, readText, warn)

    var mappings: InputMappings = InputMappings()
        set(value) {
            field = value
            actionMap.loadProfile(value.bindings)
            projectActions.load(value.actionsPath)
        }

    /** Reads the project actions again from [InputMappings.actionsPath] (e.g. after the project's files changed). */
    fun reloadProjectActions() = projectActions.load(mappings.actionsPath)

    private var wasPlaying = false

    private var eventActions: List<String> = emptyList()
    private var eventActionsRevision = -1
    private val eventDown = HashMap<String, Boolean>()

    /** Gamepad init and the hot-plug listener run on the first [init] only: init runs again on every scene load. */
    private var gamepadsInitialized = false

    init {
        // INP-19: once per engine, not per scene load, so it also applies before the first scene is loaded.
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
        }
        eventDown.clear()
    }

    override fun update(dt: Float) {
        syncStartContexts()
        inputProvider.refreshGamepadState()
        actionReader.update()
        time += dt
        history.sample(time)
        rumble.update(dt)
        publishActionEvents()
    }

    /** Holds the project's "active at start" contexts exactly while the scene plays (editor Play or export). */
    private fun syncStartContexts() {
        val playing = scene.isRunning
        // ECS-26: the mappings can arrive before the project folder or the exported pack can be read (the exported
        // game opens the pack after applying them). Retry once per Play start while the last load found no file.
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
}
