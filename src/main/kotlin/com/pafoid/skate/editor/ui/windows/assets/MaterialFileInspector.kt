package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.commands.objects.MaterialState
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.components.materialValueRows
import com.pafoid.skate.editor.imgui.components.textureRefRow
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.MaterialOps
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.runFromEditor
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.render.material.MaterialAsset
import imgui.ImGui
import imgui.type.ImString
import java.io.File

class MaterialFileDraft {
    var file: File? = null
        private set
    private var asset: MaterialAsset? = null
    private var savedName = ""
    private var savedState = MaterialState()

    var name = ""
    var state = MaterialState()
        private set

    var error: String? = null
        private set

    val dirty: Boolean get() = asset != null && (name != savedName || state != savedState)

    fun show(file: File, text: String, resolveTexture: (String) -> Texture?) {
        if (file == this.file && dirty) return
        this.file = file
        val parsed = runCatching { MaterialAsset.fromJson(text).let { it to MaterialState.of(it.toMaterial(resolveTexture)) } }
        error = parsed.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }
        asset = parsed.getOrNull()?.first
        savedName = asset?.name.orEmpty()
        savedState = parsed.getOrNull()?.second ?: MaterialState()
        revert()
    }

    fun edit(next: MaterialState) {
        state = next
    }

    fun revert() {
        name = savedName
        state = savedState
    }

    fun text(relativize: (String) -> String): String {
        val base = asset ?: MaterialAsset()
        val values = MaterialAsset.from(state.validated().toMaterial(), name)
        return base.copy(
            name = name,
            params = values.params,
            textures = values.textures.mapValues { relativize(it.value) },
            doubleSided = values.doubleSided,
            alphaMode = values.alphaMode,
            alphaCutoff = values.alphaCutoff,
            shader = values.shader,
            surface = values.surface,
            version = MaterialAsset.CURRENT_VERSION,
        ).toJson()
    }

    fun applied() {
        savedName = name
        savedState = state
    }
}

/**
 * The Properties window section for a `.skmat` selected in the Project window: the material's name, values and textures
 * with the object inspector's widgets, then Revert and Apply.
 */
class MaterialFileInspector(
    private val engine: Engine,
    /** The editor's one session (Editor.kt): Apply runs material.saveFile on it. */
    private val session: EditorSession,
) : FileInspector {
    internal val draft = MaterialFileDraft()
    private var loadedFor: Pair<File, Long>? = null
    private val nameBuffer = ImString(128)

    override fun handles(file: File): Boolean = isMaterialFile(file)

    internal fun refresh(file: File) {
        val key = file to file.lastModified()
        if (key == loadedFor && file == draft.file) return
        loadedFor = key
        runCatching { file.readText() }.getOrNull()?.let { draft.show(file, it, engine.assetsManager::getTexture) }
    }

    internal fun apply(file: File): Boolean {
        val paths = engine.assetsManager.paths
        val result = MaterialOps.saveFile.runFromEditor(session, MaterialOps.MaterialFile(file, draft.text(paths::relativize)))
        if (result !is OpResult.Ok) return false
        draft.applied()
        loadedFor = file to file.lastModified()
        return true
    }


    override fun render(file: File) {
        refresh(file)
        val strings = engine.stringManager
        fun s(key: String) = strings.getString("material.$key")

        ImGui.text("${Icons.SLIDERS} ${file.name}")
        MImGui.textDisabled(strings.getString("material.file.hint"))
        ImGui.separator()
        ImGui.spacing()
        draft.error?.let {
            MImGui.warningText("${Icons.INFO} ${strings.getString("material.file.invalid", it)}")
            return
        }

        MImGui.row(s("file.name"), "skmat_name") {
            nameBuffer.set(draft.name)
            ImGui.setNextItemWidth(-1f)
            if (ImGui.inputText("##value", nameBuffer)) draft.name = nameBuffer.get()
            Tooltips.showIfPresent(strings, "material.file.name${Tooltips.SUFFIX}")
        }
        materialValueRows(draft.state, draft, engine, ::s, draft::edit)

        val state = draft.state
        fun texture(slot: String, value: Texture?, set: (Texture?) -> MaterialState) =
            textureRefRow(engine, "skmat_tex_$slot", "material.$slot", value, engine.assetsManager::getTexture) { draft.edit(set(it)) }
        texture("baseColorTexture", state.baseColorTexture) { draft.state.copy(baseColorTexture = it) }
        texture("normalTexture", state.normalMap) { draft.state.copy(normalMap = it) }
        texture("metallicRoughnessTexture", state.metallicRoughnessTexture) { draft.state.copy(metallicRoughnessTexture = it) }
        texture("aoTexture", state.aoTexture) { draft.state.copy(aoTexture = it) }
        texture("emissiveTexture", state.emissiveTexture) { draft.state.copy(emissiveTexture = it) }

        ImGui.spacing()
        ImGui.beginDisabled(!draft.dirty)
        if (strings.tipped(ImGui.button(strings.label("btn.config.revert", "${Icons.UNDO} ")), "btn.config.revert")) draft.revert()
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("btn.config.apply", "${Icons.CHECK} ")), "btn.config.apply")) apply(file)
        ImGui.endDisabled()
    }
}

private fun isMaterialFile(file: File): Boolean = file.extension.equals(MaterialAsset.EXTENSION, ignoreCase = true)
