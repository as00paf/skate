package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.MainThread
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.NativeScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.removeComponent
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class SceneManagerPrepareTest {
    @TempDir
    lateinit var project: File

    private val paths by lazy { AssetPaths().apply { projectRoot = project } }
    private val serializer by lazy { Serializer(paths) }
    private fun manager() = SceneManager(mockk(relaxed = true), EventSystem(), serializer, mockk(relaxed = true), mockk(relaxed = true))

    @AfterEach
    fun unbind() {
        MainThread.strict = false
        MainThread.unbind()
    }

    private fun sceneText(): String {
        val service = PrefabService(serializer)
        val file = File(project, "Assets/Prefabs/Crate.prefab")
        fun crate(lid: Float) = GameObject("Crate").addComponent(Transform()).also {
            it.addChild(GameObject("Lid").addComponent(Transform(scale = Vector3f(lid))))
        }
        val old = service.createAsset("crate", crate(1f))
        val instance = service.instantiate(old)
        PrefabStore(serializer).save(service.createAsset("crate", crate(0.5f)), file)
        val scene = Scene("Level").also { s ->
            s.addComponent(EnvironmentComponent())
            s.addChild(GameObject("Parent").addComponent(Transform()).also { it.addChild(GameObject("Child").addComponent(Transform())) })
            s.addChild(instance)
        }
        return serializer.encodeFile(FileKind.SCENE, scene)
    }

    private fun decode(text: String): Scene = serializer.decodeFile<Scene>(FileKind.SCENE, text)

    private fun Scene.lid() = children.single { it.name == "Crate" }.children.single()

    @Test
    fun BuildOnAWorkerThread_MutatesItsOwnSceneUntilItOpens() {
        MainThread.bind()
        MainThread.strict = true
        var scene: Scene? = null
        var failure: Throwable? = null
        Thread({
            runCatching {
                scene = Scene("Built").also {
                    it.addComponent(EnvironmentComponent())
                    it.addChild(GameObject("Child"))
                }
            }.onFailure { failure = it }
        }, "scene-builder-test").apply { start(); join() }
        assertEquals(null, failure)

        manager().openScenes(listOf(scene.orFail()))
        var openFailure: Throwable? = null
        Thread(
            { runCatching { scene.orFail().addChild(GameObject("Late")) }.onFailure { openFailure = it } },
            "late-worker",
        )
            .apply { start(); join() }
        assertTrue(openFailure is IllegalStateException, "an open scene refuses a worker's mutation")
    }

    @Test
    fun PrepareOnALoaderThread_ThenOpen_GivesTheSameSceneAsOpeningDirectly() {
        val text = sceneText()
        val direct = decode(text)
        manager().openScenes(listOf(direct))

        MainThread.bind()
        MainThread.strict = true // any scene mutation off the main thread throws
        val loaded = decode(text)
        val initThreads = mutableListOf<String>()
        loaded.children.single { it.name == "Parent" }.children.single().addComponent(
            NativeScriptComponent().apply { onInit = { _, _ -> initThreads += Thread.currentThread().name } },
        )
        initThreads.clear() // addComponent ran it once on this thread
        val loaderThread = "scene-loader-test"
        val manager = manager()
        var failure: Throwable? = null
        Thread({ runCatching { manager.prepareScene(loaded, paths) }.onFailure { failure = it } }, loaderThread)
            .apply { start(); join() }

        assertEquals(null, failure)
        assertTrue(loaded.isPrepared)
        assertEquals(listOf(loaderThread), initThreads, "components are set up on the loader thread")
        manager.openScenes(listOf(loaded))
        assertEquals(listOf(loaderThread), initThreads, "opening does not set them up again")

        loaded.children.single { it.name == "Parent" }.children.single().removeComponent<NativeScriptComponent>()
        assertEquals(serializer.encodeFile(FileKind.SCENE, direct), serializer.encodeFile(FileKind.SCENE, loaded))
        assertEquals(
            Vector3f(0.5f), loaded.lid().requireComponent<Transform>().scale, "the instance follows its edited prefab",
        )
        assertEquals(direct.isDirty, loaded.isDirty)
        assertTrue(loaded.isDirty)
        fun inited(node: GameObject) {
            node.components.forEach { assertSame(node, it.gameObject, "${node.name}.${it.name}"); assertNotEquals(-1, it.uId) }
            node.children.forEach { assertSame(node, it.parent); inited(it) }
        }
        inited(loaded)
        assertSame(manager.currentScene, loaded)
    }

    @Test
    fun AfterPreparing_TheSceneIsGuardedAgain() {
        val scene = decode(sceneText())
        manager().prepareScene(scene, paths)
        MainThread.bind()
        MainThread.strict = true

        var failure: Throwable? = null
        Thread { runCatching { scene.addChild(GameObject("Late")) }.onFailure { failure = it } }.apply { start(); join() }

        assertTrue(failure is IllegalStateException, "mutating a prepared scene off the main thread is still refused")
        assertFalse(scene.isPreparing)
    }

    @Test
    fun OpenScene_WithoutPrepare_StillPreparesIt() {
        val scene = decode(sceneText())

        manager().openScene(scene)

        assertTrue(scene.isPrepared)
        assertEquals(Vector3f(0.5f), scene.lid().requireComponent<Transform>().scale)
    }

    @Test
    fun IdCounters_AreSafeAcrossThreads() {
        val ids = java.util.Collections.synchronizedSet(HashSet<Int>())
        val threads = (1..4).map { Thread { repeat(2000) { ids += GameObject("G").uId } } }
        threads.forEach(Thread::start)
        threads.forEach(Thread::join)
        assertEquals(8000, ids.size)
    }
}
