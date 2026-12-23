package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.ui.actions.ComponentEdits
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.GameObjectRef
import com.pafoid.skate.engine.ecs.components.MultilineText
import imgui.ImGui
import imgui.flag.ImGuiInputTextFlags
import imgui.type.ImString
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.serializerOrNull
import java.lang.reflect.Field
import java.util.IdentityHashMap

object StringFields {

    private val savedNames = HashMap<Class<*>, Set<String>?>()

    /** Below this width (in font sizes) a GameObject reference's picker goes under its text field. */
    private const val MIN_SIDE_BY_SIDE_EMS = 16f

    private const val MULTILINE_ROWS = 3f

    /** True when [field] of [type] is a String the scene file saves. */
    @OptIn(ExperimentalSerializationApi::class)
    fun isEditable(type: Class<*>, field: Field): Boolean {
        if (field.type != String::class.java) return false
        val names = savedNames.getOrPut(type) {
            runCatching { serializerOrNull(type)?.descriptor?.let { d -> (0 until d.elementsCount).map(d::getElementName).toSet() } }
                .getOrNull()
        }
        return names == null || field.name in names
    }

    fun isGameObjectRef(field: Field): Boolean = field.isAnnotationPresent(GameObjectRef::class.java)

    fun isMultiline(field: Field): Boolean = field.isAnnotationPresent(MultilineText::class.java)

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

    private class Draft(
        val field: Field,
        val text: ImString,
        var editing: Boolean = false,
        var frame: Int = -1,
        var paths: AssetPaths? = null,
    )

    /** Keyed by identity: many components are data classes whose equals/hashCode change while edited. */
    private val drafts = IdentityHashMap<Component, HashMap<String, Draft>>()

    private fun read(component: Component, field: Field): String? = field.also { it.isAccessible = true }.get(component) as String?

    private fun draftFor(component: Component, field: Field): Draft =
        drafts.getOrPut(component) { HashMap() }
            .getOrPut(field.name) { Draft(field, ImString(read(component, field).orEmpty(), 256)) }

    internal fun track(component: Component, field: Field, text: String, editing: Boolean, frame: Int) {
        draftFor(component, field).apply { this.text.set(text); this.editing = editing; this.frame = frame }
    }

    /**
     * Once per frame after every window drew: a field still being typed in that was not drawn in [frame] is
     * committed (one command), then forgotten; undrawn idle drafts are dropped.
     */
    fun endFrame(frame: Int) {
        val byComponent = drafts.entries.iterator()
        while (byComponent.hasNext()) {
            val (component, fields) = byComponent.next()
            val byField = fields.values.iterator()
            while (byField.hasNext()) {
                val d = byField.next()
                if (d.frame == frame) continue
                if (d.editing) commit(component, d)
                byField.remove()
            }
            if (fields.isEmpty()) byComponent.remove()
        }
    }

    private fun commit(component: Component, d: Draft) {
        val old = read(component, d.field)
        val value = valueFor(old, GuidAssetValues.stored(d.paths, d.field, d.text.get()))
        if (value != old) ComponentEdits.set(component, d.field, value)
    }

    fun imgui(engine: Engine, component: Component, field: Field, label: String) {
        val strings = engine.stringManager
        val current = field.get(component) as String?
        val d = draftFor(component, field)
        d.frame = ImGui.getFrameCount()
        val draft = d.text
        val paths = engine.assetsManager.paths
        d.paths = paths
        if (!d.editing) draft.set(GuidAssetValues.shown(paths, field, current.orEmpty()))
        val id = "##string.${field.name}"
        val assetKind = AssetRefs.kindOf(field)
        val isActionRef = InputActionRefs.isInputActionRef(field)
        val isModelRef = PredictionModelRefs.isPredictionModelRef(field)
        val isRef = isGameObjectRef(field) || assetKind != null || isActionRef || isModelRef

        ImGui.pushTextWrapPos(0f)
        ImGui.textUnformatted(label)
        ImGui.popTextWrapPos()
        val pickerBeside = isRef && ImGui.getContentRegionAvailX() >= ImGui.getFontSize() * MIN_SIDE_BY_SIDE_EMS
        ImGui.setNextItemWidth(if (pickerBeside) ImGui.getContentRegionAvailX() * 0.6f else -1f)
        if (isMultiline(field)) {
            val height = ImGui.getTextLineHeight() * MULTILINE_ROWS + ImGui.getStyle().framePaddingY * 2f
            ImGui.inputTextMultiline(id, draft, -1f, height)
        } else {
            ImGui.inputText(id, draft, ImGuiInputTextFlags.None)
        }
        UiProbe.item(field.name, label, value = draft.get())
        if (ImGui.isItemDeactivatedAfterEdit()) {
            d.editing = false
            set(component, field, valueFor(current, GuidAssetValues.stored(paths, field, draft.get())))
        } else {
            d.editing = ImGui.isItemActive()
        }
        if (!isRef) return

        if (isActionRef) {
            if (pickerBeside) ImGui.sameLine()
            InputActionRefPicker.combo(engine, "${System.identityHashCode(component)}.${field.name}", current) {
                set(component, field, valueFor(current, it.orEmpty()))
            }
            InputActionRefPicker.flag(engine, current)
            return
        }
        if (isModelRef) {
            if (pickerBeside) ImGui.sameLine()
            PredictionModelRefPicker.combo(engine, "${System.identityHashCode(component)}.${field.name}", current) {
                set(component, field, valueFor(current, it.orEmpty()))
            }
            PredictionModelRefPicker.flag(engine, current)
            return
        }
        if (assetKind != null) {
            assetPicker(engine, component, field, assetKind, pickerBeside)
            return
        }
        objectPicker(engine, field.name, current, pickerBeside) { set(component, field, it) }
    }

    private fun assetPicker(engine: Engine, component: Component, field: Field, kind: AssetFolder, beside: Boolean) {
        val paths = engine.assetsManager.paths
        val current = field.get(component) as String?
        val nameFilter = AssetRefs.nameFilterOf(field)
        AssetRefPicker.dropTarget(kind, nameFilter) {
            set(component, field, GuidAssetValues.stored(paths, field, it))
        }
        Tooltips.text(engine.stringManager.getString("inspector.asset_ref.drop_hint", kind.dirName))
        if (beside) ImGui.sameLine()
        val picked = current?.let { GuidAssetValues.pickerPath(paths, field, it) }
        val pickerId = "${System.identityHashCode(component)}.${field.name}"
        AssetRefPicker.combo(engine, pickerId, picked, kind, nameFilter) {
            set(component, field, valueFor(current, GuidAssetValues.stored(paths, field, it.orEmpty())))
        }
        AssetRefPicker.flag(engine, current, kind)
    }

    internal var pickerProbe: ((String, (String?) -> Unit) -> Unit)? = null

    /**
     * The GameObject reference picker, after the reference's text field (the last item): that field accepts objects
     * dragged from the hierarchy, then a dropdown of the scene's object names (beside it when [beside]), then a note
     * when the named object is not in the scene.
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

    private fun set(component: Component, field: Field, value: String?) {
        drafts[component]?.get(field.name)?.let { it.text.set(GuidAssetValues.shown(it.paths, field, value.orEmpty())) }
        ComponentEdits.set(component, field, value)
    }
}
