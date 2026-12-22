package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.operations.AssetOps
import com.pafoid.skate.editor.operations.EditorService
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.project.EngineAssetCopier
import com.pafoid.skate.editor.systems.BackgroundJobs
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

class EngineAssetFiles(
    val register: (File) -> Unit = {},
    val delete: (File) -> Unit = { AssetMeta.sidecarOf(it).delete(); it.delete() },
    val invalidate: () -> Unit = {},
)

@Suppress("SpreadOperator")
class EngineAssets(
    private val session: EditorSession,
    private val projectDir: () -> File?,
    private val files: EngineAssetFiles = EngineAssetFiles(),
    private val jobs: BackgroundJobs = BackgroundJobs.immediate,
    private val copier: EngineAssetCopier = EngineAssetCopier(),
) : EditorService {
    private val eventSystem get() = session.engine.eventSystem
    private val logger get() = session.engine.logger
    private val strings get() = session.engine.stringManager

    private val onOpened: (ProjectEvent.Opened) -> Unit = { checkUpdates() }

    override fun start() {
        eventSystem.subscribe(ProjectEvent.Opened::class, onOpened)
        active = this
    }

    override fun close() {
        if (active === this) active = null
        eventSystem.unsubscribe(ProjectEvent.Opened::class, onOpened)
    }

    private fun hooks(dir: File) = AssetOps.EngineCopyHooks(dir, copier, files.register, files.delete, ::changed)

    private fun changed() {
        files.invalidate()
        eventSystem.publish(FileSystemEvent.FileSystemChangedEvent(null))
    }

    fun copyIntoProject(reference: String): File? {
        val name = reference.substringAfterLast('/')
        val dir = projectDir() ?: return fail("msg.engine_asset.no_project", name)
        val result = session.run(AssetOps.copyEngineAsset, AssetOps.CopyEngineAsset(reference, hooks(dir)))
        val file = (result as? OpResult.Ok)?.data?.jsonObject?.getValue("absolutePath")?.jsonPrimitive?.content
            ?.let(::File)
        if (file == null) {
            fail("msg.engine_asset.copy_failed", name, (result as? OpResult.Failed)?.message.orEmpty())
        } else {
            log("msg.engine_asset.copied", name, file.relativeTo(dir).invariantSeparatorsPath)
        }
        return file
    }

    fun replace(files: List<File>): List<File> {
        val dir = files.firstOrNull()?.let { projectDir() ?: it.parentFile }
        val result = dir?.let {
            session.run(AssetOps.replaceWithEngine, AssetOps.ReplaceWithEngine(emptyList(), files, hooks(it)))
        }
        val replaced = (result as? OpResult.Ok)?.data?.jsonObject?.getValue("replaced")?.jsonArray
            ?.map { it.jsonPrimitive.content }?.toSet()
        if (dir == null || replaced == null) {
            if (files.isNotEmpty()) fail("msg.engine_asset.replace_failed", files.joinToString { it.name })
            return emptyList()
        }
        val done = files.filter { it.relativeTo(dir).invariantSeparatorsPath in replaced }
        if (done.size == 1) {
            log("msg.engine_asset.replaced", done.single().name)
        } else {
            log("msg.engine_asset.updated", done.size)
        }
        return done
    }

    fun checkUpdates() {
        val dir = projectDir() ?: return
        jobs.io {
            val updatable = runCatching { updatable(copier, dir) }.getOrDefault(emptyList())
            jobs.main {
                if (updatable.isNotEmpty()) log("msg.engine_asset.updates_available", updatable.size)
            }
        }
    }

    private fun log(key: String, vararg args: Any) = logger.logEditor(strings.getString(key, *args))

    private fun fail(key: String, vararg args: Any): File? {
        logger.logEditor(strings.getString(key, *args), LogLevel.ERROR)
        return null
    }

    companion object {
        @Volatile
        var active: EngineAssets? = null

        fun updatable(copier: EngineAssetCopier, projectDir: File): List<File> =
            copier.copyStatuses(projectDir)
                .filter { it.state == EngineAssetCopier.CopyState.UPDATE_AVAILABLE }
                .filter { it.reference !in EngineDefaults.Shaders.BASIC }
                .map { it.file }
    }
}
