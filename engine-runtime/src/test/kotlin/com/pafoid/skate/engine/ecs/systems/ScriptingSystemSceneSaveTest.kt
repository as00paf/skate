package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.SceneWriter
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import io.mockk.mockk
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals

/** A saved scene's scripts are compiled ahead of Play, once per save. */
class ScriptingSystemSceneSaveTest {
    @TempDir
    lateinit var dir: File

    private val loaded = mutableListOf<String>()
    private val host = object : ScriptHost {
        override val language = ScriptLanguage.KOTLIN
        override val fileExtensions = setOf("kts")
        override fun load(source: ScriptSource): ScriptLoadResult {
            loaded += source.path
            return ScriptLoadResult.Failure(emptyList())
        }
    }
    private val posted = mutableListOf<() -> Unit>()
    private val events = EventSystem()
    private val manager = SceneManager(
        mockk(relaxed = true), events, Serializer(), mockk(relaxed = true), mockk(relaxed = true),
    ).apply { mainThreadPoster = { posted += it } }
    private val scripting = ScriptingSystem(
        eventSystem = events,
        sceneManager = manager,
        compileExecutor = Runnable::run,
        readBytes = { "source".toByteArray() },
        hosts = ScriptHostRegistry().apply { register(host) },
    )
    private val scene = Scene("Level")

    private fun openThenAddScript() {
        manager.openScene(scene)
        scene.addChild(GameObject("Mover").apply { addComponent(ScriptComponent("Mover.kts")) })
        assertEquals(emptyList(), loaded)
    }

    private fun save() {
        manager.saveScene(scene, dir.path)
        manager.flushSaves()
    }

    private fun runPosted() = posted.toList().also { posted.clear() }.forEach { it() }

    @Test
    fun ASave_CompilesAScriptAddedSinceTheSceneOpened_Once() {
        openThenAddScript()
        save()
        runPosted()
        assertEquals(listOf("Mover.kts"), loaded)
    }

    @Test
    fun AFailedSave_CompilesNothing() {
        openThenAddScript()
        manager.sceneWriter = SceneWriter { _, _ -> throw IOException("disk full") }
        save()
        runPosted()
        assertEquals(emptyList(), loaded)
    }

    @Test
    fun ASceneClosedBeforeItsSaveIsReported_CompilesNothing() {
        openThenAddScript()
        save()
        manager.closeAllScenes()
        runPosted()
        assertEquals(emptyList(), loaded)
    }

    @Test
    fun ADestroyedSystem_CompilesNothing() {
        openThenAddScript()
        scripting.destroy()
        save()
        runPosted()
        assertEquals(emptyList(), loaded)
    }
}
