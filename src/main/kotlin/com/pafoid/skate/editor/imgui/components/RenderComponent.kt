package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.editor.assets.ProjectShaders
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.editor.commands.objects.MaterialState
import com.pafoid.skate.editor.events.MaterialAction
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.components.RenderComponent
import imgui.ImGui
import imgui.flag.ImGuiColorEditFlags
import imgui.flag.ImGuiTreeNodeFlags
import imgui.type.ImInt
import org.joml.Vector3f
import org.joml.Vector4f
import java.io.File

fun RenderComponent.imgui(engine: Engine) {
    modelPicker(engine)

    textureScale = MImGui.dragFloat(
        engine.stringManager.getString("component.RenderComponent.textureScale"),
        textureScale
    )

    renderMode = MImGui.enumDropdown(engine.stringManager.getString("component.RenderComponent.renderMode"), renderMode)

    val castShadowLabel = engine.stringManager.getString("component.RenderComponent.castShadow")
    if (MImGui.checkbox(castShadowLabel, castShadow, "castShadow")) {
        castShadow = !castShadow
    }

    val receiveShadowLabel = engine.stringManager.getString("component.RenderComponent.receiveShadow")
    if (MImGui.checkbox(receiveShadowLabel, receiveShadow, "receiveShadow")) {
        receiveShadow = !receiveShadow
    }

    materialInspector(engine)
}

/** Model row (REN-47): current model, a picker and a drop target; the change is an undoable command. */
private fun RenderComponent.modelPicker(engine: Engine) {
    val strings = engine.stringManager
    val kind = AssetFolder.MODELS
    val current = model?.path?.takeIf { it.isNotEmpty() }
    fun pick(path: String?) {
        if (path != null && path != current) engine.eventSystem.publish(MaterialAction.SetModel(this, path))
    }
    ImGui.pushID("model_${System.identityHashCode(this)}")
    ImGui.pushTextWrapPos(0f)
    ImGui.textUnformatted(strings.getString("component.RenderComponent.model"))
    ImGui.textDisabled(current ?: strings.getString("inspector.asset_ref.none"))
    ImGui.popTextWrapPos()
    Tooltips.showIfPresent(strings, "component.RenderComponent.model.tooltip")
    AssetRefPicker.dropTarget(kind, ::pick)
    AssetRefPicker.combo(engine, "model.${System.identityHashCode(this)}", current, kind, ::pick)
    AssetRefPicker.flag(engine, current, kind)
    ImGui.popID()
}

/**
 * The linked `.skmat` (REN-50, field `materialPath`): label with its tooltip, the linked file, and a Materials asset
 * picker and drop target. Picking loads the file into the override as one undoable command (like Load...).
 */
private fun RenderComponent.materialAssetRow(engine: Engine) {
    val strings = engine.stringManager
    val kind = AssetFolder.MATERIALS
    val key = "component.RenderComponent.materialPath"
    val linked = materialPath
    fun pick(path: String?) {
        if (path == null) {
            if (linked != null) engine.eventSystem.publish(MaterialAction.Unlink(this))
            return
        }
        val file = materialFile(engine.assetsManager.paths, path) ?: return
        engine.eventSystem.publish(MaterialAction.Load(this, file))
    }
    ImGui.pushTextWrapPos(0f)
    ImGui.textUnformatted(strings.getString(key))
    Tooltips.showIfPresent(strings, key + Tooltips.SUFFIX)
    ImGui.textDisabled(linked?.let { File(it).name } ?: strings.getString("material.asset.none"))
    linked?.let { Tooltips.always(it) }
    ImGui.popTextWrapPos()
    AssetRefPicker.dropTarget(kind, ::pick)
    AssetRefPicker.combo(engine, "materialPath.${System.identityHashCode(this)}", null, kind, ::pick)
    AssetRefPicker.dropTarget(kind, ::pick)
}

/** The absolute file of a picked material [path] (project-relative, absolute or an `engine:` default), or null. */
internal fun materialFile(paths: AssetPaths, path: String): String? =
    if (EngineDefaults.isReference(path)) paths.engineDefaults.resolve(path)?.absolutePath
    else File(paths.absolute(path)).takeIf { it.isFile }?.absolutePath

/** The Shader combo's choices, scanned once per opening (EDT-80). */
private val shaderOptions = ProjectShaders.OptionsCache()

/** Shared by every material inspector so a gesture survives redraws; see [MaterialEditSession]. */
private val materialSession = MaterialEditSession()

/**
 * Material section (EDT-17): edits the component's material override live, one undo step per gesture, and links it
 * to a `.skmat` asset (save as / save / load / unlink). Without an override it shows the model's own material
 * read-only and offers to create one or load an asset.
 */
private fun RenderComponent.materialInspector(engine: Engine) {
    val strings = engine.stringManager
    fun s(key: String) = strings.getString("material.$key")
    fun publish(action: MaterialAction) = engine.eventSystem.publish(action)

    ImGui.pushID("material_${System.identityHashCode(this)}")
    ImGui.separator()
    if (!ImGui.collapsingHeader(strings.label("material.section"), ImGuiTreeNodeFlags.DefaultOpen)) {
        ImGui.popID()
        return
    }

    val mat = material
    if (mat == null) {
        ImGui.pushTextWrapPos(0f)
        ImGui.textDisabled(s("override.none"))
        ImGui.popTextWrapPos()
        if (MImGui.fitButton("${s("override.create")}##override_create")) publish(MaterialAction.CreateOverride(this))
        tooltip(s("override.create.tooltip"))
        MImGui.sameLineIfFits(MImGui.buttonWidth(s("asset.load")))
        if (MImGui.fitButton("${s("asset.load")}##asset_load")) publish(MaterialAction.Load(this))
        tooltip(s("asset.load.tooltip"))
        ImGui.popID()
        return
    }

    materialAssetRow(engine)
    if (materialPath != null) {
        if (MImGui.fitButton("${s("asset.save")}##asset_save")) publish(MaterialAction.Save(this))
        tooltip(s("asset.save.tooltip"))
        MImGui.sameLineIfFits(MImGui.buttonWidth(s("asset.saveAs")))
    }
    if (MImGui.fitButton("${s("asset.saveAs")}##asset_save_as")) publish(MaterialAction.SaveAs(this))
    tooltip(s("asset.saveAs.tooltip"))
    MImGui.sameLineIfFits(MImGui.buttonWidth(s("asset.load")))
    if (MImGui.fitButton("${s("asset.load")}##asset_load")) publish(MaterialAction.Load(this))
    tooltip(s("asset.load.tooltip"))
    if (materialPath != null) {
        MImGui.sameLineIfFits(MImGui.buttonWidth(s("asset.unlink")))
        if (MImGui.fitButton("${s("asset.unlink")}##asset_unlink")) publish(MaterialAction.Unlink(this))
        tooltip(s("asset.unlink.tooltip"))
    }
    MImGui.sameLineIfFits(MImGui.buttonWidth(s("override.remove")))
    if (MImGui.fitButton("${s("override.remove")}##override_remove")) publish(MaterialAction.RemoveOverride(this))
    tooltip(s("override.remove.tooltip"))

    materialFields(mat, engine, gameObject?.name, ::s)
    ImGui.popID()
}

/**
 * Once per frame after every window drew (EDT-40): turns finished material gestures into commands. Runs even when
 * no material section is drawn, so a gesture cut short by a selection change is still recorded, on its own object.
 */
fun settleMaterialEdits(events: EventSystem, anyItemActive: Boolean) {
    materialSession.settle(anyItemActive).forEach { edit ->
        events.publish(MaterialAction.Edit(edit.material, edit.before, edit.after, edit.target))
    }
}

private fun materialFields(mat: Material, engine: Engine, target: String?, s: (String) -> String) {
    var d = materialSession.current(mat)
    fun preview(next: MaterialState) {
        d = next
        materialSession.preview(mat, next, target)
    }

    materialValueRows(d, mat, engine, s, ::preview)
    d = materialSession.current(mat)

    val none = s("texture.select")
    fun texture(id: String, label: String, value: Texture?, set: (Texture?) -> MaterialState) {
        ImGui.pushID(id)
        val picked = MImGui.textureDropdown(label, value, engine.assetsManager, none)
        ImGui.popID()
        if (picked !== value) preview(set(picked))
    }
    texture("tex_base", s("baseColorTexture"), d.baseColorTexture) { d.copy(baseColorTexture = it) }
    texture("tex_normal", s("normalTexture"), d.normalMap) { d.copy(normalMap = it) }
    texture("tex_mr", s("metallicRoughnessTexture"), d.metallicRoughnessTexture) { d.copy(metallicRoughnessTexture = it) }
    texture("tex_ao", s("aoTexture"), d.aoTexture) { d.copy(aoTexture = it) }
    texture("tex_emissive", s("emissiveTexture"), d.emissiveTexture) { d.copy(emissiveTexture = it) }
}

/**
 * The material value rows (everything but textures), shared by the object inspector and the `.skmat` file inspector
 *. [shaderKey] keys the Shader combo's cached options; [onChange] gets every edit.
 */
internal fun materialValueRows(state: MaterialState, shaderKey: Any, engine: Engine, s: (String) -> String, onChange: (MaterialState) -> Unit) {
    var d = state
    fun preview(next: MaterialState) {
        d = next
        onChange(next)
    }
    row("baseColor", s("baseColor"), "material.baseColor.tooltip") {
        val c = floatArrayOf(d.baseColor.x, d.baseColor.y, d.baseColor.z, d.baseColor.w)
        if (ImGui.colorEdit4("##value", c)) preview(d.copy(baseColor = Vector4f(c[0], c[1], c[2], c[3])))
    }
    row("baseColorFactor", s("baseColorFactor"), "material.baseColorFactor.tooltip") {
        val v = floatArrayOf(d.baseColorFactor)
        if (ImGui.dragFloat("##value", v, 0.01f, 0f, 10f)) preview(d.copy(baseColorFactor = v[0]))
    }
    row("metallic", s("metallicFactor"), "material.metallicFactor.tooltip") {
        val v = floatArrayOf(d.metallic)
        if (ImGui.sliderFloat("##value", v, 0f, 1f)) preview(d.copy(metallic = v[0]))
    }
    row("roughness", s("roughnessFactor"), "material.roughnessFactor.tooltip") {
        val v = floatArrayOf(d.roughness)
        if (ImGui.sliderFloat("##value", v, 0f, 1f)) preview(d.copy(roughness = v[0]))
    }
    row("emissive", s("emissiveFactor"), "material.emissiveFactor.tooltip") {
        // HDR: emissive above 1 feeds bloom
        val e = floatArrayOf(d.emissive.x, d.emissive.y, d.emissive.z)
        val flags = ImGuiColorEditFlags.HDR or ImGuiColorEditFlags.Float
        if (ImGui.colorEdit3("##value", e, flags)) preview(d.copy(emissive = Vector3f(e[0], e[1], e[2])))
    }
    row("alphaMode", s("alphaMode"), "material.alphaMode.tooltip") {
        val names = EnumLabels.all(engine.stringManager, AlphaMode.entries)
        val index = ImInt(d.alphaMode.ordinal)
        if (ImGui.combo("##value", index, names, names.size)) preview(d.copy(alphaMode = AlphaMode.entries[index.get()]))
    }
    if (d.alphaMode == AlphaMode.MASK) {
        row("alphaCutoff", s("alphaCutoff"), "material.alphaCutoff.tooltip") {
            val v = floatArrayOf(d.alphaCutoff)
            if (ImGui.sliderFloat("##value", v, 0f, 1f)) preview(d.copy(alphaCutoff = v[0]))
        }
    }
    row("doubleSided", s("doubleSided"), "material.doubleSided.tooltip") {
        if (ImGui.checkbox("##value", d.doubleSided)) preview(d.copy(doubleSided = !d.doubleSided))
    }
    row("surface", engine.stringManager.getString("material.surface"), "material.surface.tooltip") {
        // EDT-138 (REN-44): the built-in surfaces, by translated name.
        val names = SurfaceTypes.ALL.map { engine.stringManager.getString(surfaceNameKey(it.id)) }.toTypedArray()
        val index = ImInt(SurfaceTypes.ALL.indexOf(SurfaceTypes[d.surface]).coerceAtLeast(0))
        if (ImGui.combo("##value", index, names, names.size)) preview(d.copy(surface = SurfaceTypes.ALL[index.get()].id))
    }
    row("shader", s("shader"), "material.shader.tooltip") {
        // EDT-80: null is the schema's shader
        val engineTag = s("shader.engine")
        val none = s("shader.none")
        val current = d.shader
        val open = ImGui.beginCombo("##value", current?.let { ProjectShaders.label(it, engineTag) } ?: none)
        val options = shaderOptions.frame(shaderKey, open, engine.assetsManager.paths.projectRoot, current)
        if (open) {
            if (ImGui.selectable(none, current == null) && current != null) preview(d.copy(shader = null))
            for (ref in options) {
                if (ImGui.selectable("${ProjectShaders.label(ref, engineTag)}##$ref", ref == current) && ref != current) {
                    preview(d.copy(shader = ref))
                }
                if (ImGui.isItemHovered()) Tooltips.text(ref)
            }
            ImGui.endCombo()
        }
    }
}

/** Translated name of the surface [id] (the terrain layer picker's names). */
internal fun surfaceNameKey(id: String) = "component.TerrainComponent.surface.$id"

/** Label | control row with an ID that does not depend on the (translated) label. */
private fun row(id: String, label: String, tooltipKey: String, control: () -> Unit) {
    // EDT-100: the shared row sizes the label column to the window (or stacks it when narrow).
    MImGui.row(label, id) {
        control()
        MImGui.strings?.let { Tooltips.showIfPresent(it, tooltipKey) }
    }
}

private fun tooltip(text: String) {
    Tooltips.text(text)
}
