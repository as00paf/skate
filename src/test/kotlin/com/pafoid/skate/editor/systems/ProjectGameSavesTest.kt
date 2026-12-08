package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.save.GameSaves
import com.pafoid.skate.engine.assets.save.SaveGameStore
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.templates.NewProjectSettings
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * EDT-148: opening or creating a project points the engine's GameSaves at the project's save slots, so scripts'
 * `ctx.saves` (and the pause menu) can save; closing the project closes them.
 */
class ProjectGameSavesTest {
    // Not @TempDir: copied bundled assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir: File = kotlin.io.path.createTempDirectory("skate-saves").toFile()

    @AfterEach
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
        Physics3DFactory.defaultBackend = PhysicsBackend.BULLET
    }

    private val serializer = Serializer()
    private val sceneManager = SceneManager(mockk(relaxed = true), EventSystem(), serializer, mockk(relaxed = true), mockk(relaxed = true))
    private val opened = mutableListOf<String>()

    /** The engine's open/close/current GameSaves, with the save folder in the temp dir instead of the user's. */
    private var current: GameSaves? = null
    private val engine = mockk<Engine>(relaxed = true).also {
        every { it.eventSystem } returns EventSystem()
        every { it.sceneManager } returns sceneManager
        every { it.serializer } returns serializer
        every { it.openGameSaves(any(), any()) } answers {
            val name = firstArg<String>()
            opened += name
            val folder = File(dir, "saves/$name")
            current?.takeIf { s -> s.store.directory == folder } ?: GameSaves(SaveGameStore(folder)).also { s -> current = s }
        }
        every { it.closeGameSaves() } answers { current = null }
        every { it.gameSaves } answers { current }
    }

    /** One tick of a script that saves [slot] through `ctx.saves`, with the services the engine gives scripts. */
    private fun scriptSaves(slot: String): Boolean {
        var saved = false
        val script = object : Script {
            override fun onUpdate(ctx: ScriptContext, dt: Float) { saved = ctx.saves.save(slot) }
        }
        val host = object : ScriptHost {
            override val language = ScriptLanguage.LUA
            override val fileExtensions = setOf("fake")
            override fun load(source: ScriptSource): ScriptLoadResult = ScriptLoadResult.Success(object : ScriptFactory {
                override fun instantiate() = script
            })
        }
        val scene = sceneManager.currentScene!!
        val component = ScriptComponent("saver.fake").also { scene.addChild(GameObject("Saver").addComponent(Transform()).addComponent(it)) }
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(host) },
            services = ScriptServices(saves = { engine.gameSaves }),
            sceneRoot = { scene },
            onError = {},
            logSink = { _, _ -> },
            readSource = { "" },
        )
        runtime.update(listOf(component), 0.1f)
        return saved
    }

    @Test
    fun creatingAProject_OpensItsSaves_AndAScriptSavesASlot_ClosingClosesThem() {
        val projects = ProjectManager(engine)
        assertTrue(projects.createProject("Island", dir, NewProjectSettings(template = "empty")).isSuccess)

        assertEquals(listOf("Island"), opened)
        assertNotNull(engine.gameSaves)
        assertTrue(scriptSaves("slot-1"), "ctx.saves saves while the project is open")
        assertTrue(File(dir, "saves/Island/slot-1.sksave").isFile)

        projects.closeProject()
        assertNull(engine.gameSaves, "closed with the project")
        sceneManager.openScene(com.pafoid.skate.engine.ecs.Scene("Loose"))
        assertEquals(false, scriptSaves("slot-2"), "no project: saves fail quietly")
    }

    @Test
    fun openingAProjectFile_OpensItsSaves() {
        val projects = ProjectManager(engine)
        assertTrue(projects.createProject("Island", dir, NewProjectSettings(template = "empty")).isSuccess)
        val created = engine.gameSaves
        val file = File(projects.currentProject!!.projectPath)
        projects.closeProject()

        assertTrue(projects.openProjectFile(file))
        assertEquals(listOf("Island", "Island"), opened)
        assertTrue(scriptSaves("slot-1"))
        assertTrue(File(dir, "saves/Island/slot-1.sksave").isFile)
        assertTrue(created !== engine.gameSaves, "a fresh instance after the close")

        // Opening while open closes the project first: its saves close and the new open gives them again.
        assertTrue(projects.openProjectFile(file))
        assertEquals(listOf("Island", "Island", "Island"), opened)
        assertTrue(scriptSaves("slot-2"))
    }
}
