package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.navigation.NavFormat
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.joml.Vector3f
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** `skate op navigation.bake`: a headless bake on the session's own physics world, saved to the project. */
class NavigationOperationsTest {
    private val dir: File = Files.createTempDirectory("skate-cli-navigation").toFile()
    private val out = mutableListOf<String>()
    private val err = mutableListOf<String>()
    private val runner = OperationRunner(out = { out += it }, err = { err += it }, log = {})

    @AfterTest
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    private fun <T> session(project: String, block: (EditorSession) -> T): T {
        val session = headlessEditorSession(File(project))
        try {
            return block(session)
        } finally {
            session.close()
        }
    }

    @Test
    fun NavigationBake_WritesTheSceneNav_AndSavesNavData() {
        val project = TestProjects.sample("feature-showcase", dir).path
        // A floor and a Navigation far from the sample's level, saved like an editor edit
        // The showcase has its own [AI] Navigation: bake only this one, so it takes Scenes/<scene>.nav
        val sceneName = session(project) { s ->
            val scene = s.scenes.first()
            scene.addChild(
                GameObject("Nav Floor").addComponent(Transform(Vector3f(1000f, -0.5f, 0f)))
                    .addComponent(RigidBody3D(0f, BodyType.Static))
                    .addComponent(BoxCollider3D(Vector3f(5f, 0.5f, 5f))),
            )
            scene.addChild(
                GameObject("Navigation").addComponent(Transform(Vector3f(1000f, 0f, 0f)))
                    .addComponent(NavigationComponent(size = Vector3f(8f, 4f, 8f), cellSize = 0.5f)),
            )
            scene.isDirty = true
            s.save()
            scene.name
        }

        val code = runner.run("navigation.bake", project, JsonObject(mapOf("scene" to JsonPrimitive(sceneName), "entity" to JsonPrimitive("Navigation"))), dryRun = false)
        assertEquals(0, code, err.joinToString())
        assertTrue(out.any { "\"baked\"" in it && "Scenes/$sceneName.nav" in it }, out.joinToString())

        val file = File(ProjectLayout.scenesDir(File(project).parentFile), "$sceneName.${NavFormat.EXTENSION}")
        assertTrue(file.isFile, "${file.path} written")
        val guid = AssetMeta.read(file)!!.guid.value
        session(project) { s ->
            val navigation = s.entity(s.scene(sceneName), "Navigation").getComponent<NavigationComponent>()!!
            assertEquals(guid, navigation.navData, "navData saved with the scene")
        }
    }
}
