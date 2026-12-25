package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class ImpossibleBodyProjectTest {
    private val dir = createTempDirectory("skate-impossible-body").toFile()

    @AfterEach
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    private fun box(name: String, collider: BoxCollider3D = BoxCollider3D(), layer: Int = 1) = GameObject(name)
        .addComponent(Transform())
        .addComponent(RigidBody3D().apply { collisionLayer = layer })
        .addComponent(collider)

    private fun addImpossible(scene: Scene) {
        scene.addChild(box("NoMargin", BoxCollider3D(margin = 0f)))
        scene.addChild(box("Inverted", BoxCollider3D().apply { halfExtents.x = -1f }))
        scene.addChild(box("NoLayer", layer = 0))
        scene.addChild(box("TwoLayers", layer = 3))
    }

    private val names = listOf("NoMargin", "Inverted", "NoLayer", "TwoLayers")

    private fun assertNamed(messages: List<String>) =
        names.forEach { name ->
            assertEquals(1, messages.count { "'$name' has no physics" in it }, "$name in $messages")
        }

    private fun withSession(projectFile: File, test: (EditorSession) -> Unit) {
        val session = headlessEditorSession(projectFile.parentFile)
        try {
            test(session)
        } finally {
            session.close()
        }
    }

    @Test
    fun ImpossibleBody_SavedProjectOpensAgain_AndValidateNamesEachObject() {
        val settings = NewProjectSettings(template = EmptyTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        val project = ProjectCreator(Serializer()).create("Broken", dir, settings, prefabs).getOrThrow()
        val projectFile = File(project.projectPath)
        withSession(projectFile) { session ->
            val scene = session.scenes.first()
            addImpossible(scene)
            scene.isDirty = true
            session.save()
            session.engine.sceneManager.flushSaves()
        }

        val report = validateProject(projectFile)
        assertFalse(report.isValid)
        assertNamed(report.errors)
        withSession(projectFile) { session ->
            val scene = session.scenes.first()
            assertTrue(scene.children.map { it.name }.containsAll(names))
            session.physicsQueries(scene)
            assertNamed(session.engine.logger.logs.map { it.message })
        }
    }

    @Test
    fun ImpossibleBody_EnginePlaysAndStops_WithAConsoleErrorPerObject() {
        val engine = Engine(referenceOnlyAssets = true).apply {
            logger.consoleSink = { _, _ -> }
            startHeadless()
        }
        try {
            val scene = Scene("Level").also(::addImpossible)
            fun errors() = engine.logger.logs.filter { it.level == LogLevel.ERROR }.map { it.message }
                .also { engine.logger.clearLogs() }
            engine.sceneManager.openScene(scene)
            assertNamed(errors())
            val world = EnginePlayWorld(engine, scene)
            world.settle()
            errors()
            val snapshot = ScenePlaySnapshot.capture(scene, engine.serializer)
            world.start()
            repeat(3) { engine.systemManager.update(engine.systemManager.fixedTimeStep) }
            assertNamed(errors())
            world.stop()
            snapshot.restore(engine.sceneManager, engine.serializer, scene)
            assertNamed(errors())
        } finally {
            engine.destroy()
        }
    }
}
