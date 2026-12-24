package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class EditorCameraMemoryTest {

    @TempDir
    lateinit var projectDir: File

    private val camera = CameraComponent()
    private val transform = Transform(Vector3f(0f, 5f, 20f))
    private var dir: File? = null

    private fun memory() = EditorCameraMemory({ camera }, { transform }, { dir })

    private fun moveCamera(x: Float, yaw: Float, ortho: Boolean) {
        transform.translation.set(x, 2f, 3f)
        transform.rotation.set(-10f, yaw, 0f)
        camera.isOrthographic = ortho
    }

    @Test
    fun SwitchingScenes_RestoresEachScenesCamera() {
        dir = projectDir
        val memory = memory()
        memory.switchTo("Level1")
        moveCamera(10f, 45f, ortho = false)
        memory.switchTo("Level2")
        moveCamera(-7f, 90f, ortho = true)

        memory.switchTo("Level1")
        assertEquals(Vector3f(10f, 2f, 3f), transform.translation)
        assertEquals(Vector3f(-10f, 45f, 0f), transform.rotation)
        assertFalse(camera.isOrthographic)

        memory.switchTo("Level2")
        assertEquals(Vector3f(-7f, 2f, 3f), transform.translation)
        assertEquals(90f, transform.rotation.y)
        assertTrue(camera.isOrthographic)
    }

    @Test
    fun SameScene_AgainKeepsTheLiveCamera() {
        dir = projectDir
        val memory = memory()
        memory.switchTo("Level1")
        moveCamera(4f, 30f, ortho = false)
        memory.switchTo("Level1")
        assertEquals(4f, transform.translation.x)
    }

    @Test
    fun EditorRestart_RestoresTheCamera_SavedOnShutdownOrClose() {
        dir = projectDir
        val first = memory()
        first.switchTo("Level1")
        moveCamera(12f, 60f, ortho = true)
        first.flush()
        first.switchTo("Level2")
        moveCamera(3f, 15f, ortho = false)
        first.onClosing("Level2")

        moveCamera(0f, 0f, ortho = false)
        val restarted = memory()
        restarted.switchTo("Level1")
        assertEquals(Vector3f(12f, 2f, 3f), transform.translation)
        assertEquals(60f, transform.rotation.y)
        assertTrue(camera.isOrthographic)
        restarted.switchTo("Level2")
        assertEquals(3f, transform.translation.x)
    }

    @Test
    fun WithoutProject_KeepsTheCamera_AndWritesNothing() {
        val memory = memory()
        moveCamera(5f, 0f, ortho = false)
        memory.switchTo("Level1")
        memory.flush()
        assertEquals(5f, transform.translation.x)
        assertFalse(File(projectDir, EditorCameraMemory.DIR).exists())
    }

    @Test
    fun AnotherProject_DoesNotGetThePreviousProjectsCameras() {
        dir = projectDir
        val memory = memory()
        memory.switchTo("Level1")
        moveCamera(9f, 0f, ortho = false)
        memory.onClosing("Level1")
        memory.reset()

        dir = File(projectDir, "other").also { it.mkdirs() }
        memory.switchTo("Level1")
        assertNull(memory.stateOf("Level1"))
        dir = projectDir
        assertEquals(9f, memory.stateOf("Level1").orFail().position[0])
    }

    @Test
    fun CameraFile_IsEditorOnly_AndNeverExported() {
        dir = projectDir
        memory().apply { switchTo("Level1"); flush() }
        val saved = File(File(projectDir, EditorCameraMemory.DIR), EditorCameraMemory.FILE_NAME)
        assertTrue(saved.isFile)

        val scene = File(projectDir, "Scenes/Level1.scene").apply { parentFile.mkdirs(); writeText("{}") }
        val project = Project(
            name = "P", projectPath = File(projectDir, "P.skateproject").path,
            defaultScene = scene.path, scenesPath = listOf(scene.path),
        )
        val packed = AssetsPacker(LoggerService()).selectFiles(project, onlyReferenced = false)
        assertTrue(packed.any { it.name == "Level1.scene" }, "the scene itself is packed: $packed")
        assertFalse(packed.any { it.canonicalFile == saved.canonicalFile }, "editor cameras must not ship: $packed")
    }

    @Test
    fun Restore_FramesOnlyASceneWithoutASavedCamera() {
        dir = projectDir
        val memory = memory()
        memory.switchTo("Level1")
        moveCamera(10f, 45f, ortho = false)
        memory.switchTo("Level2")
        var framed = 0

        memory.restore("Level1") { framed++ }
        assertEquals(0, framed)
        assertEquals(10f, transform.translation.x)

        memory.restore("Unseen") { framed++ }
        assertEquals(1, framed)
    }

    @Test
    fun FarPlane_IsRemembered_AndOldFilesKeepTheSceneCameras() {
        dir = projectDir
        val memory = memory()
        memory.switchTo("Big")
        camera.farPlane = 1500f
        memory.flush()
        camera.farPlane = 1000f

        EditorCameraMemory({ camera }, { transform }, { dir }).restore("Big")
        assertEquals(1500f, camera.farPlane)

        File(File(projectDir, EditorCameraMemory.DIR), EditorCameraMemory.FILE_NAME).writeText(
            """{"scenes":{"Old":{"position":[1,2,3],"rotation":[0,0,0],"orthographic":false,"zoom":1,"fov":45}}}""",
        )
        EditorCameraMemory({ camera }, { transform }, { dir }).restore("Old")
        assertEquals(Vector3f(1f, 2f, 3f), transform.translation)
        assertEquals(1500f, camera.farPlane)
    }

    @Test
    fun SwitchTo_FramesASceneSeenForTheFirstTime_ButNotOnReturn() {
        dir = projectDir
        val memory = memory()
        val framed = ArrayList<String>()
        memory.switchTo("Level1") { framed += "Level1" }
        moveCamera(10f, 45f, ortho = false)
        memory.switchTo("Level2") { framed += "Level2" }
        memory.switchTo("Level1") { framed += "Level1 again" }
        memory.switchTo("Level1") { framed += "same scene" }

        assertEquals(listOf("Level1", "Level2"), framed)
        assertEquals(10f, transform.translation.x)
    }
}
