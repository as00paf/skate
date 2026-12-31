package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.DropsRedo
import com.pafoid.skate.editor.operations.OpKind
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.project.Project
import java.io.File

class DeleteSceneCommand(
    private val scene: Scene,
    private val projectManager: ProjectManager,
    private val sceneManager: SceneManager,
    private val logger: LoggerService
) : Command, DropsRedo {
    override val opKind: OpKind get() = OpKind.FILE

    private class Deleted(val file: File, val content: ByteArray, val meta: ByteArray?) {
        var listedBefore: ProjectSceneList.State? = null
        var listedAfter: ProjectSceneList.State? = null
    }

    private var deleted: Deleted? = null

    override fun execute() {
        projectManager.currentProject?.let {
            if (scene.prefabSource != null) {
                sceneManager.closeScene(scene)
                return@let
            }
            val file = scene.sourceFile
            sceneManager.flushSaves()
            val read = file?.takeIf { it.isFile }?.let { Deleted(it, it.readBytes(), bytesOf(AssetMeta.sidecarOf(it))) }
            sceneManager.deleteScene(scene)
            if (file == null) return@let
            projectManager.changeSceneList {
                read?.listedBefore = ProjectSceneList.State.of(it)
                ProjectSceneList.remove(it, file)
                read?.listedAfter = ProjectSceneList.State.of(it)
            }
            if (!file.exists()) AssetMeta.sidecarOf(file).delete()
            deleted = read
        }

        logger.logEditor("Deleted scene: ${scene.name}")
    }

    override fun undo() {
        val restored = deleted ?: return
        val file = restored.file
        if (file.exists()) {
            logger.logEditor("Failed to restore: ${file.name}: a new file has its name")
            return
        }
        file.parentFile.mkdirs()
        restored.meta?.let { AssetMeta.sidecarOf(file).writeBytes(it) }
        file.writeBytes(restored.content)
        projectManager.assetRegistry()?.register(file)
        projectManager.changeSceneList { relist(it, restored) }
        deleted = null
        logger.logEditor("Restored: ${file.name}")
    }

    private fun relist(project: Project, restored: Deleted) {
        val before = restored.listedBefore ?: return
        val after = restored.listedAfter ?: return
        before.withChanges(after, ProjectSceneList.State.of(project)).restore(project)
    }

    private fun bytesOf(file: File): ByteArray? = file.takeIf { it.isFile }?.readBytes()

    override fun getTargetName(): String? = scene.name
}
