package com.pafoid.skate.editor.scripting.code

import com.pafoid.skate.editor.imgui.components.ModuleComponents
import com.pafoid.skate.editor.systems.PlayHistoryRebinder
import com.pafoid.skate.editor.systems.PrePlayObjects
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.systems.sceneOf
import com.pafoid.skate.engine.assets.serialization.MissingComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import java.lang.reflect.Field

internal fun UndoRedoManager.dropStepsOfReplacedCode(openScenes: List<Scene>): Int = narrowHistory { history ->
    val code = ReplacedCode(openScenes)
    val lookup = { value: Any -> if (code.owns(value)) PrePlayObjects.LOST else PrePlayObjects.NOT_TRACKED }
    PlayHistoryRebinder(lookup).rebind(history).first
}

private class ReplacedCode(private val openScenes: List<Scene>) {
    fun owns(value: Any): Boolean = when (value) {
        is Class<*> -> ModuleComponents.isModule(value)
        is Field -> ModuleComponents.isModule(value.declaringClass)
        is MissingComponent -> !isInAnOpenScene(value)
        is GameObject -> !isInAnOpenScene(value) && holdsProjectComponents(value)
        else -> ModuleComponents.isModule(value.javaClass)
    }

    private fun isInAnOpenScene(component: Component): Boolean {
        val owner = component.gameObject ?: return false
        return owner.components.any { it === component } && isInAnOpenScene(owner)
    }

    private fun isInAnOpenScene(gameObject: GameObject): Boolean {
        val scene = sceneOf(gameObject)
        return openScenes.any { it === scene }
    }

    private fun holdsProjectComponents(gameObject: GameObject): Boolean =
        gameObject.components.any { it is MissingComponent || ModuleComponents.isModule(it.javaClass) } ||
            gameObject.children.any(::holdsProjectComponents)
}
