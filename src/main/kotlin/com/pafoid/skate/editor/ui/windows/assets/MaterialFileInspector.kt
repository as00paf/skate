package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.objects.MaterialState
import com.pafoid.skate.editor.commands.project.SaveMaterialFileCommand
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.components.materialValueRows
import com.pafoid.skate.editor.imgui.components.textureRefRow
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.material.MaterialAsset
import imgui.ImGui
import imgui.type.ImString
import java.io.File

/**
 * Edits of one `.skmat` file until Apply or Revert. The values are a [MaterialState], the same model the
 * object inspector edits, so both show the same widgets. Reloads when another file is shown, or when the file changes
 * on disk while nothing is being edited. Pure.
 */
class MaterialFileDraft {
    var file: File? = null
        private set
    private var asset: MaterialAsset? = null
    private var savedName = ""
    private var savedState = MaterialState()

    var name = ""
    var state = MaterialState()
        private set

    /** The file is not a readable material: nothing to edit. */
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

    /** The edited material as the file's text; texture paths go through [relativize] (project-relative, `engine:`). */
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
            version = MaterialAsset.CURRENT_VERSION,
        ).toJson()
    }

    fun applied() {
        savedName = name
        savedState = state
    }

    companion object {
        fun handles(file: File): Boolean = file.extension.equals(MaterialAsset.EXTENSION, ignoreCase = true)

        /**
         * Reloads [file] into the material of every RenderComponent of [scenes] linked to it ([absolute] turns a
         * saved `materialPath` into a file path), in place so open undo steps keep their material; returns how many.
         */
        fun reloadLinked(scenes: List<Scene>, file: File, absolute: (String) -> String, readText: (File) -> String?, resolveTexture: (String) -> Texture?): Int {
            val target = file.absoluteFile.normalize()
            val values by lazy { readText(file)?.let { text -> runCatching { MaterialAsset.fromJson(text).toMaterial(resolveTexture) }.getOrNull() } }
            var count = 0
            fun walk(obj: GameObject) {
                obj.getComponent<RenderComponent>()?.let { render ->
                    val path = render.materialPath
                    val loaded = values
                    if (path != null && loaded != null && File(absolute(path)).absoluteFile.normalize() == target) {
                        val material = render.material ?: Material().also { render.material = it }
                        MaterialState.of(loaded).applyTo(material)
                        count++
                    }
                }
                obj.children.forEach(::walk)
            }
            scenes.forEach { scene -> scene.children.forEach(::walk) }
            return count
        }
    }
}

/**
 * The Properties window section for a `.skmat` selected in the Project window: the material's name, values
 * and textures with the object inspector's widgets, then Revert and Apply. Apply is a [SaveMaterialFileCommand]:
 * undoable, it saves the file and reloads every object linked to it; a failed write keeps the edits in the draft.
 */
class MaterialFileInspector(
    private val engine: Engine,
    /** Runs the save as an undoable command; the editor's undo manager reports a failure in the error dialog. */
    private val execute: (Command) -> Unit = { it.execute() },
) : FileInspector {
    internal val draft = MaterialFileDraft()
    private var loadedFor: Pair<File, Long>? = null
    private val nameBuffer = ImString(128)

    override fun handles(file: File): Boolean = MaterialFileDraft.handles(file)

    /** Loads [file] into the draft when it is new or changed on disk. */
    internal fun refresh(file: File) {
        val key = file to file.lastModified()
        if (key == loadedFor && file == draft.file) return
        loadedFor = key
        runCatching { file.readText() }.getOrNull()?.let { draft.show(file, it, engine.assetsManager::getTexture) }
    }

    /** Saves the draft to [file] and reloads the linked objects; false when the write failed. */
    internal fun apply(file: File): Boolean {
        val paths = engine.assetsManager.paths
        val command = SaveMaterialFileCommand(file, draft.text(paths::relativize)) { reloadLinked(file) }
        execute(command)
        if (!command.wasSuccessful()) return false
        draft.applied()
        loadedFor = file to file.lastModified()
        return true
    }

    private fun reloadLinked(file: File) {
        MaterialFileDraft.reloadLinked(engine.sceneManager.openScenes, file, engine.assetsManager.paths::absolute,
            { f -> runCatching { f.readText() }.getOrNull() }, engine.assetsManager::getTexture)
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
