package com.pafoid.skate.engine.physics3d.components

import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentType
import com.pafoid.skate.engine.physics3d.CharacterDescription
import com.pafoid.skate.engine.physics3d.CharacterScenes.characterObject
import com.pafoid.skate.engine.utils.toRadiansF
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** PHY-19e: the component's serialization, registration and description. */
class CharacterBody3DTest {

    @Test
    fun CharacterBody3D_Serializer_RoundTripsEveryField() {
        val serializer = Serializer()
        val body = CharacterBody3D(
            radius = 0.4f, height = 1.5f, crouchHeight = 0.7f, mass = 80f, maxSlopeAngle = 40f, stepHeight = 0.25f,
            maxStrength = 300f, collisionLayer = 4, collisionMask = 5,
        )
        val json = serializer.json.encodeToString(Component.serializer(), body)
        val back = serializer.json.decodeFromString(Component.serializer(), json)

        assertEquals(body, back)
    }

    @Test
    fun CharacterBody3D_ComponentType_IsRegistered() {
        assertEquals(ComponentType.CHARACTER_BODY_3D, CharacterBody3D().type)
        assertTrue(ComponentType.CHARACTER_BODY_3D.instantiate() is CharacterBody3D)
    }

    @Test
    fun CharacterDescription_OfObject_UsesFeetYawAndRadians() {
        val go = characterObject(Vector3f(1f, 2f, 3f), CharacterBody3D(height = 1f, crouchHeight = 3f, maxSlopeAngle = 45f))
        go.components.filterIsInstance<Transform>().first().rotation.set(20f, 90f, 0f)
        val desc = CharacterDescription.of(go)!!

        assertEquals(Vector3f(1f, 2f, 3f), desc.position)
        assertEquals(45f.toRadiansF(), desc.maxSlopeAngle, 1e-5f)
        assertEquals(1f, desc.crouchHeight, 1e-6f, "crouching is never taller than standing")
        assertEquals(0.5f + 0.3f, desc.centerHeight(), 1e-6f)
        // Only the yaw is kept: forward stays horizontal
        val forward = Vector3f(0f, 0f, 1f).rotate(desc.rotation)
        assertEquals(0f, forward.y, 1e-5f)
        assertEquals(1f, forward.x, 1e-4f)
    }

    @Test
    fun CharacterBody3D_WithoutCharacter_ReadsTheTransform() {
        val go = characterObject(Vector3f(1f, 0f, 0f))
        val body = go.components.filterIsInstance<CharacterBody3D>().first()
        body.applyCentralForce(Vector3f(0f, 0f, 10f))

        assertEquals(Vector3f(1f, 0f, 0f), body.getWorldPosition())
        assertEquals(Vector3f(), body.linearVelocity)
        assertEquals(Vector3f(), body.angularVelocity)
        assertTrue(body.getRotation().equals(Quaternionf(), 1e-6f))
    }
}
