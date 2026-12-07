package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.events.ComponentFieldAction
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CameraCycleComponent
import com.pafoid.skate.engine.gameplay.camera.CameraCycle
import com.pafoid.skate.engine.getComponent
import imgui.ImGui

private const val CYCLE = "component.CameraCycleComponent"

/**
 * The camera list of a [CameraCycleComponent] (GPL-33), free of ImGui so it is tested. The component keeps
 * [CameraCycleComponent.cameraNames] as comma-separated text (what saved scenes hold); the inspector edits it as a list.
 */
object CameraCycleNames {
    fun split(text: String): List<String> = CameraCycle.parseNames(text)

    fun join(names: List<String>): String = names.map(String::trim).filter(String::isNotEmpty).joinToString(", ")

    /** Names of the camera objects under [root] (any depth, hierarchy order): what the list offers. */
    fun cameras(root: GameObject): List<String> {
        val out = LinkedHashSet<String>()
        fun walk(node: GameObject): Unit = node.persistentChildren.forEach { child ->
            if (child.getComponent<CameraComponent>() != null) out += child.name
            walk(child)
        }
        walk(root)
        return out.toList()
    }
}

/**
 * CameraCycleComponent inspector (GPL-33): [CameraCycleComponent.cameraNames] as an ordered list of camera objects
 * (add, remove, reorder, a camera picker per row), saved as one undoable field change; the button and the input action
 * keep their generic pickers.
 */
fun CameraCycleComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    val names = CameraCycleNames.split(cameraNames)
    val picker = StringListEditor.ItemPicker { id, _, value, onPick ->
        ImGui.setNextItemWidth(-1f)
        if (ImGui.beginCombo("##camera.$id", strings.getString("$CYCLE.cameraNames.pick"))) {
            engine.sceneManager.currentScene?.let(CameraCycleNames::cameras)?.forEach { name ->
                if (ImGui.selectable("$name##$id.$name", name == value)) onPick(name)
            }
            ImGui.endCombo()
        }
        val scene = engine.sceneManager.currentScene
        if (value.isNotEmpty() && scene != null && scene.findFirstByName(value)?.getComponent<CameraComponent>() == null) {
            ImGui.textColored(1f, 0.6f, 0.2f, 1f, strings.getString("$CYCLE.cameraNames.missing", value))
        }
    }
    StringListEditor.draw(engine, "cameraCycle.cameraNames", strings.getString("$CYCLE.cameraNames"), "$CYCLE.cameraNames.tooltip", names, picker)
        ?.let { edited ->
            val field = CameraCycleComponent::class.java.getDeclaredField("cameraNames")
            engine.eventSystem.publish(ComponentFieldAction.Set(this, field, CameraCycleNames.join(edited)))
        }
    reflectedImgui(engine, skip = setOf("cameraNames"))
}
