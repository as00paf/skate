package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import org.joml.Vector3f

/** Small scenes for the character tests (PHY-19e). */
object CharacterScenes {
    const val DT = 1f / 60f

    /** A box; static unless [mass] is above zero. [rotationZ] in degrees. */
    fun IPhysics3D.box(
        center: Vector3f,
        halfExtents: Vector3f,
        mass: Float = 0f,
        trigger: Boolean = false,
        rotationZ: Float = 0f,
        name: String = "Box",
    ): GameObject = GameObject(name).apply {
        addComponent(Transform(Vector3f(center), rotation = Vector3f(0f, 0f, rotationZ)))
        addComponent(RigidBody3D(mass, if (mass > 0f) BodyType.Dynamic else BodyType.Static).also { it.isTrigger = trigger })
        addComponent(BoxCollider3D(Vector3f(halfExtents)))
        add(this)
    }

    /** Flat ground whose top is at y = 0. */
    fun IPhysics3D.ground(): GameObject = box(Vector3f(0f, -0.5f, 0f), Vector3f(20f, 0.5f, 20f), name = "Ground")

    /** A character object with its feet at [feet]. */
    fun characterObject(feet: Vector3f, body: CharacterBody3D = CharacterBody3D()): GameObject =
        GameObject("Character").apply {
            addComponent(Transform(Vector3f(feet)))
            addComponent(body)
        }

    /** The backend's character for [go], or the rigid-body fallback. */
    fun IPhysics3D.character(go: GameObject): ICharacterHandle {
        val desc = CharacterDescription.of(go)!!
        val handle = createCharacter(desc, go) ?: RigidBodyCharacter.create(this, desc, go)!!
        go.getComponentOrNull()?.rawCharacter = handle
        return handle
    }

    private fun GameObject.getComponentOrNull(): CharacterBody3D? = components.filterIsInstance<CharacterBody3D>().firstOrNull()

    /** Steps [steps] times, walking horizontally at [vx], [vz] (the vertical velocity is the simulation's). */
    fun IPhysics3D.walk(character: ICharacterHandle, vx: Float, vz: Float, steps: Int, each: () -> Unit = {}) {
        repeat(steps) {
            val v = character.linearVelocity
            character.linearVelocity = Vector3f(vx, v.y, vz)
            step(DT)
            (character as? RigidBodyCharacter)?.update()
            each()
        }
    }

    fun ICharacterHandle.feet(): Vector3f = getPosition(Vector3f())
}
