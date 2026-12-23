package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.navigation.NavAssets
import com.pafoid.skate.engine.assets.navigation.NavFormat
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

/** `navigation.bake` on a headless session: baked on the session's own physics world, no window, no editor handler. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class NavigationOpsTest {
    // Not @TempDir: copied engine assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir = createTempDirectory("skate-navigation-ops").toFile()
    private val projectFile: File = run {
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val project = ProjectCreator(Serializer()).create("Nav", dir, settings, PrefabsGenerator(Engine(), loadAssets = false)).getOrThrow()
        File(project.projectPath)
    }
    private val session by lazy { headlessEditorSession(projectFile.parentFile) }
    private val root get() = projectFile.parentFile

    @AfterAll
    fun cleanup() {
        session.close()
        NavAssets.clear()
        runCatching { dir.deleteRecursively() }
    }

    private fun invoke(vararg args: Pair<String, String>): OpResult =
        NavigationOps.bake.invoke(session, JsonObject(args.associate { (k, v) -> k to JsonPrimitive(v) }))

    /** A floor and a Navigation far from the template's own level, so the bake only sees them. */
    private fun level(scene: Scene, name: String, x: Float): GameObject {
        scene.addChild(
            GameObject("$name Floor").addComponent(Transform(Vector3f(x, -0.5f, 0f)))
                .addComponent(RigidBody3D(0f, BodyType.Static))
                .addComponent(BoxCollider3D(Vector3f(5f, 0.5f, 5f))),
        )
        val navigation = GameObject(name).addComponent(Transform(Vector3f(x, 0f, 0f)))
            .addComponent(NavigationComponent(size = Vector3f(8f, 4f, 8f), cellSize = 0.5f))
        scene.addChild(navigation)
        return navigation
    }

    @Test
    fun Registered_AsAnAsyncOperation() {
        assertTrue(EditorOperations.find("navigation.bake") === NavigationOps.bake)
        assertEquals(OpKind.ASYNC, NavigationOps.bake.kind)
    }

    @Test
    fun Bake_WritesTheSceneNav_SetsNavData_AndUndoes() {
        val scene = session.scenes.first()
        val owner = level(scene, "Navigation", 1000f)
        val navigation = owner.requireComponent<NavigationComponent>()

        val result = invoke("scene" to scene.name, "entity" to "Navigation")
        assertTrue(result is OpResult.Ok, "$result")
        val baked = (result as OpResult.Ok).data.jsonObject.getValue("baked").jsonArray.single().jsonObject
        val file = File(ProjectLayout.scenesDir(root), "${scene.name}.${NavFormat.EXTENSION}")
        assertEquals("Scenes/${file.name}", baked.getValue("file").jsonPrimitive.content)
        assertTrue(file.isFile)

        val guid = AssetMeta.read(file).orFail().guid.value
        assertEquals(guid, navigation.navData)
        assertEquals(guid, baked.getValue("navData").jsonPrimitive.content)
        assertTrue(navigation.bakedCells > 0)
        assertEquals(navigation.bakedCells, baked.getValue("cells").jsonPrimitive.int)
        assertEquals(navigation.bakedCells, NavFormat.decode(file.readBytes()).walkableCount, "the saved grid is the baked one")
        assertTrue(session.hasChanges, "navData is an edit the session saves")

        assertTrue(session.undo())
        assertEquals("", navigation.navData, "one undoable field edit")
        assertTrue(session.redo())
        assertEquals(guid, navigation.navData)
        scene.removeChild(owner)
    }

    @Test
    fun Bake_WithoutAnEntity_BakesEveryNavigationOfTheScene() {
        val scene = session.scenes.last()
        val a = level(scene, "Upper", 2000f)
        val b = level(scene, "Lower", 3000f)

        val result = invoke("scene" to scene.name)
        assertTrue(result is OpResult.Ok, "$result")
        val entities =
            (result as OpResult.Ok).data.jsonObject.getValue("baked").jsonArray
                .map { it.jsonObject.getValue("entity").jsonPrimitive.content }
        assertTrue(entities.containsAll(listOf("Upper", "Lower")), "$entities")
        val guids = listOf(a, b).map { it.requireComponent<NavigationComponent>().navData }
        assertTrue(guids.all { it.isNotBlank() } && guids.toSet().size == 2, "each its own file: $guids")
        scene.removeChild(a)
        scene.removeChild(b)
    }

    @Test
    fun Bake_ReportsWhatItCannotBake() {
        val scene = session.scenes.first()
        val plain = GameObject("Plain").addComponent(Transform())
        scene.addChild(plain)
        assertEquals(OpResult.Failed("'Plain' has no Navigation component"), invoke("scene" to scene.name, "entity" to "Plain"))
        scene.removeChild(plain)
        assertTrue(invoke("scene" to "Nowhere") is OpResult.Failed)
        assertEquals(OpResult.Failed("navigation.bake requires 'scene'"), invoke())
    }
}
