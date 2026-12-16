package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.EngineAssetAction
import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.operations.AssetOps
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.runInEditor
import com.pafoid.skate.editor.project.EngineAssetCopier
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.core.StringManager
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/**
 * Engine defaults in the Asset Browser: Copy into Project and Replace with Engine Version as undoable commands, and,
 * when a project opens, one Console line when unchanged copies have newer engine versions (the Asset Browser's banner
 * offers Update).
 */
class EngineAssetActionHandler(
    private val eventSystem: EventSystem,
    private val session: EditorSession,
    private val logger: LoggerService,
    private val strings: StringManager,
    private val projectDir: () -> File?,
    private val copier: EngineAssetCopier = EngineAssetCopier(),
    private val register: (File) -> Unit = {},
    private val delete: (File) -> Unit = { AssetMeta.sidecarOf(it).delete(); it.delete() },
    /** Drops the cached `engine:` overrides, so references follow a new or removed copy. */
    private val invalidate: () -> Unit = {},
    private val io: (() -> Unit) -> Unit = { it() },
    private val main: (() -> Unit) -> Unit = { it() },
) {
    init {
        eventSystem.subscribe<EngineAssetAction.CopyIntoProject> { e -> copyIntoProject(e.reference) }
        eventSystem.subscribe<EngineAssetAction.ReplaceWithEngine> { e -> replace(e.files) }
        eventSystem.subscribe<ProjectEvent.Opened> { checkUpdates() }
    }

    private fun hooks(dir: File) = AssetOps.EngineCopyHooks(dir, copier, register, delete, ::changed)

    private fun changed() {
        invalidate()
        eventSystem.publish(FileSystemEvent.FileSystemChangedEvent(null))
    }

    fun copyIntoProject(reference: String): File? {
        val name = reference.substringAfterLast('/')
        val dir = projectDir() ?: return fail("msg.engine_asset.no_project", name)
        val result = AssetOps.copyEngineAsset.runInEditor(session, AssetOps.CopyEngineAsset(reference, hooks(dir)))
        if (result is OpResult.Failed) return fail("msg.engine_asset.copy_failed", name, result.message)
        val file = File((result as OpResult.Ok).data.jsonObject.getValue("absolutePath").jsonPrimitive.content)
        logger.logEditor(strings.getString("msg.engine_asset.copied", name, file.relativeTo(dir).invariantSeparatorsPath))
        return file
    }

    fun replace(files: List<File>): List<File> {
        if (files.isEmpty()) return emptyList()
        val dir = projectDir() ?: files.first().parentFile
        val result = AssetOps.replaceWithEngine.runInEditor(session, AssetOps.ReplaceWithEngine(emptyList(), files, hooks(dir)))
        if (result !is OpResult.Ok) {
            fail("msg.engine_asset.replace_failed", files.joinToString { it.name })
            return emptyList()
        }
        val replaced = result.data.jsonObject.getValue("replaced").jsonArray.map { it.jsonPrimitive.content }.toSet()
        val done = files.filter { it.relativeTo(dir).invariantSeparatorsPath in replaced }
        logger.logEditor(
            if (done.size == 1) strings.getString("msg.engine_asset.replaced", done.single().name)
            else strings.getString("msg.engine_asset.updated", done.size),
        )
        return done
    }

    fun checkUpdates() {
        val dir = projectDir() ?: return
        io {
            val updatable = runCatching { updatable(copier, dir) }.getOrDefault(emptyList())
            main {
                if (updatable.isNotEmpty()) logger.logEditor(strings.getString("msg.engine_asset.updates_available", updatable.size))
            }
        }
    }

    private fun fail(key: String, vararg args: Any): File? {
        logger.logEditor(strings.getString(key, *args), LogLevel.ERROR)
        return null
    }

    companion object {
        fun updatable(copier: EngineAssetCopier, projectDir: File): List<File> =
            copier.copyStatuses(projectDir)
                .filter { it.state == EngineAssetCopier.CopyState.UPDATE_AVAILABLE && it.reference !in EngineDefaults.Shaders.BASIC }
                .map { it.file }
    }
}
