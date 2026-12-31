package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ActionValue
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.gameplay.ActionQuery
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.InputContextLeases
import com.pafoid.skate.engine.gameplay.InputContextRequest
import com.pafoid.skate.engine.gameplay.LookTuning
import com.pafoid.skate.engine.gameplay.combat.isCorpse
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionInputReader
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputContextStack
import com.pafoid.skate.engine.input.InputReader
import com.pafoid.skate.engine.input.InputScheme
import com.pafoid.skate.engine.input.ProjectContext
import com.pafoid.skate.engine.utils.CameraMotion
import java.util.Collections
import java.util.IdentityHashMap

/**
 * The one writer of [InputStateComponent]. Every frame of a running scene it fills each enabled outermost
 * [InputSource.LOCAL] state from [reader]: the built-in [CharacterActions] fields, and [InputStateComponent.actions]
 * for the state's action ids. [InputSource.NONE] states are kept neutral; [InputSource.NETWORK] and [InputSource.AI]
 * states are not touched (their driver writes them). A dead character's LOCAL state is neutral, but keeps its contexts.
 *
 * Contexts: each LOCAL state's [InputStateComponent.contexts] are held on [contexts] while its object is enabled and
 * the scene plays; [holdContexts] adds what a system wants for a state while some gameplay state lasts (riding).
 * Everything is released when play stops, a scene loads or the object leaves or is disabled.
 *
 * Also applies the registered [ActionPresets] to [actionMap] (scene start and after a preset change).
 */
class InputSampleSystem(
    private val reader: InputReader,
    contexts: InputContextStack? = null,
    private val actionMap: ActionMap? = null,
    /** Null: built-in priority and blocking. */
    private val projectContext: (String) -> ProjectContext? = { null },
    /** Null when the reader reads every device. */
    private val activeScheme: () -> InputScheme? = { (reader as? ActionInputReader)?.schemes?.active },
    /** Player n's gamepad input, for states with [InputStateComponent.player] n; null keeps such a state neutral. */
    private val playerReader: (Int) -> InputReader? = { null },
) : System() {
    override val phase: SystemPhase get() = SystemPhase.PRE_UPDATE

    override val runsInEditMode: Boolean get() = true

    override val runsAfter get() = listOf(InputSystem::class)

    private val leases: InputContextLeases? = contexts?.let(::InputContextLeases)

    /** Identity keys for the leases (the component is a data class: two fresh states are `equals`). */
    private class Owner
    private class Owners(val declared: Owner = Owner(), val wished: Owner = Owner()) {
        var look = LookTuning()
        var silent = false
        var ids: List<String> = emptyList()
        var requests: List<InputContextRequest> = emptyList()
        var wish: List<InputContextRequest> = emptyList()
    }

    private val owners = IdentityHashMap<InputStateComponent, Owners>()
    private val live = HashSet<Any>()
    private val active = Collections.newSetFromMap(IdentityHashMap<InputStateComponent, Boolean>())
    private val ids = ArrayList<String>()
    private var appliedPresets = -1

    /** This frame's time in units of [LookTuning.STICK_SECONDS]. */
    private var stickTime = 0f

    private val inputs = query(InputStateComponent::class, nesting = Nesting.OUTERMOST)

    override fun init(scene: Scene) {
        super.init(scene)
        applyPresets()
        releaseAll()
    }

    override fun update(dt: Float) {
        if (!scene.isRunning) {
            releaseAll()
            return
        }
        if (actionMap != null && appliedPresets != ActionPresets.revision) applyPresets()

        stickTime = CameraMotion.clampDt(dt) / LookTuning.STICK_SECONDS
        active.clear()
        inputs.forEach { go ->
            val state = go.getComponent<InputStateComponent>() ?: return@forEach
            if (state.source.drivenElsewhere) {
                if (state.sampledLocally) state.reset()
                return@forEach
            }
            if (!state.enabled) {
                state.reset()
                return@forEach
            }
            when (state.source) {
                InputSource.LOCAL -> sampleLocal(go, state)
                InputSource.NONE -> state.reset()
                InputSource.NETWORK, InputSource.AI -> Unit
            }
        }
        syncLeases()
    }

    private fun sampleLocal(go: GameObject, state: InputStateComponent) {
        val look = go.getComponent<LocomotionComponent>()?.look ?: LookTuning()
        val dead = isCorpse(go)
        if (dead) state.reset() else sample(state, look)
        if (leases != null) {
            owners.getOrPut(state, ::Owners).also {
                it.look = look
                it.silent = dead
            }
        }
        active += state
    }

    /**
     * Makes [requests] the contexts held for [state] on top of its declared [InputStateComponent.contexts], from now on.
     * Ignored for a state that is not sampled this frame (disabled, not LOCAL, scene stopped). Unchanged lists cost nothing.
     * A change re-samples [state] at once, so the rest of the frame reads its input under the new contexts (as when
     * behaviors read the device directly: the frame a rider steps on, Shift is already a push).
     */
    fun holdContexts(state: InputStateComponent, requests: List<InputContextRequest>) {
        val l = leases ?: return
        if (state !in active) return
        val o = owners.getOrPut(state, ::Owners)
        if (o.wish == requests) return
        o.wish = requests
        l.hold(o.wished, requests)
        if (!o.silent) sample(state, o.look, resample = true)
    }

    /** Context wishes go to [holdContexts]. */
    fun actionsFor(state: InputStateComponent): ActionQuery = StateActions(state) { holdContexts(state, it) }

    companion object {
        /** No context holding (tests, replays). */
        fun readOnlyActions(state: InputStateComponent): ActionQuery = StateActions(state) {}
    }

    /**
     * Fills [state] from [reader]; [look] scales the look input (the character's look tuning). A held stick turns by the
     * frame's time, the mouse by its travel: cameras add [InputStateComponent.cameraLook] as it is. [resample]: a second read
     * in the same frame (contexts changed), so release edges still compare with the previous frame.
     */
    internal fun sample(state: InputStateComponent, look: LookTuning = LookTuning(), resample: Boolean = false) {
        val reader = if (state.player < 0) reader else playerReader(state.player) ?: run { state.reset(); return }
        state.moveDirection.set(reader.actionValue(CharacterActions.MOVE_X), reader.actionValue(CharacterActions.MOVE_Y))
        state.worldMove = false
        state.sampledLocally = true
        state.digitalMove = state.player < 0 && activeScheme() == InputScheme.KEYBOARD_MOUSE
        state.cameraLook.set(reader.actionValue(CharacterActions.LOOK_X), reader.actionValue(CharacterActions.LOOK_Y))
            .mul(look.stickSensitivity * stickTime)
        state.mouseLook.set(0f, 0f)
        if (reader.isCursorCaptured() || reader.isMouseButtonDown(LOOK_DRAG_BUTTON)) {
            state.mouseLook.set(reader.mouseDeltaX(), reader.mouseDeltaY()).mul(look.mouseSensitivity)
            state.cameraLook.add(state.mouseLook)
        }
        state.jumpHeld = reader.isActionDown(CharacterActions.JUMP)
        state.jumpPressed = reader.wasActionPressed(CharacterActions.JUMP)
        state.sprintPressed = reader.isActionDown(CharacterActions.SPRINT)
        state.crouchPressed = reader.isActionDown(CharacterActions.CROUCH)
        state.mountPressed = reader.wasActionPressed(CharacterActions.TOGGLE_MOUNT)
        state.recallPressed = reader.wasActionPressed(CharacterActions.RECALL_MOUNT)

        ids.clear()
        if (state.actionBindings.isEmpty()) actionMap?.names?.let(ids::addAll) else ids.addAll(state.actionBindings)
        val sampled = state.sampled
        if (sampled.size != ids.size || !ids.all(sampled::containsKey)) sampled.keys.retainAll(ids.toSet())
        for (id in ids) {
            val v = sampled.getOrPut(id, ::ActionValue)
            if (!resample) v.wasDown = v.down
            val down = reader.isActionDown(id)
            v.set(down = down, pressed = reader.wasActionPressed(id), released = v.wasDown && !down, value = reader.actionValue(id))
        }
    }

    private fun syncLeases() {
        val l = leases ?: return
        live.clear()
        for (state in active) {
            val o = owners.getOrPut(state, ::Owners)
            if (o.ids != state.contexts) {
                o.ids = state.contexts.toList()
                o.requests = o.ids.map(::request)
            }
            l.hold(o.declared, o.requests)
            live += o.declared
            live += o.wished
        }
        l.retainOnly(live)
        owners.keys.retainAll(active)
    }

    private fun request(id: String): InputContextRequest =
        projectContext(id)?.let { InputContextRequest(InputContext(it.id), it.priority, it.blocking) }
            ?: InputContextRequest(InputContext(id))

    private fun applyPresets() {
        actionMap?.let(ActionPresets::applyTo)
        appliedPresets = ActionPresets.revision
    }

    private fun releaseAll() {
        leases?.releaseAll()
        owners.clear()
        active.clear()
    }

    private class StateActions(
        private val state: InputStateComponent,
        private val hold: (List<InputContextRequest>) -> Unit,
    ) : ActionQuery {
        override fun isDown(action: String) = state.action(action).down
        override fun wasPressed(action: String) = state.action(action).pressed
        override fun value(action: String) = state.action(action).value
        override fun holdContexts(contexts: List<InputContextRequest>) = hold(contexts)
    }
}

/** A network driver or an AI writes these states: the sampler only clears what it sampled there before a hand-over. */
private val InputSource.drivenElsewhere: Boolean get() = this == InputSource.NETWORK || this == InputSource.AI

/** The mouse button whose drag turns the camera while the cursor is free (the right button). */
const val LOOK_DRAG_BUTTON = 1
