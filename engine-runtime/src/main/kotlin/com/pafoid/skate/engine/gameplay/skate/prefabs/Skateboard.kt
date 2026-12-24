package com.pafoid.skate.engine.gameplay.skate.prefabs
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.IkTarget
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.TrailWriterComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.BodyType
import org.joml.Vector3f

/**
 * Deck +Y up, nose toward +Z, as a character at yaw 0. Its [IkTarget] sockets are children, so they move with the board
 * in every trick; move one in the editor to move that spot. The physics is on the root with a centred box, so the
 * collider and its debug wireframe match. The model's origin is the ground contact, so the visual sits at the bottom of
 * the box.
 */
class Skateboard(
    model: `3dModel`,
    /** One metre ahead of a default Skater. */
    position: Vector3f = Vector3f(0f, 0.06f, 1f),
    /** Kilograms. */
    mass: Float = 1.8f,
    /** Wheels to deck top, between the kicks. */
    hitBoxHalfExtents: Vector3f = Vector3f(SkateboardShape.HALF_WIDTH, 0.05f, 0.38f),
    ): GameObject("Skateboard") {

    init {
        val transformComponent = Transform()
        transformComponent.translation.set(position)
        addComponent(transformComponent)
        addComponent(RigidBody3D(mass, bodyType = BodyType.Dynamic).apply {
            friction = 0.1f
            useCCD = true
        })
        addComponent(BoxCollider3D(Vector3f(hitBoxHalfExtents), Vector3f()))
        addComponent(TrailWriterComponent(
            wheels = true, wheelHalfTrack = SkateboardShape.WHEEL_X, wheelHalfBase = SkateboardShape.TRUCK_Z,
            wheelHeight = -hitBoxHalfExtents.y,
        ))

        val visual = GameObject("Skateboard Model")
        visual.addComponent(Transform().apply {
            translation.set(0f, -hitBoxHalfExtents.y, 0f)
        })
        visual.addComponent(RenderComponent(model = model))
        addChild(visual)

        val deckTop = hitBoxHalfExtents.y
        socket(FRONT_FOOT, "Front foot", Vector3f(0f, deckTop, FRONT_FOOT_SPACING), Vector3f(0.2f, 0.85f, 0.3f))
        socket(BACK_FOOT, "Back foot", Vector3f(0f, deckTop, -BACK_FOOT_SPACING), Vector3f(0.2f, 0.5f, 1f))
        socket(NOSE_GRAB, "Nose grab", Vector3f(0f, deckTop, GRAB_SPACING), Vector3f(1f, 0.75f, 0.1f))
        socket(TAIL_GRAB, "Tail grab", Vector3f(0f, deckTop, -GRAB_SPACING), Vector3f(1f, 0.45f, 0.1f))
    }

    private fun socket(name: String, label: String, position: Vector3f, color: Vector3f) = addChild(
        GameObject(name)
            .addComponent(Transform().apply { translation.set(position) })
            .addComponent(IkTarget(label = label, color = color))
    )

    companion object {
        /** The targets of the Skater IK preset (`IkPreset.SKATER`) and of the hand goals. */
        const val FRONT_FOOT = "front foot"
        const val BACK_FOOT = "back foot"
        const val NOSE_GRAB = "nose grab"
        const val TAIL_GRAB = "tail grab"

        /** Metres from the deck's centre: a shoe pointing at the nose ends where it bends up. */
        const val FRONT_FOOT_SPACING = 0.15f

        /** Metres from the deck's centre. */
        const val BACK_FOOT_SPACING = 0.2f

        /** Metres from the deck's centre, on the kicks. */
        const val GRAB_SPACING = 0.36f
    }
}