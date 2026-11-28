package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.animation.graph.AnimParameters
import com.pafoid.skate.engine.animation.graph.ParameterDef
import org.joml.Vector2f
import org.joml.Vector3f
import java.util.concurrent.ConcurrentHashMap
import java.util.logging.Logger

/** Per-frame snapshot a [CharacterBehavior] decides from. Contains no ECS or physics types. */
data class CharacterInput(
    /** Stick/keys, x = right, y = forward, dead zone already applied by the input system. */
    val move: Vector2f = Vector2f(),
    val sprint: Boolean = false,
    val jumpPressed: Boolean = false,
    val jumpHeld: Boolean = false,
    /** Edge: the mount toggle action was pressed this frame. */
    val mountPressed: Boolean = false,
    /** Distance in meters to the behavior's mount target, NaN when there is none. */
    val mountDistance: Float = Float.NaN,
    val crouch: Boolean = false,
    val grounded: Boolean = true,
    /** Horizontal speed of the body in m/s. */
    val horizontalSpeed: Float = 0f,
    /** Vertical speed of the body in m/s, + up. */
    val verticalSpeed: Float = 0f,
    /** [GameObject.tag] of the surface under the feet (rails, ledges...), null when none or untagged. */
    val groundTag: String? = null,
    /** Heading of the horizontal velocity in radians, NaN when (almost) standing still. */
    val velocityYaw: Float = Float.NaN,
    /** Current heading around Y in radians (0 = +Z). */
    val yaw: Float = 0f,
    val cameraForward: Vector3f = Vector3f(0f, 0f, -1f),
    val cameraRight: Vector3f = Vector3f(1f, 0f, 0f),
    /** This frame's actions for behaviors with their own (a ride or vehicle), and their input contexts (INP-10). */
    val actions: ActionQuery = ActionQuery.NONE,
)

/** What a behavior asks the motion system to apply this frame. */
data class CharacterMotion(
    val state: String,
    /** World horizontal velocity (x/z) to set, or null to leave physics untouched. */
    val horizontalVelocity: Vector3f? = null,
    /** Desired heading in radians; NaN keeps the current one. */
    val targetYaw: Float = Float.NaN,
    /** Smoothing rate in 1/s for reaching [targetYaw]; ignored when [snapYaw]. */
    val yawRate: Float = 0f,
    val snapYaw: Boolean = false,
    val impulse: Vector3f? = null,
    /** Animation clip to play when [state] changed. */
    val animation: String? = null,
    /** Mount change that happened this frame; the system places the mount accordingly. */
    val mount: MountRequest = MountRequest.NONE,
)

/** Data-driven character logic. Pure: no window, GL or physics world required. */
interface CharacterBehavior {
    val state: String

    /** `*.skeleton.json` with this character's sockets and equip slots (GPL-24 §6.1); blank = built-in humanoid. */
    val skeletonConfig: String get() = ""


    fun update(input: CharacterInput, dt: Float): CharacterMotion

    /** Fade time in seconds into each animation request / controller state (see [CharacterMotion.animation]). */
    val animationBlendTimes: Map<String, Float> get() = emptyMap()

    /** Writes per-frame values (speed, air time...) to the animation controller's parameters, after [update]. */
    fun writeAnimationParameters(parameters: AnimParameters) {}

    /**
     * The parameters [writeAnimationParameters] writes (GPL-31), so the Animator window can offer them under
     * "Written by the character". Request bools named after states (`Animator.play`) are not listed.
     */
    val animationParameters: List<ParameterDef> get() = emptyList()

    /**
     * Starts a bail (water with [WaterResponse.BAIL], hazards) and returns the seconds before the character may be
     * respawned. Behaviors without a bail return 0: they respawn at once.
     */
    fun bail(): Float = 0f

    /** Called after the character's body was moved to a respawn point: clears speed and state (GPL-32). */
    fun respawn() {}
}

/**
 * A behavior that walks with the entity's own `LocomotionComponent` while it does not drive the character itself
 * (GPL-40c): the motion system hands it the component every frame, so the on-foot tuning and state are the
 * component's, editable in the inspector.
 */
interface WalksWithLocomotion {
    var locomotion: com.pafoid.skate.engine.ecs.components.LocomotionComponent
}

/**
 * Registry of game behaviors by id (the skater until GPL-40e). On-foot movement is no behavior any more: a
 * `PlayerController` with a blank id walks with its `LocomotionComponent` through `LocomotionSystem`.
 */
object CharacterBehaviors {

    fun interface Factory {
        fun create(configPath: String): CharacterBehavior
    }

    private val logger = Logger.getLogger("CharacterBehaviors")
    private val factories = ConcurrentHashMap<String, Factory>()

    fun register(id: String, factory: Factory) {
        factories[id] = factory
    }

    fun isRegistered(id: String) = factories.containsKey(id)

    /** Registered ids, sorted (the inspector's behavior dropdown). */
    val ids: List<String> get() = factories.keys.sorted()

    /** The behavior for [id]; null for a blank id (on-foot locomotion only) or an unknown one (reported). */
    fun create(id: String, configPath: String): CharacterBehavior? {
        if (id.isBlank()) return null
        val factory = factories[id]
        if (factory == null) {
            logger.warning("Unknown character behavior '$id': the player walks with its LocomotionComponent only")
            return null
        }
        return factory.create(configPath)
    }
}
