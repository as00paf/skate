package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.AssignMaterialCommand
import com.pafoid.skate.editor.commands.objects.MaterialState
import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.operations.EditorService
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.MaterialOps
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.render.material.MaterialAsset
import org.lwjgl.PointerBuffer
import org.lwjgl.system.MemoryUtil
import org.lwjgl.util.tinyfd.TinyFileDialogs
import java.io.File

interface MaterialFileDialogs {
    fun saveAs(suggested: File): String?

    fun open(startDir: File?): String?
}

class TinyMaterialFileDialogs(private val strings: StringManager) : MaterialFileDialogs {
    private val filter = "*.${MaterialAsset.EXTENSION}"

    private val extension = ".${MaterialAsset.EXTENSION}"

    override fun saveAs(suggested: File): String? = withFilter { f ->
        val title = strings.getString("dialog.material.save_title")
        TinyFileDialogs.tinyfd_saveFileDialog(title, suggested.path, f, strings.getString("dialog.material.filter"))
    }?.let { if (it.endsWith(extension, ignoreCase = true)) it else "$it$extension" }

    override fun open(startDir: File?): String? = withFilter { f ->
        val title = strings.getString("dialog.material.load_title")
        val start = startDir?.path?.plus(File.separator)
        TinyFileDialogs.tinyfd_openFileDialog(title, start, f, strings.getString("dialog.material.filter"), false)
    }

    private fun withFilter(block: (PointerBuffer) -> String?): String? {
        val pattern = MemoryUtil.memUTF8(filter)
        val filters = MemoryUtil.memAllocPointer(1)
        filters.put(0, pattern)
        return try { block(filters) } finally {
            MemoryUtil.memFree(pattern)
            MemoryUtil.memFree(filters)
        }
    }
}

class MaterialFiles(
    private val session: EditorSession,
    private val projectDir: () -> File?,
    private val resolveTexture: (String) -> Texture?,
    private val dialogs: MaterialFileDialogs,
    private val resolveModel: (String) -> `3dModel`? = { null },
) : EditorService {
    private val logger get() = session.engine.logger

    override fun start() {
        active = this
    }

    override fun close() {
        if (active === this) active = null
    }

    fun edit(material: Material, before: MaterialState, after: MaterialState, targetName: String?): OpResult {
        val args = MaterialOps.Edit(material = material, before = before, after = after, targetName = targetName)
        return session.run(MaterialOps.edit, args)
    }

    fun assign(component: RenderComponent, kind: AssignMaterialCommand.Kind, path: String? = null): OpResult {
        val args = MaterialOps.Assign(kind, path = path, component = component, resolveTexture = resolveTexture)
        return session.run(MaterialOps.assign, args)
    }

    fun clearModel(component: RenderComponent): OpResult =
        session.run(MaterialOps.setModel, MaterialOps.Model(component = component, clear = true))

    @Suppress("TooGenericExceptionCaught")
    fun setModel(component: RenderComponent, path: String): OpResult? {
        val model = try {
            resolveModel(path)
        } catch (ex: Exception) {
            logger.logEditor("Failed to load model $path: ${ex.message}", LogLevel.ERROR)
            null
        } ?: return null
        return session.run(MaterialOps.setModel, MaterialOps.Model(component = component, model = model))
    }

    fun save(component: RenderComponent): Boolean {
        val path = component.materialPath ?: return saveAs(component)
        return write(component, File(path), link = false)
    }

    fun saveAs(component: RenderComponent): Boolean {
        component.material ?: return false
        val baseName = component.materialPath?.let { File(it).nameWithoutExtension }
            ?: component.gameObject?.name?.replace(Regex("""[^\w.-]+"""), "_")?.trim('_')?.ifEmpty { null }
            ?: "Material"
        val suggested = File(materialsDir ?: File("."), "$baseName.${MaterialAsset.EXTENSION}")
        return dialogs.saveAs(suggested)?.let { write(component, File(it), link = true) } ?: false
    }

    fun load(component: RenderComponent, picked: String? = null) {
        val start = component.materialPath?.let { File(it).parentFile }
            ?: materialsDir?.takeIf { it.isDirectory }
            ?: projectDir()
        val path = picked ?: dialogs.open(start) ?: return
        val linked = component.materialPath?.let { File(it).absolutePath }
        if (picked != null && component.material != null && linked == File(path).absolutePath) return
        val result = assign(component, AssignMaterialCommand.Kind.LOAD, File(path).absolutePath)
        if (result is OpResult.Failed) {
            logger.logEditor("Failed to load material: ${result.message}", LogLevel.ERROR)
            session.engine.eventSystem.publish(EditorError("error.load_material.title", result.message))
        }
    }

    private val materialsDir: File? get() = projectDir()?.let { File(ProjectLayout.assetsDir(it), "Materials") }

    @Suppress("TooGenericExceptionCaught")
    private fun write(component: RenderComponent, file: File, link: Boolean): Boolean {
        component.material ?: return false
        return try {
            val args = MaterialOps.Save(path = file.absolutePath, link = link, component = component)
            val result = session.run(MaterialOps.save, args)
            if (result is OpResult.Ok) logger.logEditor("Material saved to ${file.path}")
            result is OpResult.Ok
        } catch (e: Exception) {
            logger.logEditor("Failed to save material to ${file.path}: ${e.message}", LogLevel.ERROR)
            val message = "${file.absolutePath}: ${e.message ?: e.javaClass.simpleName}"
            session.engine.eventSystem.publish(EditorError("error.save_material.title", message))
            false
        }
    }

    companion object {
        @Volatile
        var active: MaterialFiles? = null
    }
}
