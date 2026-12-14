package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.findProjectFile
import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.GameComponents
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.game.player.SkateComboComponent
import com.pafoid.skate.game.player.SkateStateComponent
import com.pafoid.skate.game.player.SkateTrickInputComponent
import com.pafoid.skate.game.skateboard.PreferredStance
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.SkateGameTemplate
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.TestInstance
import java.io.File
import java.nio.file.Files
import kotlin.reflect.KClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * A CLI process starts with no game registered, unlike this JVM once a sample is generated: each test unregisters the
 * game's components first, so the CLI's own loader has to register them before it reads a scene.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class GameComponentsCliTest {

    private val root: File = Files.createTempDirectory("skate-game-components").toFile()

    @AfterAll
    fun cleanup() {
        runCatching { root.deleteRecursively() }
    }

    @Test
    fun Load_GameComponent_RoundTripsThroughTheCliLoader() {
        val projectFile = TestProjects.create("RoundTrip", File(root, "round-trip").also(File::mkdirs),
            NewProjectSettings(EmptyTemplate.ID))
        val sceneFile = projectFile.parentFile.walkTopDown().first { it.name == "${EmptyTemplate.SCENE_NAME}.scene" }
        val serializer = Serializer(AssetPaths().apply { projectRoot = projectFile.parentFile })
        val scene = serializer.decodeFile<Scene>(FileKind.SCENE, sceneFile.readText())
        scene.addChild(GameObject("Rider").addComponent(SkateStateComponent(preferredStance = PreferredStance.GOOFY)))
        sceneFile.writeText(serializer.encodeFile(FileKind.SCENE, scene))

        forgetGameComponents()
        withSession(projectFile) { session ->
            val rider = session.entity(session.scene(EmptyTemplate.SCENE_NAME), "Rider")
            val skate = assertNotNull(rider.getComponent<SkateStateComponent>(), "the game component was not loaded")
            assertEquals(PreferredStance.GOOFY, skate.preferredStance)
        }
    }

    @Test
    fun Pack_ShowcaseSample_LoadsItsSkaterComponents() {
        val projectFile = TestProjects.sample("feature-showcase", File(root, "showcase").also(File::mkdirs))
        forgetGameComponents()
        assertPacks(projectFile)
        withSession(projectFile) { session ->
            assertTrue(session.scenes.any { scene -> scene.anyDescendant { it.getComponent<SkateStateComponent>() != null } },
                "the showcase's skater lost its SkateStateComponent")
        }
    }

    @Test
    fun Pack_SkateGameMainScene_HasNoMissingSerializer() {
        val projectFile = TestProjects.create("Skate", File(root, "skate").also(File::mkdirs),
            NewProjectSettings(SkateGameTemplate.ID))
        forgetGameComponents()
        assertPacks(projectFile)
    }

    private fun assertPacks(projectFile: File) {
        val bin = File(TestProjects.call(CliCommand.Pack(findProjectFile(projectFile).path)).getValue("pack").jsonPrimitive.content)
        assertTrue(bin.isFile, "no pack at $bin")
        assertTrue(GameComponents.isRegistered(SkateStateComponent::class), "the CLI did not register the game's components")
    }

    private fun GameObject.anyDescendant(test: (GameObject) -> Boolean): Boolean =
        test(this) || children.any { it.anyDescendant(test) }

    private fun withSession(projectFile: File, block: (EditorSession) -> Unit) {
        val session = headlessEditorSession(projectFile) { _, _ -> }
        try { block(session) } finally { session.close() }
    }

    /** `GameComponents.unregister` is internal to the runtime module (public on the JVM, under a mangled name). */
    private fun forgetGameComponents() {
        val unregister = GameComponents::class.java.methods.first {
            it.name.startsWith("unregister") && it.parameterTypes.contentEquals(arrayOf(KClass::class.java))
        }
        listOf<KClass<out Component>>(SkateStateComponent::class, SkateComboComponent::class, SkateTrickInputComponent::class)
            .forEach { unregister.invoke(GameComponents, it) }
        check(!GameComponents.isRegistered(SkateStateComponent::class))
    }
}
