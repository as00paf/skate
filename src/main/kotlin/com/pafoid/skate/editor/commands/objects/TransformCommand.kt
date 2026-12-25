package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.EditedAxes
import com.pafoid.skate.editor.commands.EditsComponentFields
import com.pafoid.skate.editor.commands.EditsComponentFields.EditedField
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.GameObjectRef
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f

class TransformCommand(entries: List<Entry>) : Command, EditsComponentFields {

    class Entry(
        gameObject: GameObject,
        oldTransform: Transform,
        newTransform: Transform,
        editedTransform: Transform = newTransform,
    ) {
        private val ref = GameObjectRef(gameObject)

        val gameObject: GameObject get() = ref.get()
        val old: Transform = snapshot(oldTransform)
        val new: Transform = snapshot(newTransform)
        val edited: Transform = snapshot(editedTransform)
    }

    constructor(gameObject: GameObject, oldTransform: Transform, newTransform: Transform) :
        this(listOf(Entry(gameObject, oldTransform, newTransform)))

    private val entries: List<Entry> = entries.toList()
    private var undone = false

    override fun execute() {
        entries.forEach { it.gameObject.getComponent<Transform>()?.copyFrom(it.new) }
        undone = false
    }

    override fun undo() {
        entries.asReversed().forEach { it.gameObject.getComponent<Transform>()?.copyFrom(it.old) }
        undone = true
    }

    override fun editedFields(): List<EditedField> = entries.flatMap { entry ->
        val transform = entry.gameObject.getComponent<Transform>() ?: return@flatMap emptyList()
        val from = if (undone) entry.edited else entry.old
        val to = if (undone) entry.old else entry.edited
        POSE_FIELDS.mapNotNull { field ->
            val tolerance = if (field.name == Transform::rotation.name) ANGLE_NOISE else LENGTH_NOISE
            EditedAxes.changed(field.get(from) as Vector3f, field.get(to) as Vector3f, tolerance)
                .takeUnless { it.isEmpty }
                ?.let { EditedField(transform, field, axes = it) }
        }
    }

    override fun getDisplayName(): String = "Transform"
    override fun getTargetName(): String? =
        entries.singleOrNull()?.gameObject?.name ?: "${entries.size} objects"

    companion object {
        private val POSE_FIELDS =
            ComponentValues.fields(Transform::class.java).filter { it.type == Vector3f::class.java }
        private const val LENGTH_NOISE = 1e-5f
        private const val ANGLE_NOISE = 1e-3f

        fun snapshot(source: Transform): Transform = Transform().apply { copyFrom(source) }

        fun copyChangedAxes(before: Transform, after: Transform, target: Transform) {
            copyChangedAxes(before.translation, after.translation, target.translation)
            copyChangedAxes(before.rotation, after.rotation, target.rotation)
            copyChangedAxes(before.scale, after.scale, target.scale)
        }

        private fun copyChangedAxes(before: Vector3f, after: Vector3f, target: Vector3f) {
            if (before.x != after.x) target.x = after.x
            if (before.y != after.y) target.y = after.y
            if (before.z != after.z) target.z = after.z
        }
    }
}
