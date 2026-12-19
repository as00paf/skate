package com.pafoid.skate.engine.ecs.systems
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.TrailWriterComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.skate.player.SkateState
import com.pafoid.skate.engine.gameplay.trails.TrailWriters
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import java.util.IdentityHashMap
import kotlin.reflect.KClass

/** `TrailStampSystem` presses the crater at the next fixed step, only into sand or snow (none on a rail or concrete). */
class SkateBailCraterSystem : System() {

    override val runsAfter: List<KClass<out System>> get() = listOf(SkateStateSystem::class)

    private val skaters = query(
        SkateStateComponent::class, TrailWriterComponent::class, Transform::class,
        nesting = Nesting.OUTERMOST,
    )
    private val last = IdentityHashMap<GameObject, SkateState>()

    override fun init(scene: Scene) {
        super.init(scene)
        last.clear()
    }

    override fun update(dt: Float) {
        if (!scene.isRunning) return
        skaters.forEach { go ->
            val skate = go.getComponent<SkateStateComponent>()?.takeIf { it.enabled } ?: return@forEach
            val before = last.put(go, skate.state)
            if (!SkateBailCrater.entered(before, skate.state)) return@forEach
            val c = go.getComponent<TrailWriterComponent>()?.takeIf { it.enabled } ?: return@forEach
            val velocity = go.getComponent<RigidBody3D>()?.linearVelocity ?: Vector3f()
            SkateBailCrater.queue(c, go.worldPosition, go.worldRotation.transform(Vector3f(0f, 0f, 1f)), velocity)
        }
    }
}

object SkateBailCrater {
    fun entered(before: SkateState?, now: SkateState): Boolean = now == SkateState.BAIL && before != null && before != SkateState.BAIL

    /** Along the fall, or [facing] below [STILL] m/s; as deep as the speed warrants. */
    fun queue(c: TrailWriterComponent, feet: Vector3f, facing: Vector3f, velocity: Vector3f) {
        val speed = Vector3f(velocity.x, 0f, velocity.z).length()
        val direction = if (speed >= STILL) Vector3f(velocity.x, 0f, velocity.z) else facing
        TrailWriters.crater(c, feet, direction, maxOf(speed, -velocity.y))
    }

    /** m/s. */
    const val STILL = 0.5f
}
