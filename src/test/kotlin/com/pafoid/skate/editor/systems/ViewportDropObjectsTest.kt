package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.imgui.EditorToast
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.JobSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.ConcurrentHashMap

class ViewportDropObjectsTest {
    private val scene = Scene("Park")
    private val jobs = JobSystem()
    private val uploadThreads = ConcurrentHashMap.newKeySet<Thread>()
    private val assets = mockk<AssetsManager>(relaxed = true) {
        every { getTexture(any()) } answers {
            uploadThreads += Thread.currentThread()
            Texture(filePath = firstArg())
        }
        every { loadModel(any()) } answers {
            uploadThreads += Thread.currentThread()
            `3dModel`(firstArg())
        }
    }
    private val scenes = mockk<SceneManager>(relaxed = true) { every { currentScene } returns scene }
    private val engine = mockk<Engine>(relaxed = true) {
        every { sceneManager } returns scenes
        every { gameObjectManager } returns GameObjectManager().also { it.init(scene) }
        every { assetsManager } returns assets
        every { jobSystem } returns jobs
    }
    private val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
    private val session = EditorSession(engine, mockk(relaxed = true), undo)
    private val objects = SceneObjects(session, mockk(relaxed = true), { null })

    @AfterEach
    fun stopJobs() {
        jobs.destroy()
        EditorToast.show("")
    }

    @Test
    fun TextureDrop_OnTheGround_CreatesItsTextureOnTheMainThread() {
        objects.dropTexture("Assets/Textures/new.png", emptyList(), Vector3f(1f, 0f, 2f))
        val deadline = System.nanoTime() + WAIT_NANOS
        while (scene.children.isEmpty() && System.nanoTime() < deadline) {
            jobs.update()
            Thread.sleep(1)
        }

        val material = scene.children.single().requireComponent<RenderComponent>().material
        assertEquals("Assets/Textures/new.png", material?.baseColorTexture?.filePath)
        assertEquals(setOf(Thread.currentThread()), uploadThreads.toSet())
        undo.undo()
        assertEquals(0, scene.children.size)
    }

    @Test
    fun TextureOnSeveralObjects_IsOneUndoStep() {
        val boxes = listOf("A", "B").map { GameObject(it).addComponent(RenderComponent(`3dModel`("box.obj"))) }
        objects.dropTexture("Assets/Textures/new.png", boxes)
        fun shown() = boxes.map { it.requireComponent<RenderComponent>().material?.baseColorTexture?.filePath }

        assertEquals(List(2) { "Assets/Textures/new.png" }, shown())
        undo.undo()
        assertEquals(listOf(null, null), shown())
        assertEquals(0, undo.getUndoCount())
    }

    @Test
    fun SoundOnSeveralObjects_IsOneUndoStep_AndLeavesTheOneThatHasIt() {
        every { assets.paths } returns AssetPaths()
        val bare = GameObject("Bare")
        val other = GameObject("Other").addComponent(AudioComponent(soundFilePath = "old.wav"))
        val same = GameObject("Same").addComponent(AudioComponent(soundFilePath = "new.wav"))
        fun sounds() = listOf(bare, other, same).map { it.getComponent<AudioComponent>()?.soundFilePath }

        objects.dropSound("new.wav", listOf(bare, other, same))
        assertEquals(List(3) { "new.wav" }, sounds())
        undo.undo()
        assertEquals(listOf(null, "old.wav", "new.wav"), sounds())
        assertEquals(0, undo.getUndoCount())
    }

    @Test
    fun ModelDrop_OfAnUnreadableFile_SaysSo() {
        every { assets.getModel(any()) } returns `3dModel`("chair.glb")
        objects.dropModel("Assets/Models/chair.glb", null)
        assertFalse(EditorToast.isError)

        every { assets.getModel(any()) } returns null
        every { engine.stringManager.getString("viewport.drop.broken_model", "broken.glb") } returns "broken"
        objects.dropModel("Assets/Models/broken.glb", null)

        assertEquals("broken", EditorToast.current())
        assertTrue(EditorToast.isError)
    }

    private companion object {
        const val WAIT_NANOS = 10_000_000_000L
    }
}
