package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.systems.playchanges.PlayChange
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.ComponentRef
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class KeepPlayChangesCommandTest {
    private val lamp = PointLightComponent(intensity = 1f)
    private val script = ScriptComponent("racer.kts", mutableMapOf("drag" to "0.5"))
    private val scene = Scene("Main").apply {
        addChild(GameObject("Lamp").addComponent(lamp))
        addChild(GameObject("Racer").addComponent(script))
    }

    private fun change(component: Component, field: String, key: String?, edit: Any?, play: Any?) = PlayChange(
        component.gameObject.orFail().name, ComponentRef(component), component.javaClass.simpleName,
        ComponentValues.fields(component.javaClass).single { it.name == field }, key, edit, play,
    )

    @Test
    fun KeepPlayChanges_WritesThePlayValues_UndoPutsTheEditValuesBack() {
        val command = KeepPlayChangesCommand(listOf(
            change(lamp, "intensity", null, 1f, 4f),
            change(lamp, "color", null, Vector3f(1f), Vector3f(1f, 0f, 0f)),
            change(script, "properties", "drag", "0.5", "0.8"),
            change(script, "properties", "boost", null, "2"),
        ))
        scene.isDirty = false

        command.execute()

        assertEquals(4f, lamp.intensity)
        assertEquals(Vector3f(1f, 0f, 0f), lamp.color)
        assertEquals(mapOf("drag" to "0.8", "boost" to "2"), script.properties)
        assertTrue(scene.isDirty)

        command.undo()

        assertEquals(1f, lamp.intensity)
        assertEquals(Vector3f(1f), lamp.color)
        assertEquals(mapOf("drag" to "0.5"), script.properties, "a parameter added in Play is removed again")

        command.execute()
        assertEquals(4f, lamp.intensity, "redo")
    }

    @Test
    fun KeepPlayChanges_NamesItsTargetWhenThereIsOne() {
        assertEquals("Lamp", KeepPlayChangesCommand(listOf(change(lamp, "intensity", null, 1f, 2f))).getTargetName())
        val both = KeepPlayChangesCommand(
            listOf(change(lamp, "intensity", null, 1f, 2f), change(script, "properties", "drag", "0.5", "1")),
        )
        assertEquals(null, both.getTargetName())
        assertEquals(listOf<Any>(2), both.displayNameArgs)
        assertFalse(both.displayNameKey.isEmpty())
    }
}
