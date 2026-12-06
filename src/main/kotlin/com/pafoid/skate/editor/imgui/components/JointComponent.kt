package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.ImGuiIds
import com.pafoid.skate.editor.commands.objects.JointSettings
import com.pafoid.skate.editor.events.JointAction
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.JointComponent
import com.pafoid.skate.engine.ecs.components.JointType
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.getComponent
import imgui.ImGui
import imgui.type.ImInt
import org.joml.Vector3f
import java.util.WeakHashMap

/** Edits are made on a working copy while a widget is held, then committed as one command on release. */
private val working = WeakHashMap<JointComponent, JointSettings>()

/** Pure logic of the joint's connected-body picker (PHY-39). */
internal object JointBodies {
    /** Objects with a [RigidBody3D] under [root], in hierarchy order. */
    fun bodies(root: GameObject?, out: MutableList<GameObject> = ArrayList()): List<GameObject> {
        root ?: return out
        if (root.getComponent<RigidBody3D>() != null) out.add(root)
        root.persistentChildren.forEach { bodies(it, out) }
        return out
    }

    /** Bodies [owner]'s joint can connect to: every body in the scene but its own. */
    fun candidates(root: GameObject?, owner: GameObject?): List<GameObject> = bodies(root).filter { it !== owner }

    /** GUID to store when [dropped] is dragged from the hierarchy onto the picker; null when it is not a candidate. */
    fun dropGuid(candidates: List<GameObject>, dropped: GameObject?): String? =
        dropped?.takeIf { d -> candidates.any { it === d } }?.guid
}

fun JointComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    fun s(key: String) = strings.getString("component.JointComponent.$key")
    ImGui.pushID(System.identityHashCode(this))

    val live = JointSettings.of(this)
    val state = working[this] ?: live
    var commit = false
    var edited = false
    val draft = state.deepCopy()
    var next = draft

    fun after() {
        if (ImGui.isItemDeactivatedAfterEdit()) commit = true
    }

    fun vec(label: String, v: Vector3f) {
        val a = floatArrayOf(v.x, v.y, v.z)
        MImGui.row(s(label), label) {
            if (ImGui.dragFloat3("##value", a, 0.01f)) { v.set(a[0], a[1], a[2]); edited = true }
            after()
        }
    }

    fun flt(label: String, get: Float, set: (Float) -> Unit) {
        val a = floatArrayOf(get)
        MImGui.row(s(label), label) {
            if (ImGui.dragFloat("##value", a, 0.01f)) { set(a[0]); edited = true }
            after()
        }
    }

    val types = EnumLabels.all(strings, JointType.entries)
    val typeIndex = ImInt(draft.jointType.ordinal)
    val typePicked = MImGui.field(s("jointType"), "jointType") {
        ImGui.combo("##value", typeIndex, types, types.size).also { Tooltips.showIfPresent(strings, "component.JointComponent.jointType.tooltip") }
    }
    if (typePicked) {
        next = draft.copy(jointType = JointType.entries[typeIndex.get()])
        working.remove(this)
        engine.eventSystem.publish(JointAction.Edit(this, next))
        ImGui.popID()
        return
    }

    val candidates = JointBodies.candidates(engine.sceneManager.currentScene, gameObject)
    val names = (listOf(s("worldAnchor")) + candidates.map { it.name }).toTypedArray()
    val currentIndex = candidates.indexOfFirst { it.guid == draft.connectedBodyGuid } + 1
    val connected = ImInt(currentIndex)
    var droppedGuid: String? = null
    val bodyPicked = MImGui.field(s("connectedBodyGuid"), "connectedBodyGuid") {
        val picked = ImGui.combo("##value", connected, names, names.size)
        Tooltips.showIfPresent(strings, "component.JointComponent.connectedBodyGuid.tooltip")
        // A rigid body dragged from the hierarchy connects too, like the GameObject reference picker
        if (ImGui.beginDragDropTarget()) {
            ImGui.acceptDragDropPayload<Int>("GAMEOBJECT_UID")?.let { uid ->
                droppedGuid = JointBodies.dropGuid(candidates, engine.gameObjectManager.getGameObject(uid))
            }
            ImGui.endDragDropTarget()
        }
        picked
    }
    if (bodyPicked || droppedGuid != null) {
        val guid = droppedGuid ?: if (connected.get() == 0) "" else candidates[connected.get() - 1].guid
        working.remove(this)
        engine.eventSystem.publish(JointAction.Edit(this, draft.copy(connectedBodyGuid = guid)))
        ImGui.popID()
        return
    }

    vec("anchor", draft.anchor)
    if (draft.connectedBodyGuid.isNotEmpty()) vec("connectedAnchor", draft.connectedAnchor)
    when (draft.jointType) {
        JointType.FIXED -> {}
        JointType.HINGE, JointType.SLIDER -> {
            vec("axis", draft.axis)
            vec("connectedAxis", draft.connectedAxis)
            flt("limitMin", draft.limitMin) { next = next.copy(limitMin = it) }
            flt("limitMax", draft.limitMax) { next = next.copy(limitMax = it) }
        }
        JointType.CONE_TWIST -> {
            flt("swingSpan1", draft.swingSpan1) { next = next.copy(swingSpan1 = it) }
            flt("swingSpan2", draft.swingSpan2) { next = next.copy(swingSpan2 = it) }
            flt("twistSpan", draft.twistSpan) { next = next.copy(twistSpan = it) }
        }
        JointType.SIX_DOF -> {
            vec("linearLower", draft.linearLower)
            vec("linearUpper", draft.linearUpper)
            vec("angularLower", draft.angularLower)
            vec("angularUpper", draft.angularUpper)
        }
    }

    if (edited) working[this] = next
    else if (!commit && !ImGui.isAnyItemActive()) working.remove(this)
    if (commit) {
        working.remove(this)
        engine.eventSystem.publish(JointAction.Edit(this, next))
    }
    ImGui.popID()
}
