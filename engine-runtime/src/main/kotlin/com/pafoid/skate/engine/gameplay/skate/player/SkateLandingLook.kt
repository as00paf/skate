package com.pafoid.skate.engine.gameplay.skate.player
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.IkSetupSystem
import com.pafoid.skate.engine.ecs.systems.SkateStateSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import java.util.IdentityHashMap
import kotlin.math.sqrt
import kotlin.reflect.KClass

/** The look chain's goal in `IkPreset.SKATER`. */
const val LANDING_GOAL = "landing"

/** Pure ballistic math, no physics queries. */
object LandingPoint {
    /** On the way down; null when gravity does not pull down. A body already below [groundY] lands where it is. */
    fun predict(position: Vector3f, velocity: Vector3f, gravity: Vector3f, groundY: Float, out: Vector3f = Vector3f()): Vector3f? {
        val g = -gravity.y
        if (g <= 0f) return null
        val height = position.y - groundY
        // Solving groundY = y + vy t - g t² / 2 for the later root: the descending crossing.
        val discriminant = velocity.y * velocity.y + 2f * g * height
        val t = if (height < 0f || discriminant < 0f) 0f else (velocity.y + sqrt(discriminant)) / g
        return out.set(position.x + velocity.x * t, groundY, position.z + velocity.z * t)
    }
}

/** On the ground the goal is cleared (the look chain blends out) and the take-off height follows the feet. */
class LandingLook {
    /** Null before the first frame. */
    var takeOffHeight: Float? = null
        private set
    private val landing = Vector3f()

    fun update(setup: IkSetup, airborne: Boolean, position: Vector3f, velocity: Vector3f, gravity: Vector3f) {
        if (!airborne) {
            takeOffHeight = position.y
            setup.clearGoal(LANDING_GOAL)
            return
        }
        val groundY = takeOffHeight ?: position.y.also { takeOffHeight = it }
        val point = LandingPoint.predict(position, velocity, gravity, groundY, landing)
        if (point == null) setup.clearGoal(LANDING_GOAL) else setup.setGoal(LANDING_GOAL, point)
    }
}

/** Runs after [SkateStateSystem] and before [IkSetupSystem], which reads the goal. */
class SkateLandingLookSystem : System(priority = ExecutionPriority.DEFAULT) {

    override val runsAfter: List<KClass<out System>> get() = listOf(SkateStateSystem::class)
    override val runsBefore: List<KClass<out System>> get() = listOf(IkSetupSystem::class)

    private val skaters = query(
        SkateStateComponent::class,
        IkSetup::class,
        RigidBody3D::class,
        Transform::class,
        nesting = Nesting.OUTERMOST,
    )
    private val looks = IdentityHashMap<GameObject, LandingLook>()
    private val defaultGravity = ScenePhysicsComponent().gravity

    override fun update(dt: Float) {
        if (!scene.isRunning) return
        val gravity = scene.getComponent<ScenePhysicsComponent>()?.gravity ?: defaultGravity
        skaters.forEach { go ->
            val setup = go.getComponent<IkSetup>() ?: return@forEach
            val position = go.worldPosition
            // Kinematic through a traversal move (a swim climb-out): zero, as libbulletjme asserts on a kinematic body.
            val velocity = go.getComponent<RigidBody3D>()?.let(CharacterBodies::velocity) ?: return@forEach
            looks.getOrPut(go) { LandingLook() }.update(setup, isAirborne(go), position, velocity, gravity)
        }
        looks.keys.retainAll { it.parent != null }
    }
}

/** A skater on foot jumping is not riding. */
internal fun isAirborne(go: GameObject): Boolean {
    val skater = SkateCharacter.of(go) ?: return false
    return skater.skate.enabled && skater.mounted && skater.skate.state == SkateState.AIR
}
