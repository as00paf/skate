package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.ecs.GameObject
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector2f

enum class InputSource {
    /** `InputSampleSystem` reads this machine's devices through the project's actions. */
    LOCAL,

    /** Nobody: `InputSampleSystem` keeps the input neutral (a puppet, a cutscene actor). */
    NONE,

    /** A network driver or a script writes it; `InputSampleSystem` leaves it alone. */
    NETWORK,

    /** Driven through [InputStateComponent.driveAi], move in world axes; `InputSampleSystem` leaves it alone. */
    AI,
}

/** Written by `InputSampleSystem` only. */
class ActionValue {
    var down: Boolean = false
        internal set

    /** Edge: went down this frame. */
    var pressed: Boolean = false
        internal set

    /** Edge: went up this frame. */
    var released: Boolean = false
        internal set

    var value: Float = 0f
        internal set

    /** [down] of the previous frame (release edge when re-sampled within a frame). */
    internal var wasDown: Boolean = false

    internal fun set(down: Boolean, pressed: Boolean, released: Boolean, value: Float) {
        this.down = down
        this.pressed = pressed
        this.released = released
        this.value = value
    }

    override fun toString() = "ActionValue(down=$down, pressed=$pressed, released=$released, value=$value)"
}

/**
 * **Only `InputSampleSystem` writes the runtime fields** (guarded by `InputStateWriterGuardTest`); other systems read
 * them. With [source] other than [InputSource.LOCAL] a network driver or a script owns the values instead.
 */
@Serializable
data class InputStateComponent(
    var source: InputSource = InputSource.LOCAL,
    /**
     * With [InputSource.LOCAL]: -1 reads the single-player input (keyboard/mouse or the first pad); 0 and up reads only
     * that local player's gamepad (0-based; one pad per player, the keyboard belongs to no player).
     */
    var player: Int = -1,
    /** Empty samples every defined action, project actions included. */
    var actionBindings: List<String> = emptyList(),
    /** Input context ids held while this object is enabled and the scene plays (project contexts use their priority). */
    var contexts: List<String> = emptyList(),
    @Transient
    val moveDirection: Vector2f = Vector2f(0f, 0f),
    /** [moveDirection] comes from keys (all or nothing), not a stick: its length says nothing about walk or run. */
    @Transient
    var digitalMove: Boolean = false,
    @Transient
    var sprintPressed: Boolean = false,
    @Transient
    var crouchPressed: Boolean = false,
    /** Edge: jump went down this frame. */
    @Transient
    var jumpPressed: Boolean = false,
    @Transient
    var jumpHeld: Boolean = false,
    @Transient
    var mountPressed: Boolean = false,
    @Transient
    var recallPressed: Boolean = false,
    @Transient
    val cameraLook: Vector2f = Vector2f(0f, 0f),
) : Component() {

    /**
     * [moveDirection] is in world axes (x = world +X, y = world +Z), not relative to the camera: set by [driveAi] for
     * AI-driven characters, cleared when the devices are sampled.
     */
    @Transient
    var worldMove: Boolean = false
        internal set

    /** The part of [cameraLook] the mouse gave; the rest is the stick's. */
    @Transient
    val mouseLook: Vector2f = Vector2f()

    /** The runtime fields hold device input (`InputSampleSystem` sampled them since the last [reset]). */
    @Transient
    internal var sampledLocally: Boolean = false

    @Transient
    internal val sampled: HashMap<String, ActionValue> = HashMap()

    val actions: Map<String, ActionValue> get() = sampled

    fun action(id: String): ActionValue = sampled[id] ?: NO_ACTION_VALUE

    /**
     * This frame's input from an AI: the move toward world ([moveX], [moveZ]) (length clamped to 1;
     * under 1 walks, as a half-tilted stick does), and the held buttons. The jump edge is derived from the previous
     * call. Only while [source] is [InputSource.AI]: a character the player took over ignores its brain, and the call
     * returns false.
     */
    fun driveAi(moveX: Float, moveZ: Float, sprint: Boolean = false, jump: Boolean = false, crouch: Boolean = false): Boolean {
        if (source != InputSource.AI) return false
        if (sampledLocally) reset() // just handed over from the player: drop the device's actions and edges
        moveDirection.set(moveX, moveZ)
        val length = moveDirection.length()
        if (length.isNaN()) moveDirection.zero() else if (length > 1f) moveDirection.div(length)
        worldMove = true
        digitalMove = false
        sprintPressed = sprint
        crouchPressed = crouch
        jumpPressed = jump && !jumpHeld
        jumpHeld = jump
        return true
    }

    override fun reset() {
        moveDirection.set(0f, 0f)
        worldMove = false
        sampledLocally = false
        sprintPressed = false
        crouchPressed = false
        jumpPressed = false
        jumpHeld = false
        mountPressed = false
        recallPressed = false
        cameraLook.set(0f, 0f)
        mouseLook.set(0f, 0f)
        sampled.clear()
    }

    override fun init(gameObject: GameObject) {
        super.init(gameObject)
        reset()
    }
}

val NO_ACTION_VALUE = ActionValue()
