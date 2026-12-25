package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.objects.AddAudioComponentCommand
import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.editor.ui.windows.scene.AddableComponents
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.ecs.prefab.PrefabLibrary
import com.pafoid.skate.engine.ecs.prefab.PrefabOverrideKey
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.templates.showcase.FeatureShowcase
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.serializer
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

private const val SCENE = "FeatureShowcase"
private const val BOX = "[Physics] Area/[Physics] Box_0"

private const val BOX_NAME = "[Physics] Box_0"
private const val OTHER_BOX = "[Physics] Area/[Physics] Box_4"

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ComponentPrefabOpsTest {
    private val dir = createTempDirectory("skate-component-ops").toFile()
    private val projectFile: File = run {
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val project = ProjectCreator(Serializer()).create("Ops", dir, settings, PrefabsGenerator(Engine(), loadAssets = false)).getOrThrow()
        File(project.projectPath)
    }
    private val session by lazy { headlessEditorSession(projectFile.parentFile) }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun call(op: Operation<*>, vararg args: Pair<String, Any>): OpResult =
        op.invoke(session, JsonObject(args.associate { (k, v) -> k to json(v) }))

    private fun json(value: Any): JsonElement = when (value) {
        is JsonElement -> value
        is Number -> JsonPrimitive(value)
        is Boolean -> JsonPrimitive(value)
        else -> JsonPrimitive(value.toString())
    }

    private fun changed(op: Operation<*>, vararg args: Pair<String, Any>): Boolean {
        val result = call(op, *args)
        assertTrue(result is OpResult.Ok, "${op.id}: $result")
        return (result as OpResult.Ok).data.jsonObject.getValue("changed").jsonPrimitive.boolean
    }

    private fun box(): GameObject = session.entity(session.scene(SCENE), BOX)
    private fun otherBox(): GameObject = session.entity(session.scene(SCENE), OTHER_BOX)

    private fun pathOf(go: GameObject): String =
        generateSequence(go) { it.parent }.takeWhile { it !== session.scene(SCENE) }.toList().reversed().joinToString("/") { it.name }

    @Test
    fun Set_CanLookUpTheSerializerOfEveryComponentField() {
        val module = session.engine.serializer.json.serializersModule
        val unreachable = AddableComponents.all().flatMap { component ->
            ComponentValues.fields(component.type.java).filter { field ->
                runCatching { module.serializer(field.genericType) }.exceptionOrNull() is IllegalAccessException
            }.map { "${component.type.simpleName}.${it.name}" }
        }
        assertEquals(emptyList<String>(), unreachable)
    }

    @Test
    fun Add_PutsTheComponentOnTheEntity_AndUndoRemovesIt() {
        assertNull(box().getComponent<PointLightComponent>())
        assertTrue(changed(ComponentOps.add, "scene" to SCENE, "entity" to BOX, "type" to "PointLightComponent"))
        assertNotNull(box().getComponent<PointLightComponent>())
        assertTrue(session.hasChanges)
        session.undo()
        assertNull(box().getComponent<PointLightComponent>())
    }

    @Test
    fun Add_Destructible_ByOperation() {
        assertNull(box().getComponent<DestructibleComponent>())
        assertTrue(changed(ComponentOps.add, "scene" to SCENE, "entity" to BOX, "type" to "DestructibleComponent"))
        val fields = Json.parseToJsonElement("""{"mode": "REMOVE", "integrity": 40}""")
        assertTrue(changed(ComponentOps.set, "scene" to SCENE, "entity" to BOX, "component" to "DestructibleComponent", "fields" to fields))
        val destructible = box().requireComponent<DestructibleComponent>()
        assertEquals(DestructionMode.REMOVE, destructible.mode)
        assertEquals(40f, destructible.integrity)
        session.undo()
        session.undo()
        assertNull(box().getComponent<DestructibleComponent>())
    }

    @Test
    fun Add_RefusesUnknownTypesAndSceneComponentsOnEntities() {
        assertEquals(OpResult.Failed("Unknown component type 'Nope'"), call(ComponentOps.add, "scene" to SCENE, "entity" to BOX, "type" to "Nope"))
        val sceneOnly = call(ComponentOps.add, "scene" to SCENE, "entity" to BOX, "type" to "EnvironmentComponent")
        assertEquals(OpResult.Failed("EnvironmentComponent cannot be added to '$BOX_NAME'"), sceneOnly)
    }

    @Test
    fun Set_DecodesFieldsAsTheSceneFileStoresThem_InOneUndoStep() {
        val body = box().requireComponent<RigidBody3D>()
        val transform = box().requireComponent<Transform>()
        val mass = body.mass
        val translation = Vector3f(transform.translation)

        assertTrue(changed(ComponentOps.set, "scene" to SCENE, "entity" to BOX, "component" to "RigidBody3D", "fields" to Json.parseToJsonElement("""{"mass": 7.5}""")))
        assertEquals(7.5f, body.mass)
        assertTrue(changed(ComponentOps.set, "scene" to SCENE, "entity" to BOX, "component" to "Transform", "fields" to Json.parseToJsonElement("""{"translation": {"x": 1, "y": 2, "z": 3}}""")))
        assertEquals(Vector3f(1f, 2f, 3f), transform.translation)
        assertFalse(changed(ComponentOps.set, "scene" to SCENE, "entity" to BOX, "component" to "RigidBody3D", "fields" to Json.parseToJsonElement("""{"mass": 7.5}""")), "same value: no undo step")

        session.undo()
        assertEquals(translation, transform.translation)
        session.undo()
        assertEquals(mass, body.mass)
    }

    @Test
    fun Set_ReportsUnknownFieldsBadValuesAndMissingComponents() {
        val unknown = call(ComponentOps.set, "scene" to SCENE, "entity" to BOX, "component" to "RigidBody3D", "fields" to Json.parseToJsonElement("""{"nope": 1}"""))
        assertTrue(unknown is OpResult.Failed && unknown.message.startsWith("RigidBody3D has no field 'nope' (fields: "), "$unknown")
        val bad = call(ComponentOps.set, "scene" to SCENE, "entity" to BOX, "component" to "RigidBody3D", "fields" to Json.parseToJsonElement("""{"mass": "heavy"}"""))
        assertTrue(bad is OpResult.Failed && bad.message.startsWith("'mass' is not valid"), "$bad")
        val missing = call(ComponentOps.set, "scene" to SCENE, "entity" to BOX, "component" to "AudioComponent", "fields" to Json.parseToJsonElement("""{"volume": 1}"""))
        assertTrue(
            missing is OpResult.Failed && missing.message.startsWith("No component 'AudioComponent' on '$BOX_NAME'"),
            "$missing",
        )
    }

    @Test
    fun RenameEnableResetRemove_AreEachOneUndoStep() {
        val body = otherBox().requireComponent<RigidBody3D>()
        val name = body.name
        assertTrue(changed(ComponentOps.rename, "scene" to SCENE, "entity" to OTHER_BOX, "component" to "RigidBody3D", "name" to "Body"))
        assertEquals("Body", body.name)
        assertTrue(changed(ComponentOps.setEnabled, "scene" to SCENE, "entity" to OTHER_BOX, "component" to "Body", "enabled" to false), "found by its name")
        assertFalse(body.enabled)
        assertFalse(changed(ComponentOps.setEnabled, "scene" to SCENE, "entity" to OTHER_BOX, "component" to "Body", "enabled" to false))
        assertTrue(changed(ComponentOps.reset, "scene" to SCENE, "entity" to OTHER_BOX, "component" to "RigidBody3D"))
        assertTrue(changed(ComponentOps.remove, "scene" to SCENE, "entity" to OTHER_BOX, "component" to "RigidBody3D"))
        assertNull(otherBox().getComponent<RigidBody3D>())

        repeat(4) { session.undo() }
        assertTrue(otherBox().components.contains(body))
        assertTrue(body.enabled)
        assertEquals(name, body.name)
    }

    private fun saved(): String = session.engine.serializer.encode(session.scene(SCENE))

    private fun setFields(entity: String, component: String, values: String) {
        val fields = Json.parseToJsonElement(values)
        val target = arrayOf("scene" to SCENE, "entity" to entity, "component" to component)
        assertTrue(changed(ComponentOps.set, *target, "fields" to fields))
    }

    @Test
    fun Remove_UndoGivesTheObjectBackAsItWas_AndRedoRemovesOnlyThatComponent() {
        val owners = listOf(session.scene(SCENE), otherBox())
        owners.flatMap { owner -> owner.components.map { owner to it } }.forEach { (owner, component) ->
            val type = component::class.simpleName
            val before = saved()
            val components = owner.components.toList()

            session.run(ComponentOps.remove, ComponentOps.LiveComponent(component))
            assertEquals(components - component, owner.components, type)
            val removed = saved()
            session.undo()
            assertEquals(components, owner.components, type)
            assertEquals(before, saved(), type)
            session.redo()
            assertEquals(removed, saved(), type)
            session.undo()
        }
    }

    @Test
    fun AddAndSpawn_ThenEdits_UndoAllAndRedoAll_GiveTheSameScene() {
        val start = saved()
        val steps = session.undoRedo.getUndoCount()
        val scene = session.scene(SCENE)
        val before = scene.children.toList()

        changed(PrefabOps.spawn, "scene" to SCENE, "prefab" to "ledge")
        val ledge = scene.children.single { it !in before }.name
        setFields(ledge, "Transform", """{"translation": {"x": 1, "y": 2, "z": 3}}""")
        assertTrue(call(EntityOps.rename, "scene" to SCENE, "entity" to ledge, "name" to "Moved ledge") is OpResult.Ok)
        listOf(
            Triple("TerrainComponent", "TerrainComponent", """{"seedName": "edited"}"""),
            Triple("UIButtonComponent", "UIElementComponent", """{"width": 123}"""),
            Triple("RigidBody3D", "RigidBody3D", """{"mass": 12}"""),
        ).forEach { (type, edited, values) ->
            changed(ComponentOps.add, "scene" to SCENE, "entity" to OTHER_BOX, "type" to type)
            setFields(OTHER_BOX, edited, values)
        }
        session.execute(AddAudioComponentCommand(otherBox(), "Assets/a.wav"))
        setFields(OTHER_BOX, "AudioComponent", """{"volume": 0.25}""")
        val end = saved()
        val added = session.undoRedo.getUndoCount() - steps

        repeat(added) { session.undo() }
        assertEquals(start, saved())
        repeat(added) { session.redo() }
        assertEquals(end, saved())
        repeat(added) { session.undo() }
    }

    @Test
    fun Spawn_AddsACatalogPrefabAtThePosition_Headless_AndUndoRemovesIt() {
        val scene = session.scene(SCENE)
        val before = scene.children.toList()
        assertTrue(changed(PrefabOps.spawn, "scene" to SCENE, "prefab" to "rail", "position" to Json.parseToJsonElement("""{"x": 4, "y": 0, "z": -2}""")))
        val spawned = scene.children.single { it !in before }
        assertEquals(Vector3f(4f, 0f, -2f), spawned.requireComponent<Transform>().translation)
        session.undo()
        assertEquals(before, scene.children.toList())

        val bad = call(PrefabOps.spawn, "scene" to SCENE, "prefab" to "castle")
        assertTrue(bad is OpResult.Failed && bad.message.startsWith("'castle' is not one of SKATEBOARD|"), "$bad")
    }

    @Test
    fun RevertAndApplyOverrides_WorkOnTheShowcaseInstance() {
        val instance = session.scene(SCENE).getAllChildren().single { it.name == FeatureShowcase.PREFAB_INSTANCE }
        val path = pathOf(instance)
        val material = PrefabOverrideKey.of("", "RenderComponent#0", "material")
        val overrides = { instance.requireComponent<PrefabInstance>().let { live(it) } }
        val start = overrides()
        assertTrue(material in start, "$start")

        assertTrue(changed(PrefabOps.revertOverrides, "scene" to SCENE, "entity" to path, "keys" to Json.parseToJsonElement("""["$material"]""")))
        assertFalse(material in overrides())
        session.undo()
        assertEquals(start, overrides())

        val prefabFile = File(projectFile.parentFile, "Assets/${FeatureShowcase.PREFAB_FILE}")
        val text = prefabFile.readText()
        assertTrue(changed(PrefabOps.applyOverrides, "scene" to SCENE, "entity" to path, "keys" to Json.parseToJsonElement("""{"keys": ["$material"]}""")))
        assertFalse(material in overrides())
        assertTrue(prefabFile.readText() != text, "the prefab file took the override")
        session.undo()
        assertEquals(text, prefabFile.readText())

        assertEquals(
            OpResult.Failed("'$BOX_NAME' is not a prefab instance"),
            call(PrefabOps.revertOverrides, "scene" to SCENE, "entity" to BOX),
        )
    }

    @Test
    fun RevertAllAndApplyAll_LeaveTheInstancesNameAndPosition() {
        val instance = session.scene(SCENE).getAllChildren().single { it.name == FeatureShowcase.PREFAB_INSTANCE }
        val marker = instance.requireComponent<PrefabInstance>()
        val transform = { instance.requireComponent<Transform>() }
        val name = PrefabOverrideKey.of("", PrefabOverrideKey.OBJECT, "name")
        val position = PrefabOverrideKey.of("", "Transform#0", "translation")
        val scale = PrefabOverrideKey.of("", "Transform#0", "scale")
        val oldPose = Transform().apply { copyFrom(transform()) }
        val oldName = instance.name
        val prefabFile = File(projectFile.parentFile, "Assets/${FeatureShowcase.PREFAB_FILE}")
        val text = prefabFile.readText()
        instance.name = "Mine"
        transform().translation.set(40f, 1f, 2f)
        transform().scale.set(3f)
        assertTrue(live(marker).containsAll(listOf(name, position, scale)))

        for (all in listOf(PrefabOps.revertOverrides, PrefabOps.applyOverrides)) {
            assertTrue(changed(all, "scene" to SCENE, "entity" to pathOf(instance)))
            assertEquals(setOf(name, position), live(marker), all.id)
            assertEquals("Mine", instance.name)
            assertEquals(Vector3f(40f, 1f, 2f), transform().translation)
            assertFalse(changed(all, "scene" to SCENE, "entity" to pathOf(instance)), "nothing is left to do")
            if (all === PrefabOps.applyOverrides) assertFalse("Mine" in prefabFile.readText())
            session.undo()
            assertEquals(Vector3f(3f), transform().scale)
        }
        assertEquals(text, prefabFile.readText())

        instance.name = oldName
        transform().copyFrom(oldPose)
    }

    @Test
    fun Duplicate_OfAPrefabInstance_StaysLinkedWithItsOwnOverrides() {
        val instance = session.scene(SCENE).getAllChildren().single { it.name == FeatureShowcase.PREFAB_INSTANCE }
        val marker = instance.requireComponent<PrefabInstance>()
        assertTrue(call(EntityOps.duplicate, "scene" to SCENE, "entity" to pathOf(instance)) is OpResult.Ok)

        val copy = session.scene(SCENE).selectedGameObject.orFail()
        val copied = copy.requireComponent<PrefabInstance>()
        assertTrue(copy in session.engine.sceneManager.prefabInstancesOf(marker.prefabId))
        assertEquals(live(marker), live(copied))
        copied.overrides.clear()
        assertTrue(marker.overrides.isNotEmpty(), "the copy's overrides are its own")
        session.undo()
    }

    private fun live(marker: PrefabInstance): Set<String> {
        val instance = marker.gameObject.orFail()
        val serializer = session.engine.serializer
        val asset = PrefabLibrary(serializer).find(serializer.assetPaths.projectRoot, marker.prefabId).orFail()
        return PrefabService(serializer).liveOverrides(instance, asset).keys
    }

    @Test
    fun Operations_AreRegistered() {
        val ids = EditorOperations.all.map { it.id }
        assertTrue((ComponentOps.all + PrefabOps.all).all { it.id in ids })
    }
}
