package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.commands.project.CopyEngineAssetCommand
import com.pafoid.skate.editor.commands.project.ReplaceWithEngineVersionCommand
import com.pafoid.skate.editor.events.EngineAssetAction
import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.project.EngineAssetCopier
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.core.StringManager
import java.io.File

/**
 * Engine defaults in the Asset Browser (EDT-93, AST-26 §4.5, §8): Copy into Project and Replace with Engine Version as
 * undoable commands, and, when a project opens, one Console line when unchanged copies have newer engine versions
 * (the Asset Browser's banner offers Update). After every change the `engine:` resolution is refreshed ([invalidate])
 * and the Asset Browser rescans.
 */
class EngineAssetActionHandler(
    private val eventSystem: EventSystem,
    private val undoRedoManager: UndoRedoManager,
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

    private fun changed() {
        invalidate()
        eventSystem.publish(FileSystemEvent.FileSystemChangedEvent(null))
    }

    /** Copies [reference] into the project; the copy, or null (the Console says why). */
    fun copyIntoProject(reference: String): File? {
        val name = reference.substringAfterLast('/')
        val dir = projectDir() ?: return fail("msg.engine_asset.no_project", name)
        val command = CopyEngineAssetCommand(reference, { copier.copy(dir, reference) }, register, delete, ::changed)
        undoRedoManager.executeCommand(command)
        val file = command.file
        if (!command.wasSuccessful() || file == null) return fail("msg.engine_asset.copy_failed", name, command.getFailureReason().orEmpty())
        logger.logEditor(strings.getString("msg.engine_asset.copied", name, file.relativeTo(dir).invariantSeparatorsPath))
        return file
    }

    /** Replaces [files] (project copies) with the engine's versions, in one undo step; the files replaced. */
    fun replace(files: List<File>): List<File> {
        if (files.isEmpty()) return emptyList()
        val command = ReplaceWithEngineVersionCommand(files, copier::replaceWithEngine, ::changed)
        undoRedoManager.executeCommand(command)
        if (!command.wasSuccessful()) {
            fail("msg.engine_asset.replace_failed", files.joinToString { it.name })
            return emptyList()
        }
        val done = command.replaced
        logger.logEditor(
            if (done.size == 1) strings.getString("msg.engine_asset.replaced", done.single().name)
            else strings.getString("msg.engine_asset.updated", done.size),
        )
        return done
    }

    /**
     * On project open (AST-26 §4.5): unchanged copies whose engine file changed, as one Console line. Shader copies
     * are left out: unchanged ones follow the engine by themselves (§5.2).
     */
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
        /** The unchanged project copies with a newer engine version, shaders left out. */
        fun updatable(copier: EngineAssetCopier, projectDir: File): List<File> =
            copier.copyStatuses(projectDir)
                .filter { it.state == EngineAssetCopier.CopyState.UPDATE_AVAILABLE && it.reference !in EngineDefaults.Shaders.BASIC }
                .map { it.file }
    }
}
