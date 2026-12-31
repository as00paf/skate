package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.EditsComponentFields
import com.pafoid.skate.editor.commands.EditsComponentFields.EditedField
import com.pafoid.skate.editor.systems.ComponentClipboard
import com.pafoid.skate.engine.ecs.ComponentRef
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentRegistry
import com.pafoid.skate.engine.ecs.components.ScriptDataComponent
import java.lang.reflect.Field

class EditComponentFieldsCommand(
    component: Component,
    private val changes: Map<Field, Change>,
) : Command, EditsComponentFields {
    private val componentRef = ComponentRef(component)
    private val component: Component get() = componentRef.get()
    data class Change(val before: Any?, val after: Any?)

    val isNoOp: Boolean get() = changes.values.all { it.before == it.after }

    override fun execute() {
        changes.forEach { (field, change) -> ComponentValues.write(component, field, change.after) }
        ComponentValues.sceneOf(component)?.isDirty = true
    }

    override fun undo() {
        changes.forEach { (field, change) -> ComponentValues.write(component, field, change.before) }
        ComponentValues.sceneOf(component)?.isDirty = true
    }

    override fun editedFields(): List<EditedField> = changes.keys.map { EditedField(component, it) }

    override val labelArgs: List<Any>
        get() = listOf(component.javaClass.simpleName, changes.keys.joinToString { it.name })
    override fun getTargetName(): String? = component.gameObject?.name ?: component.name
}

class ResetComponentCommand(component: Component) : Command, EditsComponentFields {
    private val componentRef = ComponentRef(component)
    private val component: Component get() = componentRef.get()
    private val defaults = ComponentRegistry.newLike(component)
    private val changes = defaults?.let { ComponentClipboard.pasteChanges(component, it) }.orEmpty()
        .filterKeys { it.name != "enabled" }
    private val scriptValues = (component as? ScriptDataComponent)?.values?.toMap()

    override fun execute() {
        changes.forEach { (field, change) -> ComponentValues.write(component, field, change.after) }
        (defaults as? ScriptDataComponent)?.let { (component as ScriptDataComponent).replaceValues(it.values) }
        component.reset()
        ComponentValues.sceneOf(component)?.isDirty = true
    }

    override fun undo() {
        changes.forEach { (field, change) -> ComponentValues.write(component, field, change.before) }
        scriptValues?.let { (component as ScriptDataComponent).replaceValues(it) }
        ComponentValues.sceneOf(component)?.isDirty = true
    }

    override fun editedFields(): List<EditedField> = changes.keys.map { EditedField(component, it) }

    override val labelArgs: List<Any> get() = listOf(component.javaClass.simpleName)
    override fun getTargetName(): String? = component.gameObject?.name ?: component.name
}
