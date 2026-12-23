package com.pafoid.skate.engine.ecs.prefab

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class PrefabStageTest {
    private val serializer = Serializer()
    private val service = PrefabService(serializer)
    private val scaleKey = PrefabOverrideKey.of("", "Transform#0", "scale")
    private val translationKey = PrefabOverrideKey.of("", "Transform#0", "translation")
    private val childScaleKey = PrefabOverrideKey.of("Lid#0", "Transform#0", "scale")

    private fun crate(scale: Float = 1f) = GameObject("Crate").addComponent(Transform(scale = Vector3f(scale))).also {
        it.addChild(GameObject("Lid").addComponent(Transform(translation = Vector3f(0f, 1f, 0f))))
    }

    private val asset = service.createAsset("crate", crate())

    private fun GameObject.transform() = requireComponent<Transform>()
    private fun GameObject.lid() = children.single { it.name == "Lid" }

    @Test
    fun ApplyOverrides_WritesOnlyTheChosenKeysIntoTheTemplate() {
        val instance = service.instantiate(asset)
        instance.transform().scale.set(2f)
        instance.transform().translation.set(5f, 0f, 0f)

        val applied = service.applyOverrides(asset, instance, listOf(scaleKey))

        val fresh = service.instantiate(applied)
        assertEquals(Vector3f(2f), fresh.transform().scale)
        assertEquals(Vector3f(), fresh.transform().translation)
        assertEquals("crate", applied.id)
        assertEquals(setOf(translationKey), service.liveOverrides(instance, applied).keys)
        assertNotEquals(asset.hash, applied.hash)
    }

    @Test
    fun Hash_IsStableAcrossSaveAndLoad(@TempDir dir: File) {
        val file = File(dir, "crate.prefab")
        PrefabStore(serializer).save(asset, file)

        assertEquals(asset.hash, PrefabStore(serializer).load(file).hash)
        assertEquals(asset.hash, PrefabAsset("crate", asset.template).hash)
        assertNotEquals(asset.hash, service.createAsset("crate", crate(scale = 3f)).hash)
    }

    @Test
    fun Instantiate_StampsTheTemplateHash() {
        assertEquals(asset.hash, service.instantiate(asset).requireComponent<PrefabInstance>().templateHash)
    }

    @Test
    fun Refresh_SameHashLeavesTheInstanceAlone() {
        val instance = service.instantiate(asset)
        val transform = instance.transform()

        val result = service.refresh(instance, asset)

        assertFalse(result.changed)
        assertSame(transform, instance.transform())
    }

    @Test
    fun Refresh_NoHashCapturesWithoutRebuilding() {
        val instance = service.instantiate(asset)
        val marker = instance.requireComponent<PrefabInstance>()
        marker.templateHash = null
        instance.transform().scale.set(4f)
        val transform = instance.transform()

        val result = service.refresh(instance, asset)

        assertFalse(result.changed)
        assertSame(transform, instance.transform())
        assertEquals(asset.hash, marker.templateHash)
        assertEquals(setOf(scaleKey), marker.overrides.keys)
    }

    @Test
    fun Refresh_ChangedPrefabRebuildsAndKeepsOverrides() {
        val instance = service.instantiate(asset)
        instance.transform().translation.set(5f, 0f, 0f)
        service.captureOverrides(instance, asset)
        val edited = service.createAsset("crate", crate().also { it.lid().transform().scale.set(0.5f) })

        val result = service.refresh(instance, edited)

        assertTrue(result.changed)
        assertEquals(Vector3f(0.5f), instance.lid().transform().scale)
        assertEquals(Vector3f(5f, 0f, 0f), instance.transform().translation)
        assertEquals(edited.hash, instance.requireComponent<PrefabInstance>().templateHash)
    }

    @Test
    fun Refresh_ChangedHashButSameContentIsNotAChange() {
        val instance = service.instantiate(asset)
        instance.requireComponent<PrefabInstance>().templateHash = "older"

        assertFalse(service.refresh(instance, asset).changed)
    }

    @Test
    fun Stage_HoldsTheRootAndRuntimeOnlyLighting() {
        val stage = PrefabStage.create(asset, File("Assets/Prefabs/Crate.prefab"), service)

        assertEquals("Crate (Prefab)", stage.name)
        assertEquals("Crate", stage.prefabRoot?.name)
        assertNull(stage.prefabRoot.orFail().getComponent<PrefabInstance>())
        assertEquals(PrefabSource(File("Assets/Prefabs/Crate.prefab"), "crate"), stage.prefabSource)
        assertNotNull(stage.getComponent<EnvironmentComponent>())
        val sun = stage.children.single { it.getComponent<DirectionalLightComponent>() != null }
        assertTrue(sun.isRuntimeOnly)
        assertEquals(listOf("Crate"), stage.persistentChildren.map { it.name })
    }

    @Test
    fun Stage_UnchangedRoundTripGivesTheSameTemplate() {
        val stage = PrefabStage.create(asset, File("Crate.prefab"), service)

        assertEquals(asset.template, PrefabStage.toAsset(stage, service).orFail().template)
    }

    @Test
    fun Stage_EditsComeBackInTheAsset() {
        val stage = PrefabStage.create(asset, File("Crate.prefab"), service)
        stage.prefabRoot.orFail().lid().transform().scale.set(0.25f)

        val saved = PrefabStage.toAsset(stage, service).orFail()

        assertEquals(Vector3f(0.25f), service.instantiate(saved).lid().transform().scale)
        assertEquals(setOf(childScaleKey), service.liveOverrides(service.instantiate(saved), asset).keys)
    }

    @Test
    fun Stage_TopLevelAddsGoUnderTheRoot() {
        val stage = PrefabStage.create(asset, File("Crate.prefab"), service)
        val added = GameObject("Handle")

        stage.addChild(added)

        assertSame(stage.prefabRoot, added.parent)
        assertEquals(listOf("Crate"), stage.persistentChildren.map { it.name })
    }

    @Test
    fun Scene_NotAStageAddsAtTopLevel() {
        val scene = com.pafoid.skate.engine.ecs.Scene("S")
        scene.addChild(GameObject("A"))
        scene.addChild(GameObject("B"))

        assertNull(scene.prefabRoot)
        assertEquals(listOf("A", "B"), scene.children.map { it.name })
    }

    @Test
    fun Library_FileOfNamesTheFileTheIdWasReadFrom(@TempDir project: File) {
        val file = File(project, "Assets/Prefabs/Crate.prefab")
        PrefabStore(serializer).save(asset, file)
        val library = PrefabLibrary(serializer)

        assertEquals(file, library.fileOf(project, "crate"))
        assertNull(library.fileOf(project, "missing"))
    }

    @Test
    fun SaveChanged_LibrarySeesARewriteInTheSameClockTick(@TempDir project: File) {
        val file = File(project, "Assets/Prefabs/Crate.prefab")
        val store = PrefabStore(serializer)
        store.save(asset, file)
        val library = PrefabLibrary(serializer)
        assertEquals(asset.hash, library.find(project, "crate").orFail().hash)
        val edited = service.createAsset("crate", crate(scale = 2f))
        val time = file.lastModified()

        store.saveChanged(edited, file)

        assertTrue(file.lastModified() > time, "the file's time did not move forward")
        val found = library.find(project, "crate")
        assertNotSame(asset, found)
        assertEquals(edited.hash, found.orFail().hash)
    }
}
