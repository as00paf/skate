package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.SceneComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.removeComponent
import com.pafoid.skate.engine.ui.UiRequirements

class AddComponentCommand(
    private val gameObject: GameObject,
    private val create: () -> Component,
    private val logger: LoggerService,
    private val followUp: (Component) -> Command? = { null },
) : Command {
    private var addedComponent: Component? = null
    private var replacedComponent: Component? = null
    private var replacedIndex = -1
    private var requiredComponents: List<Component> = emptyList()
    var followUpCommand: Command? = null
        private set

    override fun execute() {
        val earlier = addedComponent
        val component = earlier ?: create()

        if ((gameObject is Scene && component !is SceneComponent) ||
            (gameObject !is Scene && component is SceneComponent)
        ) {
            logger.log("Cannot add $component to object ${gameObject.name}")
            return
        }

        replacedIndex = gameObject.components.indexOfFirst { it.javaClass == component.javaClass }
        replacedComponent = gameObject.components.getOrNull(replacedIndex)
        replacedComponent?.let { gameObject.removeComponent(it) }
        attach(component)
        if (component is TerrainComponent && component.seedName.isEmpty()) {
            component.seedName = "terrain/${gameObject.name}"
        }
        addedComponent = component
        if (earlier == null) addRequired(component) else requiredComponents.forEach { attach(it) }
        followUpCommand = followUp(component)?.also { it.execute() }
    }

    private fun attach(component: Component, index: Int = -1) {
        gameObject.attachComponent(component, index)
        component.init(gameObject)
    }

    private fun addRequired(component: Component) {
        if (component.javaClass.packageName != UiRequirements::class.java.packageName) return
        requiredComponents = UiRequirements.ensure(gameObject, component)
        if (requiredComponents.isNotEmpty()) {
            logger.log("Added ${requiredComponents.joinToString { it.javaClass.simpleName }} required by ${component.javaClass.simpleName}")
        }
    }

    override fun undo() {
        followUpCommand?.undo()
        followUpCommand = null
        requiredComponents.forEach { gameObject.removeComponent(it) }
        addedComponent?.let { gameObject.removeComponent(it) }
        replacedComponent?.let { attach(it, replacedIndex) }
    }

    override fun getDisplayName(): String = "Add Component"

    override fun getTargetName(): String = gameObject.name

}
