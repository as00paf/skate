package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.scene.placement.PlacementSpace
import com.pafoid.skate.editor.ui.actions.ActionContext
import com.pafoid.skate.editor.ui.actions.EditorActions
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.MenuTarget
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.CylinderCollider3D
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SceneEntityOpsTest {
    private val dir = createTempDirectory("skate-scene-ops").toFile()
    private val projectFile: File = run {
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val project = ProjectCreator(Serializer()).create("Ops", dir, settings, PrefabsGenerator(Engine(), loadAssets = false)).getOrThrow()
        File(project.projectPath)
    }
    private val session by lazy { headlessEditorSession(projectFile.parentFile) }
    private val main = "FeatureShowcase"

    @AfterAll
    fun cleanup() {
        EditorViews.reset()
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun call(op: Operation<*>, args: String): OpResult = op.invoke(session, Json.parseToJsonElement(args).jsonObject)

    private fun ok(op: Operation<*>, args: String): OpResult.Ok {
        val result = call(op, args)
        assertTrue(result is OpResult.Ok, "${op.id} $args: $result")
        return result as OpResult.Ok
    }

    private fun failure(op: Operation<*>, args: String): String {
        val result = call(op, args)
        assertTrue(result is OpResult.Failed, "${op.id} $args: $result")
        return (result as OpResult.Failed).message
    }

    private fun entity(path: String, scene: String = main): GameObject = session.entity(session.scene(scene), path)

    private fun exists(path: String, scene: String = main) = runCatching { entity(path, scene) }.isSuccess

    private fun GameObject.t() = requireComponent<Transform>()

    @Test
    fun EntityCreate_UnderParent_WithPosition_AndUndo() {
        ok(EntityOps.create, """{"scene":"$main","name":"OpsRoot","position":"1,2,3"}""")
        ok(EntityOps.create, """{"scene":"$main","name":"OpsChild","parent":"OpsRoot"}""")

        assertEquals(Vector3f(1f, 2f, 3f), entity("OpsRoot").t().translation)
        assertSame(entity("OpsRoot"), entity("OpsRoot/OpsChild").parent)
        assertTrue(session.undo())
        assertFalse(exists("OpsRoot/OpsChild"))
        assertTrue(session.redo())
        assertTrue(exists("OpsRoot/OpsChild"))
    }

    @Test
    fun EntityEdits_RenameFlagsTransformReparent_AreUndoable() {
        ok(EntityOps.create, """{"scene":"$main","name":"Edit"}""")
        ok(EntityOps.create, """{"scene":"$main","name":"Holder"}""")
        val go = entity("Edit")

        ok(EntityOps.setEnabled, """{"scene":"$main","entity":"Edit","enabled":false}""")
        ok(EntityOps.setVisible, """{"scene":"$main","entity":"Edit","visible":false}""")
        ok(EntityOps.setLocked, """{"scene":"$main","entity":"Edit","locked":true}""")
        assertFalse(go.isEnabled)
        assertFalse(go.isVisible)
        assertTrue(go.isLocked)

        ok(EntityOps.transform, """{"scene":"$main","entity":"Edit","position":[4,5,6],"scale":"2,2,2"}""")
        assertEquals(Vector3f(4f, 5f, 6f), go.t().translation)
        assertEquals(Vector3f(2f, 2f, 2f), go.t().scale)
        assertTrue(session.undo())
        assertEquals(Vector3f(), go.t().translation)

        ok(EntityOps.rename, """{"scene":"$main","entity":"Edit","name":"Edited"}""")
        assertEquals("Edited", go.name)

        assertEquals(1, (ok(EntityOps.reparent, """{"scene":"$main","entity":"Edited","parent":"Holder"}""").data as kotlinx.serialization.json.JsonPrimitive).content.toInt())
        assertSame(go, entity("Holder/Edited"))
        assertTrue(session.undo())
        assertSame(go, entity("Edited"))

        ok(EntityOps.reorder, """{"scene":"$main","entity":"Holder","before":"Edited"}""")
        val children = session.scene(main).children
        assertEquals(children.indexOf(go) - 1, children.indexOf(entity("Holder")))
    }

    @Test
    fun EntitySetTag_IsTrimmedUndoableAndClearedByAnEmptyTag() {
        ok(EntityOps.create, """{"scene":"$main","name":"Tagged"}""")
        val go = entity("Tagged")

        ok(EntityOps.setTag, """{"scene":"$main","entity":"Tagged","tag":" AmmoWidget "}""")
        assertEquals("AmmoWidget", go.tag)
        assertSame(go, session.scene(main).findFirstByTag("AmmoWidget"))
        ok(EntityOps.setTag, """{"scene":"$main","entity":"Tagged","tag":"AmmoWidget"}""")
        assertTrue(session.undo())
        assertEquals("", go.tag, "setting the same tag again adds no undo step")
        assertTrue(session.redo())
        assertEquals("AmmoWidget", go.tag)

        ok(EntityOps.setTag, """{"scene":"$main","entity":"Tagged","tag":""}""")
        assertEquals("", go.tag)
        assertTrue("tag" in failure(EntityOps.setTag, """{"scene":"$main","entity":"Tagged"}"""))
    }

    @Test
    fun EntityDuplicateAndDelete_AndUndoDelete() {
        ok(EntityOps.create, """{"scene":"$main","name":"Dup"}""")
        ok(EntityOps.duplicate, """{"scene":"$main","entity":"Dup"}""")
        assertTrue(exists("Dup (1)"))

        ok(EntityOps.delete, """{"scene":"$main","entity":"Dup (1)"}""")
        assertFalse(exists("Dup (1)"))
        assertTrue(session.undo())
        assertTrue(exists("Dup (1)"))
    }

    private fun contents(go: GameObject): List<List<String>> =
        listOf(listOf(go.tag) + go.components.map { it::class.java.simpleName }) +
            go.children.flatMap { child -> contents(child).map { listOf(child.name) + it } }

    @Test
    fun EntityDuplicate_KeepsChildrenComponentsAndTags_AndRedoGivesTheSameCopy() {
        ok(EntityOps.createPrimitive, """{"scene":"$main","type":"cube","name":"Whole","body":"dynamic"}""")
        ok(EntityOps.setTag, """{"scene":"$main","entity":"Whole","tag":"Crate"}""")
        ok(EntityOps.create, """{"scene":"$main","name":"Lamp","parent":"Whole","position":"0,2,0"}""")
        ok(ComponentOps.add, """{"scene":"$main","entity":"Whole/Lamp","type":"PointLightComponent"}""")
        ok(EntityOps.setTag, """{"scene":"$main","entity":"Whole/Lamp","tag":"Light"}""")
        val original = entity("Whole")
        original.requireComponent<RigidBody3D>().mass = 7f

        ok(EntityOps.duplicate, """{"scene":"$main","entity":"Whole","offset":"0,0,3"}""")

        val copy = entity("Whole (1)")
        assertEquals(contents(original), contents(copy))
        assertEquals(7f, copy.requireComponent<RigidBody3D>().mass)
        assertNotNull(copy.requireComponent<RenderComponent>().model)
        assertEquals(Vector3f(original.t().translation).add(0f, 0f, 3f), copy.t().translation)
        assertEquals(Vector3f(0f, 2f, 0f), entity("Whole (1)/Lamp").t().translation)
        copy.requireComponent<RigidBody3D>().mass = 9f
        assertEquals(7f, original.requireComponent<RigidBody3D>().mass, "the copy has its own components")

        assertTrue(session.undo())
        assertFalse(exists("Whole (1)"))
        assertTrue(session.redo())
        assertSame(copy, entity("Whole (1)"))
    }

    @Test
    fun CreateMenu_PutsTheObjectWhereItWasOpened() {
        EditorViews.engine = session.engine
        EditorViews.session = session
        try {
            val scene = session.scene(main)
            val place = Vector3f(12f, 3f, -7f)
            fun create(id: String): GameObject {
                val before = scene.children.toSet()
                EditorActions.run(id, ActionContext(MenuTarget(scene, place = place)))
                return scene.children.single { it !in before }
            }
            for (kind in listOf("cube", "plane")) {
                val made = create("${EditorActions.GROUP_3D}.$kind")
                val bottom = PlacementSpace.verticalExtent(made).orFail().start
                assertEquals(3f, bottom, 1e-3f, "$kind stands on the surface")
                assertEquals(12f, made.t().translation.x)
                assertEquals(-7f, made.t().translation.z)
            }
            assertEquals(place, create(EditorActions.CREATE_EMPTY).t().translation)
            assertEquals(Vector3f(12f, 4f, -7f), create(EditorActions.CREATE_3D_TEXT).t().translation)
            assertEquals(Vector3f(12f, 8f, -7f), create("${EditorActions.GROUP_LIGHT}.point").t().translation)
            assertEquals(Vector3f(12f, 7f, 3f), create(EditorActions.CREATE_CAMERA).t().translation)
        } finally {
            EditorViews.reset()
        }
    }

    @Test
    fun CreateEmptyAndCamera_FromTheMenu_MakeAMovableObject_AndUndoAndRedo() {
        EditorViews.engine = session.engine
        EditorViews.session = session
        val scene = session.scene(main)
        listOf(EditorActions.CREATE_EMPTY, EditorActions.CREATE_CAMERA).forEach { action ->
            val before = scene.children.toList()
            EditorActions.run(action)
            val made = scene.children.single { it !in before }
            assertSame(made, scene.selectedGameObject, action)
            assertNotNull(made.getComponent<Transform>(), action)
            assertEquals(action == EditorActions.CREATE_CAMERA, made.getComponent<CameraComponent>() != null, action)

            assertTrue(session.undo())
            assertEquals(before, scene.children.toList(), action)
            assertTrue(session.redo())
            assertSame(made, scene.children.last(), action)
        }
    }

    @Test
    fun EntityCreatePrimitiveLightAndUi_BuildTheirComponents() {
        ok(EntityOps.createPrimitive, """{"scene":"$main","type":"cube","name":"OpsCube","halfExtents":"1,1,1"}""")
        assertNotNull(entity("OpsCube").getComponent<RenderComponent>())
        val cube = entity("OpsCube")
        assertEquals(Vector3f(1f), cube.requireComponent<BoxCollider3D>().halfExtents, "fits the cube mesh")
        assertEquals(BodyType.Static, cube.requireComponent<RigidBody3D>().bodyType, "static by default")

        ok(EntityOps.createLight, """{"scene":"$main","type":"point","name":"OpsLight"}""")
        assertNotNull(entity("OpsLight").getComponent<PointLightComponent>())

        val path = (ok(EntityOps.createUi, """{"scene":"$main","kind":"button"}""").data as JsonPrimitive).content
        val button = session.scene(main).selectedGameObject.orFail()
        assertSame(button, entity(path))
        assertTrue(path.contains('/'), path)

        ok(EntityOps.setUiRect, """{"scene":"$main","entity":"$path","width":321,"x":7}""")
        val element = button.requireComponent<UIElementComponent>()
        assertEquals(321f, element.width)
        assertEquals(7f, element.x)
        assertTrue(session.undo())
        assertTrue(element.width != 321f)
    }

    @Test
    fun EntityCreatePrimitive_FitsAColliderToEachMesh_AndTakesTheBodyType() {
        ok(EntityOps.createPrimitive, """{"scene":"$main","type":"sphere","name":"OpsBall","body":"dynamic"}""")
        assertEquals(0.7f, entity("OpsBall").requireComponent<CapsuleCollider3D>().radius)
        assertEquals(BodyType.Dynamic, entity("OpsBall").requireComponent<RigidBody3D>().bodyType)
        ok(EntityOps.createPrimitive, """{"scene":"$main","type":"cylinder","name":"OpsPost","body":"none"}""")
        assertNotNull(entity("OpsPost").getComponent<CylinderCollider3D>())
        assertNull(entity("OpsPost").getComponent<RigidBody3D>(), "body none: the collider alone")
        assertTrue(failure(EntityOps.createPrimitive, """{"scene":"$main","type":"cube","body":"floating"}""").startsWith("'body' must be one of"))
        session.undo()
        session.undo()
        assertFalse(exists("OpsBall"))
    }

    @Test
    fun BadArguments_FailWithAMessage() {
        assertTrue(failure(EntityOps.createPrimitive, """{"scene":"$main","type":"teapot"}""").startsWith("'type' must be one of"))
        assertEquals("'position' must be x,y,z", failure(EntityOps.create, """{"scene":"$main","position":"1,2"}"""))
        assertEquals("Entity 'Nope' not found in scene '$main'", failure(EntityOps.rename, """{"scene":"$main","entity":"Nope","name":"X"}"""))
        assertTrue(failure(EntityOps.create, """{"scene":"Nope"}""").startsWith("Scene 'Nope' not found"))
    }

    @Test
    fun SceneCreateRenameSaveAsDelete_OnDisk() {
        val scenesDir = ProjectLayout.scenesDir(projectFile.parentFile)
        ok(SceneOps.create, """{"name":"OpsScene"}""")
        assertTrue(File(scenesDir, "OpsScene.scene").isFile)
        assertNotNull(session.scene("OpsScene"), "a headless session opens the new scene")
        assertTrue(failure(SceneOps.create, """{"name":"OpsScene"}""").contains("already exists"))

        ok(SceneOps.rename, """{"scene":"OpsScene","newName":"OpsRenamed"}""")
        val scene = session.scene("OpsRenamed")

        val copy = File(dir, "copies/OpsCopy")
        ok(SceneOps.saveAs, """{"scene":"OpsRenamed","path":"${copy.invariantSeparatorsPath}"}""")
        assertTrue(File(dir, "copies/OpsCopy.scene").isFile)
        assertEquals("OpsCopy", scene.name)

        ok(SceneOps.delete, """{"scene":"OpsCopy"}""")
        assertFalse(session.scenes.any { it === scene })
    }

    @Test
    fun Save_ThenReopen_KeepsTheCreatedEntity() {
        ok(EntityOps.create, """{"scene":"$main","name":"Persisted","position":"0,9,0"}""")
        session.save()
        session.engine.sceneManager.flushSaves()

        val reopened = headlessEditorSession(projectFile.parentFile)
        try {
            val go = reopened.entity(reopened.scene(main), "Persisted")
            assertEquals(9f, go.requireComponent<Transform>().translation.y)
        } finally {
            reopened.close()
        }
    }
}
