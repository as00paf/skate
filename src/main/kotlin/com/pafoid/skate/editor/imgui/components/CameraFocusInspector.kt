package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraFocusComponent
import com.pafoid.skate.engine.ecs.components.CameraFocusTarget
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.UIButtonComponent
import imgui.ImGui
import imgui.flag.ImGuiDir
import imgui.flag.ImGuiTreeNodeFlags
import imgui.type.ImString

private const val FOCUS = "component.CameraFocusComponent"
private const val TARGET = "component.CameraFocusTarget"

/**
 * Edits of [CameraFocusComponent.targets] (GPL-33), free of ImGui so they are tested. The inspector runs inside the
 * edit tracker, which records each finished change as one undoable command.
 */
object CameraFocusEdits {
    /** Appends a viewpoint at [pose] (the camera's own transform), named "View N" with the first free N. */
    fun addFromPose(component: CameraFocusComponent, pose: Transform?): CameraFocusTarget {
        val taken = component.targets.mapTo(HashSet()) { it.name }
        val name = generateSequence(component.targets.size + 1) { it + 1 }.map { "View $it" }.first { it !in taken }
        return CameraFocusTarget(name).also { setFromPose(it, pose); component.targets += it }
    }

    /** Copies [pose]'s position and rotation into [target] (nothing when there is no transform). */
    fun setFromPose(target: CameraFocusTarget, pose: Transform?) {
        pose ?: return
        target.position.set(pose.translation)
        target.rotation.set(pose.rotation)
    }

    /** Moves the viewpoint at [from] to [to] (ignored when either is out of range). */
    fun move(component: CameraFocusComponent, from: Int, to: Int) {
        val list = component.targets
        if (from !in list.indices || to !in list.indices || from == to) return
        list.add(to, list.removeAt(from))
    }

    fun remove(component: CameraFocusComponent, index: Int) {
        if (index in component.targets.indices) component.targets.removeAt(index)
    }

    /** Names of the runtime UI buttons under [root] (any depth, hierarchy order): what a viewpoint can be bound to. */
    fun buttonNames(root: GameObject): List<String> {
        val out = LinkedHashSet<String>()
        fun walk(node: GameObject): Unit = node.persistentChildren.forEach { child ->
            if (child.getComponent<UIButtonComponent>() != null) out += child.name
            walk(child)
        }
        walk(root)
        return out.toList()
    }
}

/**
 * CameraFocusComponent inspector (GPL-33, GPL-41): the smoothing [CameraFocusComponent.sharpness], then one section per
 * viewpoint of [CameraFocusComponent.targets] (name, the runtime UI button that flies there, position and rotation)
 * with reorder, remove and "Set from camera". "Add viewpoint" captures the camera's current pose, so a shot is framed
 * with the transform gizmo and then added.
 */
fun CameraFocusComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    val range = FieldRange.of(CameraFocusComponent::class.java.getDeclaredField("sharpness"))
    inspectorRow(strings, "cameraFocus.sharpness", "$FOCUS.sharpness") {
        val v = floatArrayOf(sharpness)
        if (MImGui.dragFloatRanged("##sharpness", v, 0.05f, range)) sharpness = range.clamp(v[0])
    }

    val pose = gameObject?.getComponent<Transform>()
    sectionHeader("${strings.getString("$FOCUS.targets")} (${targets.size})")
    Tooltips.showIfPresent(strings, "$FOCUS.targets${Tooltips.SUFFIX}")
    if (targets.isEmpty()) wrappedHint(strings.getString("$FOCUS.targets.empty"))
    var edit: (() -> Unit)? = null
    targets.forEachIndexed { i, target ->
        ImGui.pushID("focus.$i")
        val open = ImGui.treeNodeEx("${target.name.ifEmpty { "-" }}###target", ImGuiTreeNodeFlags.DefaultOpen)
        if (open) {
            if (ImGui.arrowButton("##up", ImGuiDir.Up)) edit = { CameraFocusEdits.move(this, i, i - 1) }
            Tooltips.showIfPresent(strings, "inspector.list.up.tooltip")
            ImGui.sameLine()
            if (ImGui.arrowButton("##down", ImGuiDir.Down)) edit = { CameraFocusEdits.move(this, i, i + 1) }
            Tooltips.showIfPresent(strings, "inspector.list.down.tooltip")
            MImGui.sameLineIfFits(MImGui.buttonWidth(strings.getString("$FOCUS.setFromCamera")))
            if (strings.tippedWith(ImGui.button(strings.getString("$FOCUS.setFromCamera")), "$FOCUS.setFromCamera.tooltip")) {
                CameraFocusEdits.setFromPose(target, pose)
            }
            MImGui.sameLineIfFits(MImGui.buttonWidth("-"))
            if (strings.tippedWith(ImGui.button("-##remove"), "inspector.list.remove.tooltip")) edit = { CameraFocusEdits.remove(this, i) }

            inspectorRow(strings, "target.name", "$TARGET.name") { text("##name", target.name) { target.name = it } }
            inspectorRow(strings, "target.buttonName", "$TARGET.buttonName") {
                objectCombo(engine, "##button", target.buttonName) { target.buttonName = it }
            }
            MImGui.drawVec3Control(strings.getString("$TARGET.position"), target.position)
            Tooltips.showIfPresent(strings, "$TARGET.position${Tooltips.SUFFIX}")
            MImGui.drawVec3Control(strings.getString("$TARGET.rotation"), target.rotation)
            Tooltips.showIfPresent(strings, "$TARGET.rotation${Tooltips.SUFFIX}")
            ImGui.treePop()
        }
        ImGui.popID()
    }
    edit?.invoke()
    if (strings.tippedWith(ImGui.button(strings.getString("$FOCUS.add")), "$FOCUS.add.tooltip")) CameraFocusEdits.addFromPose(this, pose)
}

private fun text(id: String, value: String, set: (String) -> Unit) {
    val draft = ImString(value, 256)
    ImGui.setNextItemWidth(-1f)
    if (ImGui.inputText(id, draft)) set(draft.get())
}

/** A dropdown of the scene's runtime UI buttons ([CameraFocusEdits.buttonNames]) plus "none"; flags a missing one. */
private fun objectCombo(engine: Engine, id: String, current: String, set: (String) -> Unit) {
    val strings = engine.stringManager
    val none = strings.getString("inspector.string_field.none")
    ImGui.setNextItemWidth(-1f)
    if (ImGui.beginCombo(id, current.ifEmpty { none })) {
        if (ImGui.selectable("$none##none", current.isEmpty())) set("")
        engine.sceneManager.currentScene?.let(CameraFocusEdits::buttonNames)?.forEach { name ->
            if (ImGui.selectable("$name##$name", name == current)) set(name)
        }
        ImGui.endCombo()
    }
    if (current.isNotEmpty() && engine.sceneManager.currentScene?.findFirstByName(current) == null) {
        ImGui.textColored(1f, 0.6f, 0.2f, 1f, strings.getString("inspector.string_field.missing", current))
    }
}
