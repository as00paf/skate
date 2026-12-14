package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.editor.commands.objects.AssignMaterialCommand
import com.pafoid.skate.editor.events.MaterialAction
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.MaterialOps
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.runFromEditor
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.render.material.MaterialAsset
import org.lwjgl.system.MemoryUtil
import org.lwjgl.util.tinyfd.TinyFileDialogs
import java.io.File

/** Picks `.skmat` files; injectable so the handler can be tested without native dialogs. */
interface MaterialFileDialogs {
    fun saveAs(suggested: File): String?

    fun open(startDir: File?): String?
}

class TinyMaterialFileDialogs(private val strings: StringManager) : MaterialFileDialogs {
    private val FILTER = "*.${MaterialAsset.EXTENSION}"

    override fun saveAs(suggested: File): String? = withFilter { f ->
        TinyFileDialogs.tinyfd_saveFileDialog(strings.getString("dialog.material.save_title"), suggested.path, f, strings.getString("dialog.material.filter"))
    }?.let { if (it.endsWith(".${MaterialAsset.EXTENSION}", ignoreCase = true)) it else "$it.${MaterialAsset.EXTENSION}" }

    override fun open(startDir: File?): String? = withFilter { f ->
        TinyFileDialogs.tinyfd_openFileDialog(strings.getString("dialog.material.load_title"), startDir?.path?.plus(File.separator), f, strings.getString("dialog.material.filter"), false)
    }

    private fun withFilter(block: (org.lwjgl.PointerBuffer) -> String?): String? {
        val filter = MemoryUtil.memUTF8(FILTER)
        val filters = MemoryUtil.memAllocPointer(1)
        filters.put(0, filter)
        return try { block(filters) } finally {
            MemoryUtil.memFree(filter)
            MemoryUtil.memFree(filters)
        }
    }
}

class MaterialActionHandler(
    private val eventSystem: EventSystem,
    private val session: EditorSession,
    private val logger: LoggerService,
    private val projectDir: () -> File?,
    private val resolveTexture: (String) -> Texture?,
    private val dialogs: MaterialFileDialogs,
    private val resolveModel: (String) -> `3dModel`? = { null },
) {
    init {
        eventSystem.subscribe<MaterialAction.Edit> { e ->
            MaterialOps.edit.runFromEditor(session, MaterialOps.Edit(material = e.material, before = e.before, after = e.after, targetName = e.targetName))
        }
        eventSystem.subscribe<MaterialAction.CreateOverride> { e -> assign(e.component, AssignMaterialCommand.Kind.OVERRIDE) }
        eventSystem.subscribe<MaterialAction.RemoveOverride> { e -> assign(e.component, AssignMaterialCommand.Kind.REMOVE_OVERRIDE) }
        eventSystem.subscribe<MaterialAction.Unlink> { e -> assign(e.component, AssignMaterialCommand.Kind.UNLINK) }
        eventSystem.subscribe<MaterialAction.SaveAs> { e -> saveAs(e.component) }
        eventSystem.subscribe<MaterialAction.Save> { e ->
            val path = e.component.materialPath ?: return@subscribe saveAs(e.component)
            write(e.component, File(path), link = false)
        }
        eventSystem.subscribe<MaterialAction.SetModel> { e ->
            val model = try {
                resolveModel(e.path)
            } catch (ex: Exception) {
                logger.logEditor("Failed to load model ${e.path}: ${ex.message}", LogLevel.ERROR)
                null
            } ?: return@subscribe
            MaterialOps.setModel.runFromEditor(session, MaterialOps.Model(component = e.component, model = model))
        }
        eventSystem.subscribe<MaterialAction.Load> { e -> load(e.component, e.path) }
    }

    private fun assign(component: RenderComponent, kind: AssignMaterialCommand.Kind, path: String? = null): OpResult =
        MaterialOps.assign.runFromEditor(session, MaterialOps.Assign(kind, path = path, component = component, resolveTexture = resolveTexture))

    private fun materialsDir(): File? = projectDir()?.let { File(ProjectLayout.assetsDir(it), "Materials") }

    private fun saveAs(component: RenderComponent) {
        component.material ?: return
        val baseName = component.materialPath?.let { File(it).nameWithoutExtension }
            ?: component.gameObject?.name?.replace(Regex("""[^\w.-]+"""), "_")?.trim('_')?.ifEmpty { null }
            ?: "Material"
        val suggested = File(materialsDir() ?: File("."), "$baseName.${MaterialAsset.EXTENSION}")
        val path = dialogs.saveAs(suggested) ?: return
        write(component, File(path), link = true)
    }

    private fun write(component: RenderComponent, file: File, link: Boolean): Boolean {
        component.material ?: return false
        return try {
            val result = MaterialOps.save.run(session, MaterialOps.Save(path = file.absolutePath, link = link, component = component, projectRoot = projectDir()))
            logger.logEditor("Material saved to ${file.path}")
            result is OpResult.Ok
        } catch (e: Exception) {
            logger.logEditor("Failed to save material to ${file.path}: ${e.message}", LogLevel.ERROR)
            eventSystem.publish(EditorError("error.save_material.title", "${file.absolutePath}: ${e.message ?: e.javaClass.simpleName}"))
            false
        }
    }

    private fun load(component: RenderComponent, picked: String? = null) {
        val start = component.materialPath?.let { File(it).parentFile } ?: materialsDir()?.takeIf { it.isDirectory } ?: projectDir()
        val path = picked ?: dialogs.open(start) ?: return
        // The picker re-picking the linked file changes nothing; Load... always re-reads it (refresh from disk)
        if (picked != null && component.material != null && component.materialPath?.let { File(it).absolutePath } == File(path).absolutePath) return
        val result = assign(component, AssignMaterialCommand.Kind.LOAD, File(path).absolutePath)
        if (result is OpResult.Failed) {
            logger.logEditor("Failed to load material: ${result.message}", LogLevel.ERROR)
            eventSystem.publish(EditorError("error.load_material.title", result.message))
        }
    }
}
