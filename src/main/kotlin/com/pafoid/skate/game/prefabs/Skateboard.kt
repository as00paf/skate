package com.pafoid.skate.game.prefabs

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.components.TrailWriterComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.IkTarget
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.BodyType
import org.joml.Vector3f

/**
 * Orientation: the deck is +Y up and the long axis is Z with the nose toward +Z, the same as a character at yaw 0.
 * Its [IkTarget] sockets (GPL-39, ANI-28 §4.4) mark spots on the deck top: [FRONT_FOOT] and [BACK_FOOT] (the Skater IK
 * preset's foot targets), [NOSE_GRAB] and [TAIL_GRAB]. They are children, so they move with the board in every trick;
 * move one in the editor to move that spot.
 */
class Skateboard(
    model: `3dModel`,
    /** Default: resting on the ground one meter ahead of a default Skater (which faces +Z). */
    position: Vector3f = Vector3f(0f, 0.06f, 1f),
    mass: Float = 1.8f,// 1.8kg mass
    /** Collider half extents in world meters (x = width, y = height, z = length): wheels to deck top, between the kicks. */
    hitBoxHalfExtents: Vector3f = Vector3f(SkateboardShape.HALF_WIDTH, 0.05f, 0.38f),
    ): GameObject("Skateboard") {

    init {
        // Physics lives on the root with a centred box so the collider and its debug wireframe are exact; the
        // visual child (SkateboardShape, in metres) only drops the model to the bottom of the box.
        val transformComponent = Transform()
        transformComponent.translation.set(position)
        addComponent(transformComponent)
        addComponent(RigidBody3D(mass, bodyType = BodyType.Dynamic).apply {
            friction = 0.1f
            useCCD = true
        })
        addComponent(BoxCollider3D(Vector3f(hitBoxHalfExtents), Vector3f()))
        // GPL-50: the four wheels draw lines in sand and snow; their contact is the bottom of the box.
        addComponent(TrailWriterComponent(
            wheels = true, wheelHalfTrack = SkateboardShape.WHEEL_X, wheelHalfBase = SkateboardShape.TRUCK_Z,
            wheelHeight = -hitBoxHalfExtents.y,
        ))

        // The model origin is the ground contact, so the visual sits at the bottom of the box.
        val visual = GameObject("Skateboard Model")
        visual.addComponent(Transform().apply {
            translation.set(0f, -hitBoxHalfExtents.y, 0f)
        })
        visual.addComponent(RenderComponent(model = model))
        addChild(visual)

        val deckTop = hitBoxHalfExtents.y
        socket(FRONT_FOOT, "Front foot", Vector3f(0f, deckTop, FOOT_SPACING), Vector3f(0.2f, 0.85f, 0.3f))
        socket(BACK_FOOT, "Back foot", Vector3f(0f, deckTop, -FOOT_SPACING), Vector3f(0.2f, 0.5f, 1f))
        socket(NOSE_GRAB, "Nose grab", Vector3f(0f, deckTop, GRAB_SPACING), Vector3f(1f, 0.75f, 0.1f))
        socket(TAIL_GRAB, "Tail grab", Vector3f(0f, deckTop, -GRAB_SPACING), Vector3f(1f, 0.45f, 0.1f))
    }

    private fun socket(name: String, label: String, position: Vector3f, color: Vector3f) = addChild(
        GameObject(name)
            .addComponent(Transform().apply { translation.set(position) })
            .addComponent(IkTarget(label = label, color = color))
    )

    companion object {
        /** Socket names, the targets of the Skater IK preset (`IkPreset.SKATER`) and of the hand goals. */
        const val FRONT_FOOT = "front foot"
        const val BACK_FOOT = "back foot"
        const val NOSE_GRAB = "nose grab"
        const val TAIL_GRAB = "tail grab"

        /** Distance of each foot socket from the deck's centre (m), as the deck lock's default spots. */
        const val FOOT_SPACING = 0.2f

        /** Distance of the grab sockets from the deck's centre (m), on the kicks. */
        const val GRAB_SPACING = 0.36f
    }
}