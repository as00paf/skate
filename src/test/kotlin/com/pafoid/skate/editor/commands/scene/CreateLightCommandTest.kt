package com.pafoid.skate.editor.commands.scene

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.data.LightType
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class CreateLightCommandTest {
    private val scene = Scene("Lights")
    private val objects = GameObjectManager().also { it.init(scene) }

    private fun rotationOf(type: LightType): Vector3f {
        val command = CreateLightCommand("Light", type, scene, objects)
        command.execute()
        return checkNotNull(command.gameObject?.getComponent<Transform>()).rotation
    }

    @Test
    fun CreateLight_TiltsTheLightInDegrees() {
        assertEquals(Vector3f(-45f, 45f, 0f), rotationOf(LightType.DIRECTIONAL))
        assertEquals(Vector3f(-90f, 0f, 0f), rotationOf(LightType.SPOT))
        assertEquals(Vector3f(), rotationOf(LightType.POINT))
    }
}
