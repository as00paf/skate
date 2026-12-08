package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.events.ComponentFieldAction
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.AssetRef
import com.pafoid.skate.engine.ecs.components.GameObjectRef
import imgui.ImGui
import imgui.flag.ImGuiInputTextFlags
import imgui.type.ImString
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.serializerOrNull
import java.lang.reflect.Field
import java.util.IdentityHashMap
import com.pafoid.skate.engine.input.InputActionRef
import com.pafoid.skate.engine.net.PredictionModelRef

/**
 * String fields in the generic inspector (EDT-36). Every saved `String` field gets a text field; the edit is applied
 * through [ComponentFieldAction.Set] (one undoable command) when the field loses focus or Enter is pressed. Fields
 * annotated [GameObjectRef] also get an object picker: a dropdown of the scene's object names and a drop target for
 * objects dragged from the hierarchy. Fields annotated [AssetRef] get an [AssetRefPicker] (filtered list, Asset Browser
 * drops, missing-file flag). Fields annotated [InputActionRef] get an [InputActionRefPicker]
 * (known actions grouped by context, unknown-id flag; INP-12). Fields annotated
 * [PredictionModelRef] get a [PredictionModelRefPicker] (registered models, unknown-id flag; NET-09).
 *
 * A field being typed in that stops being drawn (another object selected, header collapsed, window closed) is
 * committed by [endFrame] instead of being lost (EDT-40).
 */
object StringFields {

    private val savedNames = HashMap<Class<*>, Set<String>?>()

    /** Below this width (in font sizes) a GameObject reference's picker goes under its text field (EDT-100). */
    private const val MIN_SIDE_BY_SIDE_EMS = 16f

    /**
     * True when [field] of [type] is a String the scene file saves. `kotlinx.serialization.Transient` runtime state
     * (e.g. `PlayerController.state`) is not JVM-transient, so the serializer's element names are the reference.
     */
    @OptIn(ExperimentalSerializationApi::class) // serializerOrNull(Class) is the only lookup for a runtime Class
    fun isEditable(type: Class<*>, field: Field): Boolean {
        if (field.type != String::class.java) return false
        val names = savedNames.getOrPut(type) {
            runCatching { serializerOrNull(type)?.descriptor?.let { d -> (0 until d.elementsCount).map(d::getElementName).toSet() } }
                .getOrNull()
        }
        return names == null || field.name in names
    }

    fun isGameObjectRef(field: Field): Boolean = field.isAnnotationPresent(GameObjectRef::class.java)

    /** Distinct object names under [root] in hierarchy order (pre-order, any depth), for the picker. */
    fun objectNames(root: GameObject): List<String> {
        val out = LinkedHashSet<String>()
        fun walk(node: GameObject) {
            node.persistentChildren.forEach { out.add(it.name); walk(it) }
        }
        walk(root)
        return out.toList()
    }

    /** Value to store for [text] typed into a field that held [old]: an emptied nullable (null) field stays null. */
    fun valueFor(old: String?, text: String): String? = if (old == null && text.isEmpty()) null else text

    /** Text being edited for one field; [frame] is the last ImGui frame it was drawn in. */
    private class Draft(val field: Field, val text: ImString, var editing: Boolean = false, var frame: Int = -1)

    /** Keyed by identity: many components are data classes whose equals/hashCode change while edited. */
    private val drafts = IdentityHashMap<Component, HashMap<String, Draft>>()

    private fun read(component: Component, field: Field): String? = field.also { it.isAccessible = true }.get(component) as String?

    private fun draftFor(component: Component, field: Field): Draft =
        drafts.getOrPut(component) { HashMap() }
            .getOrPut(field.name) { Draft(field, ImString(read(component, field).orEmpty(), 256)) }

    /** Records what the inspector drew for [field] this [frame] ([text] typed so far, [editing] while focused). */
    internal fun track(component: Component, field: Field, text: String, editing: Boolean, frame: Int) {
        draftFor(component, field).apply { this.text.set(text); this.editing = editing; this.frame = frame }
    }

    /**
     * Once per frame after every window drew: a field still being typed in that was not drawn in [frame] is
     * committed (one command), then forgotten; undrawn idle drafts are dropped.
     */
    fun endFrame(events: EventSystem, frame: Int) {
        val byComponent = drafts.entries.iterator()
        while (byComponent.hasNext()) {
            val (component, fields) = byComponent.next()
            val byField = fields.values.iterator()
            while (byField.hasNext()) {
                val d = byField.next()
                if (d.frame == frame) continue
                if (d.editing) {
                    val old = read(component, d.field)
                    val value = valueFor(old, d.text.get())
                    if (value != old) events.publish(ComponentFieldAction.Set(component, d.field, value))
                }
                byField.remove()
            }
            if (fields.isEmpty()) byComponent.remove()
        }
    }

    fun imgui(engine: Engine, component: Component, field: Field, label: String) {
        val strings = engine.stringManager
        val current = field.get(component) as String?
        val d = draftFor(component, field)
        d.frame = ImGui.getFrameCount()
        val draft = d.text
        val id = "##string.${field.name}"
        val assetKind = AssetRefs.kindOf(field)
        val isActionRef = InputActionRefs.isInputActionRef(field)
        val isModelRef = PredictionModelRefs.isPredictionModelRef(field)
        val isRef = isGameObjectRef(field) || assetKind != null || isActionRef || isModelRef

        // EDT-100: the label wraps and the field fills the width, so a narrow inspector never clips them.
        ImGui.pushTextWrapPos(0f)
        ImGui.textUnformatted(label)
        ImGui.popTextWrapPos()
        val pickerBeside = isRef && ImGui.getContentRegionAvailX() >= ImGui.getFontSize() * MIN_SIDE_BY_SIDE_EMS
        ImGui.setNextItemWidth(if (pickerBeside) ImGui.getContentRegionAvailX() * 0.6f else -1f)
        ImGui.inputText(id, draft, ImGuiInputTextFlags.None)
        if (ImGui.isItemDeactivatedAfterEdit()) {
            d.editing = false
            set(engine.eventSystem, component, field, valueFor(current, draft.get()))
        } else {
            d.editing = ImGui.isItemActive()
        }
        // Follow outside changes (undo, picker, drop) whenever the user is not typing in this field.
        if (!ImGui.isItemActive()) draft.set((field.get(component) as String?).orEmpty())
        if (!isRef) return

        if (isActionRef) {
            if (pickerBeside) ImGui.sameLine()
            InputActionRefPicker.combo(engine, "${System.identityHashCode(component)}.${field.name}", current) {
                set(engine.eventSystem, component, field, valueFor(current, it.orEmpty()))
            }
            InputActionRefPicker.flag(engine, current)
            return
        }
        if (isModelRef) {
            if (pickerBeside) ImGui.sameLine()
            PredictionModelRefPicker.combo(engine, "${System.identityHashCode(component)}.${field.name}", current) {
                set(engine.eventSystem, component, field, valueFor(current, it.orEmpty()))
            }
            PredictionModelRefPicker.flag(engine, current)
            return
        }
        if (assetKind != null) {
            val nameFilter = AssetRefs.nameFilterOf(field)
            AssetRefPicker.dropTarget(assetKind, nameFilter) { set(engine.eventSystem, component, field, it) }
            Tooltips.text(strings.getString("inspector.asset_ref.drop_hint", assetKind.dirName))
            if (pickerBeside) ImGui.sameLine()
            AssetRefPicker.combo(engine, "${System.identityHashCode(component)}.${field.name}", current, assetKind, nameFilter) {
                set(engine.eventSystem, component, field, valueFor(current, it.orEmpty()))
            }
            AssetRefPicker.flag(engine, current, assetKind)
            return
        }
        objectPicker(engine, field.name, current, pickerBeside) { set(engine.eventSystem, component, field, it) }
    }

    /** Called with the picker's id and its setter each time an object picker is drawn (tests, EDT-149). */
    internal var pickerProbe: ((String, (String?) -> Unit) -> Unit)? = null

    /**
     * The GameObject reference picker, after the reference's text field (the last item): that field accepts objects
     * dragged from the hierarchy, then a dropdown of the scene's object names (beside it when [beside]), then a note
     * when the named object is not in the scene. [set] gets the picked name (null for None on a nullable field).
     */
    internal fun objectPicker(engine: Engine, id: String, current: String?, beside: Boolean, set: (String?) -> Unit) {
        val strings = engine.stringManager
        acceptHierarchyDrop(engine, set)
        Tooltips.text(strings.getString("inspector.string_field.drop_hint"))

        if (beside) ImGui.sameLine()
        ImGui.setNextItemWidth(-1f)
        val scene = engine.sceneManager.currentScene
        val none = strings.getString("inspector.string_field.none")
        pickerProbe?.invoke(id, set)
        if (ImGui.beginCombo("##pick.$id", strings.getString("inspector.string_field.pick"))) {
            if (ImGui.selectable("$none##pick.none", current.isNullOrEmpty())) set(valueFor(current, ""))
            scene?.let(::objectNames)?.forEach { name ->
                if (ImGui.selectable("$name##pick.$id.$name", name == current)) set(name)
            }
            ImGui.endCombo()
        }
        if (!current.isNullOrEmpty() && scene != null && scene.findFirstByName(current) == null) {
            ImGui.pushTextWrapPos(0f)
            ImGui.textColored(1f, 0.6f, 0.2f, 1f, strings.getString("inspector.string_field.missing", current))
            ImGui.popTextWrapPos()
        }
    }

    private fun acceptHierarchyDrop(engine: Engine, set: (String?) -> Unit) {
        if (!ImGui.beginDragDropTarget()) return
        ImGui.acceptDragDropPayload<Int>("GAMEOBJECT_UID")?.let { uid ->
            engine.gameObjectManager.getGameObject(uid)?.let { set(it.name) }
        }
        ImGui.endDragDropTarget()
    }

    private fun set(events: EventSystem, component: Component, field: Field, value: String?) {
        drafts[component]?.get(field.name)?.text?.set(value.orEmpty())
        events.publish(ComponentFieldAction.Set(component, field, value))
    }
}
