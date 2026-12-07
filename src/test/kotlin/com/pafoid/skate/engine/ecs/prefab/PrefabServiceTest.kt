package com.pafoid.skate.engine.ecs.prefab

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PrefabServiceTest {
    private val service = PrefabService(Serializer())

    private fun source(scaleX: Float = 1f): GameObject {
        val root = GameObject("Rail")
        root.addComponent(Transform(scale = org.joml.Vector3f(scaleX, 1f, 1f)))
        val child = GameObject("Post")
        child.addComponent(Transform(translation = org.joml.Vector3f(0f, 1f, 0f)))
        root.addChild(child)
        return root
    }

    private val scaleKey = PrefabOverrideKey.of("", "Transform#0", "scale")

    @Test
    fun Prefab_InstantiateCopiesTemplateWithFreshIdsAndMarker() {
        val asset = service.createAsset("rail", source())
        val a = service.instantiate(asset)
        val b = service.instantiate(asset)
        assertTrue(a.uId != b.uId)
        assertEquals("rail", a.components.filterIsInstance<PrefabInstance>().single().prefabId)
        assertEquals("Post", a.children.single().name)
        assertEquals(a, a.children.single().parent)
    }

    @Test
    fun Prefab_EditUpdatesInstanceButKeepsOverrides() {
        val asset = service.createAsset("rail", source(scaleX = 1f))
        val inst = service.instantiate(asset)
        inst.getComponent<Transform>()!!.translation.set(5f, 0f, 0f)
        val captured = service.captureOverrides(inst, asset)
        assertTrue(PrefabOverrideKey.of("", "Transform#0", "translation") in captured)
        assertEquals(1, captured.size)

        // prefab edited: scale changes, child moves
        val edited = source(scaleX = 3f)
        edited.children.single().getComponent<Transform>()!!.translation.set(0f, 2f, 0f)
        val newAsset = service.createAsset("rail", edited)
        val result = service.update(inst, newAsset)

        assertTrue(result.droppedOverrides.isEmpty())
        val t = inst.getComponent<Transform>()!!
        assertEquals(3f, t.scale.x)
        assertEquals(5f, t.translation.x)
        assertEquals(2f, inst.children.single().getComponent<Transform>()!!.translation.y)
    }

    @Test
    fun Prefab_OverrideOfScaleWinsOverPrefabEditAndRevertRestoresPrefabValue() {
        val asset = service.createAsset("rail", source(1f))
        val inst = service.instantiate(asset)
        inst.getComponent<Transform>()!!.scale.set(9f, 1f, 1f)
        service.captureOverrides(inst, asset)

        val newAsset = service.createAsset("rail", source(2f))
        service.update(inst, newAsset)
        assertEquals(9f, inst.getComponent<Transform>()!!.scale.x)

        service.revertOverride(inst, scaleKey)
        service.update(inst, newAsset)
        assertEquals(2f, inst.getComponent<Transform>()!!.scale.x)
    }

    @Test
    fun Prefab_UpdateKeepsIdentityParentAndUid() {
        val asset = service.createAsset("rail", source())
        val parent = GameObject("root")
        val inst = service.instantiate(asset)
        parent.addChild(GameObject("before"))
        parent.addChild(inst)
        val uid = inst.uId
        service.update(inst, service.createAsset("rail", source(4f)))
        assertEquals(parent, inst.parent)
        assertEquals(uid, inst.uId)
        assertNotNull(inst.components.filterIsInstance<PrefabInstance>().singleOrNull())
    }

    @Test
    fun Prefab_OverridesForRemovedNodesAreDropped() {
        val asset = service.createAsset("rail", source())
        val inst = service.instantiate(asset)
        val key = PrefabOverrideKey.of("Post#0", PrefabOverrideKey.OBJECT, "name")
        service.setOverride(inst, key, JsonPrimitive("Renamed"))
        service.update(inst, asset)
        assertEquals("Renamed", inst.children.single().name)

        val noChild = GameObject("Rail").also { it.addComponent(Transform()) }
        val result = service.update(inst, service.createAsset("rail", noChild))
        assertEquals(listOf(key), result.droppedOverrides)
        assertTrue(inst.children.isEmpty())
    }

    @Test
    fun Prefab_InstanceSurvivesSerializationRoundTrip() {
        val ser = Serializer()
        val asset = service.createAsset("rail", source())
        val inst = service.instantiate(asset, mapOf(scaleKey to ser.json.parseToJsonElement("{\"x\":7.0,\"y\":1.0,\"z\":1.0}")))
        val copy = ser.decode<GameObject>(ser.encode(inst))
        assertEquals("rail", copy.components.filterIsInstance<PrefabInstance>().single().prefabId)
        assertEquals(1, copy.components.filterIsInstance<PrefabInstance>().single().overrides.size)
    }

    @Test
    fun Prefab_LiveOverridesListTheChangesWithoutStoringThem() {
        val asset = service.createAsset("rail", source())
        val inst = service.instantiate(asset)
        inst.getComponent<Transform>()!!.scale.set(2f, 1f, 1f)
        inst.children.single().getComponent<Transform>()!!.translation.set(0f, 3f, 0f)

        val live = service.liveOverrides(inst, asset)

        assertEquals(setOf(scaleKey, PrefabOverrideKey.of("Post#0", "Transform#0", "translation")), live.keys)
        assertTrue(inst.components.filterIsInstance<PrefabInstance>().single().overrides.isEmpty())
    }

    @Test
    fun Prefab_RestoreOverridesReplacesTheStoredOnes() {
        val asset = service.createAsset("rail", source())
        val name = PrefabOverrideKey.of("", PrefabOverrideKey.OBJECT, "name")
        val visible = PrefabOverrideKey.of("", PrefabOverrideKey.OBJECT, "isVisible")
        val inst = service.instantiate(asset, mapOf(visible to JsonPrimitive(false)))

        service.restoreOverrides(inst, mapOf(name to JsonPrimitive("Other")))
        service.update(inst, asset)

        assertEquals(setOf(name), inst.components.filterIsInstance<PrefabInstance>().single().overrides.keys)
        assertEquals("Other", inst.name)
        assertTrue(inst.isVisible)
    }

    @Test
    fun PrefabOverrideKey_LabelNamesNodeComponentAndProperty() {
        assertEquals("Transform › scale", PrefabOverrideKey.label(scaleKey))
        assertEquals("name", PrefabOverrideKey.label(PrefabOverrideKey.of("", PrefabOverrideKey.OBJECT, "name")))
        assertEquals("Post › Light#1 › color", PrefabOverrideKey.label(PrefabOverrideKey.of("Post#0", "Light#1", "color")))
        assertEquals("Post › Post#1 › Transform › scale", PrefabOverrideKey.label(PrefabOverrideKey.of("Post#0/Post#1", "Transform#0", "scale")))
    }

    @Test
    fun Prefab_AbsoluteAndProjectRelativePathsOfTheSameAssetAreNoOverride(@org.junit.jupiter.api.io.TempDir project: java.io.File) {
        val ser = Serializer().apply { assetPaths.projectRoot = project }
        val projectService = PrefabService(ser)
        val model = java.io.File(project, "Assets/Models/crate.obj").absolutePath
        val source = GameObject("Crate").addComponent(Transform())
            .addComponent(com.pafoid.skate.engine.ecs.components.RenderComponent(com.pafoid.skate.engine.assets.data.models.`3dModel`("Assets/Models/crate.obj")))
        val asset = projectService.createAsset("crate", source)
        val inst = projectService.instantiate(asset)
        // As after a scene load: the live path is absolute.
        inst.getComponent<com.pafoid.skate.engine.ecs.components.RenderComponent>()!!.model!!.path = model

        assertTrue(projectService.liveOverrides(inst, asset).isEmpty(), projectService.liveOverrides(inst, asset).toString())
    }

    /** ECS-38: the diff a scatter crate records on unload reads the instance and its prefab and changes neither. */
    @Test
    fun Prefab_LiveOverridesLeaveTheInstanceAndThePrefabUnchanged() {
        val ser = Serializer()
        val asset = service.createAsset("rail", source())
        val template = asset.template
        val inst = service.instantiate(asset, mapOf(scaleKey to ser.json.parseToJsonElement("{\"x\":7.0,\"y\":1.0,\"z\":1.0}")))
        inst.children.single().getComponent<Transform>()!!.translation.set(0f, 3f, 0f)
        val marker = inst.components.filterIsInstance<PrefabInstance>().single()
        val storedBefore = marker.overrides.toMap()
        val hashBefore = marker.templateHash
        val encodedBefore = ser.encode(inst)
        val ids = listOf(inst.uId, inst.guid, inst.children.single().uId, inst.children.single().guid)
        val objects = listOf(inst.children.single()) + inst.components

        val live = service.liveOverrides(inst, asset)

        assertEquals(setOf(scaleKey, PrefabOverrideKey.of("Post#0", "Transform#0", "translation")), live.keys)
        assertEquals(storedBefore, marker.overrides)
        assertEquals(hashBefore, marker.templateHash)
        assertEquals(encodedBefore, ser.encode(inst))
        assertEquals(ids, listOf(inst.uId, inst.guid, inst.children.single().uId, inst.children.single().guid))
        assertTrue(objects.zip(listOf(inst.children.single()) + inst.components).all { (a, b) -> a === b })
        assertEquals(template, asset.template)
    }
}
