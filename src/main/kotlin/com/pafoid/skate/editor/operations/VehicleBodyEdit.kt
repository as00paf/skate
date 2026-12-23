package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand.Change
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import org.joml.Vector3f
import java.lang.reflect.Field

internal object VehicleBodyEdit {
    private val massField by lazy { field("mass") }
    private val centerOfMassField by lazy { field("centerOfMass") }

    private fun field(name: String): Field =
        ComponentValues.fields(RigidBody3D::class.java).first { it.name == name }

    fun command(body: RigidBody3D, mass: Float?, centerOfMass: Vector3f): Command? {
        val changes = buildMap {
            if (mass != null && body.mass != mass) put(massField, Change(body.mass, mass))
            if (body.centerOfMass != centerOfMass) put(centerOfMassField, centerOfMassChange(body, centerOfMass))
        }
        return if (changes.isEmpty()) null else EditComponentFieldsCommand(body, changes)
    }

    private fun centerOfMassChange(body: RigidBody3D, centerOfMass: Vector3f): Change {
        val after = RigidBody3D().also { it.centerOfMass.set(centerOfMass) }
        fun saved(from: RigidBody3D) = ComponentValues.capture(from, centerOfMassField)
        return Change(saved(body), saved(after))
    }
}
