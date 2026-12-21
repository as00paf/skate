package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.EditsComponentFields
import com.pafoid.skate.editor.commands.EditsComponentFields.EditedField
import com.pafoid.skate.editor.commands.SetValueCommand
import com.pafoid.skate.engine.ecs.ComponentRef
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import java.lang.reflect.Field

/**
 * Sets one field of a component by reflection and marks its scene unsaved (on undo too). The component is found again
 * by guid after a prefab instance rebuild.
 */
class SetComponentFieldCommand private constructor(
    private val ref: ComponentRef<Component>,
    private val field: Field,
    newValue: Any?,
) :
    SetValueCommand<Any?>(field.accessible().get(ref.get()), newValue, { ref.get().let { it.gameObject?.name ?: it.name } }, { value ->
        val component = ref.get()
        field.accessible().set(component, value)
        generateSequence<GameObject>(component.gameObject) { it.parent }.filterIsInstance<Scene>().firstOrNull()?.isDirty = true
    }),
    EditsComponentFields {
    constructor(component: Component, field: Field, newValue: Any?) : this(ComponentRef(component), field, newValue)

    override fun editedFields(): List<EditedField> = listOf(EditedField(ref.get(), field))
}

private fun Field.accessible(): Field = apply { isAccessible = true }
