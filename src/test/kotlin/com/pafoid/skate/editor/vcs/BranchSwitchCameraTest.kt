package com.pafoid.skate.editor.vcs

import com.pafoid.skate.editor.gizmos.EditorCameraMemory
import com.pafoid.skate.editor.gizmos.sceneCamerasFile
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class BranchSwitchCameraTest {
    @TempDir
    lateinit var dir: File

    private val author = VcsAuthor("Tester", "tester@example.com")
    private val vcs by lazy { JGitVcsService(dir) }
    private val camera = CameraComponent()
    private val transform = Transform()
    private val memory = EditorCameraMemory({ camera }, { transform }, { dir })
    private val scene get() = File(dir, "Scenes/MainScene.scene").apply { parentFile.mkdirs() }

    private fun openProject() {
        memory.reset()
        memory.switchTo("MainScene")
        transform.translation.x += 1f
        memory.flush()
    }

    private fun switchBackAndForth() {
        openProject()
        scene.writeText("cube")
        vcs.commit("cube", listOf("Scenes/MainScene.scene"), author)
        vcs.createBranch("feature")
        listOf("main", "feature", "main").forEach {
            vcs.checkout(it)
            openProject()
            assertEquals(emptyList<FileChange>(), vcs.status())
        }
        assertEquals(MergeOutcome.UP_TO_DATE, vcs.merge("feature", author))
        assertTrue(sceneCamerasFile(dir).isFile)
    }

    @Test
    fun NewProject_SwitchesBranchesAfterTheCameraMoved() {
        openProject()
        scene.writeText("{}")
        vcs.init(author, "first")
        switchBackAndForth()
    }

    @Test
    fun ProjectThatTracksTheOldCameraFile_SwitchesBranchesAfterTheCameraMoved() {
        scene.writeText("{}")
        File(dir, ".editor/scene-cameras.json").apply { parentFile.mkdirs() }.writeText("{\"scenes\":{}}")
        File(dir, ".gitignore").writeText("${GitIgnoreTemplate.BEGIN}\nBuilds/\n${GitIgnoreTemplate.END}\n")
        vcs.init(author, "first")
        assertTrue(".editor/scene-cameras.json" in vcs.log(1).single().files)
        switchBackAndForth()
    }
}
