package showcase

import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.getComponent
import kotlinx.serialization.Serializable

/** Turns its entity around the vertical axis. A game component: it saves with the scene and shows in Add Component. */
@Serializable
class Spinner(var degreesPerSecond: Float = 90f) : Component()

/** Turns every [Spinner] each frame, [speed] times its own rate (the pause menu's spin speed option sets it). */
class SpinnerSystem : System() {
    private val spinners = query(Spinner::class, Transform::class)

    var speed = 1f

    override fun update(dt: Float) {
        spinners.forEach { entity ->
            val spinner = entity.getComponent<Spinner>() ?: return@forEach
            val rotation = entity.getComponent<Transform>()?.rotation ?: return@forEach
            rotation.y = (rotation.y + spinner.degreesPerSecond * speed * dt) % 360f
        }
    }
}
