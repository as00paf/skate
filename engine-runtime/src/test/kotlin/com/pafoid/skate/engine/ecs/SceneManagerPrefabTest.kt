package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.prefab.PrefabAsset
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.ecs.prefab.PrefabOverrideKey
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.events.SceneAction
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import io.mockk.verify
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.assertNotNull

class SceneManagerPrefabTest {
    @TempDir
    lateinit var project: File

    private val serializer by lazy { Serializer().apply { assetPaths.projectRoot = project } }
    private val service by lazy { PrefabService(serializer) }
    private val store by lazy { PrefabStore(serializer) }
    private val logger = mockk<LoggerService>(relaxed = true)
    private val events = EventSystem()
    private val manager by lazy {
        SceneManager(mockk(relaxed = true), events, serializer, mockk(relaxed = true), logger)
    }
    private val file by lazy { File(project, "Assets/Prefabs/Crate.prefab") }
    private val translationKey = PrefabOverrideKey.of("", "Transform#0", "translation")
    private val scaleKey = PrefabOverrideKey.of("", "Transform#0", "scale")

    private fun crate(lidScale: Float = 1f) = GameObject("Crate").addComponent(Transform()).also {
        it.addChild(GameObject("Lid").addComponent(Transform(scale = Vector3f(lidScale))))
    }

    private fun saved(lidScale: Float = 1f): PrefabAsset =
        service.createAsset("crate", crate(lidScale)).also { store.save(it, file) }

    private fun GameObject.transform() = requireComponent<Transform>()
    private fun GameObject.lid() = children.single { it.name == "Lid" }

    private fun sceneWithInstance(asset: PrefabAsset): Pair<Scene, GameObject> {
        val instance = service.instantiate(asset)
        instance.transform().translation.set(5f, 0f, 0f)
        service.captureOverrides(instance, asset)
        return Scene("Level").also { it.addChild(instance) } to instance
    }

    @Test
    fun OpenScene_InstanceOfAnEditedPrefab_IsRebuiltKeepingOverridesAndMarksDirty() {
        val (scene, instance) = sceneWithInstance(saved())
        val edited = saved(lidScale = 0.5f)

        manager.openScene(scene)

        assertEquals(Vector3f(0.5f), instance.lid().transform().scale)
        assertEquals(Vector3f(5f, 0f, 0f), instance.transform().translation)
        assertEquals(edited.hash, instance.requireComponent<PrefabInstance>().templateHash)
        assertTrue(scene.isDirty)
    }

    @Test
    fun OpenScene_InstanceOfAnUnchangedPrefab_IsLeftAloneAndClean() {
        val (scene, instance) = sceneWithInstance(saved())
        val lid = instance.lid()

        manager.openScene(scene)

        assertSame(lid, instance.lid())
        assertFalse(scene.isDirty)
    }

    @Test
    fun OpenScene_WithoutAProject_DoesNotTouchInstances() {
        val asset = saved()
        val (scene, instance) = sceneWithInstance(asset)
        instance.requireComponent<PrefabInstance>().templateHash = "older"
        serializer.assetPaths.projectRoot = null
        val lid = instance.lid()

        manager.openScene(scene)

        assertSame(lid, instance.lid())
    }

    @Test
    fun SaveScene_CapturesTheInstancesLiveChangesAsOverrides(@TempDir scenes: File) {
        val (scene, instance) = sceneWithInstance(saved())
        manager.openScene(scene)
        instance.transform().scale.set(2f) // an inspector edit, never captured

        assertTrue(manager.saveScene(scene, scenes.path))
        manager.flushSaves()

        assertEquals(setOf(translationKey, scaleKey), instance.requireComponent<PrefabInstance>().overrides.keys)
        assertTrue(File(scenes, "Level.scene").isFile)
    }

    @Test
    fun SaveScene_WithASnapshotReadInSteps_WritesTheSameFileAsWithoutOne(@TempDir scenes: File) {
        val (scene, instance) = sceneWithInstance(saved())
        scene.addChild(GameObject("Spawned").also { it.isRuntimeOnly = true })
        scene.addChild(GameObject("Swept").also { it.isDead = true })
        instance.lid().transform().scale.set(3f)
        val snapshot = manager.snapshotForSave(scene)
        var steps = 1
        while (!snapshot.advance(0)) steps++

        assertTrue(manager.saveScene(scene, scenes.path, snapshot))
        manager.flushSaves()
        val stepped = File(scenes, "Level.scene").readText()
        assertTrue(manager.saveScene(scene, scenes.path))
        manager.flushSaves()

        assertTrue(steps > 4, "$steps steps")
        assertEquals(File(scenes, "Level.scene").readText(), stepped)
        assertTrue(stepped.contains("overrides"))
        assertFalse(stepped.contains("Spawned") || stepped.contains("Swept"))
    }

    @Test
    fun OpenPrefab_OpensOneStagePerFile() {
        saved()

        val stage = manager.openPrefab(file).orFail()
        val again = manager.openPrefab(file)

        assertSame(stage, again)
        assertEquals(1, manager.openScenes.size)
        assertSame(stage, manager.currentScene)
        assertEquals("Crate", stage.prefabRoot?.name)
    }

    @Test
    fun SaveStage_PublishesSavedOnce_AndNothingWhenTheWriteFails() {
        val saved = mutableListOf<Scene>()
        events.subscribe<SceneAction.Saved> { saved += it.scene }
        saved()
        val stage = assertNotNull(manager.openPrefab(file))
        stage.prefabRoot?.addChild(GameObject("Handle"))

        assertTrue(manager.saveScene(stage, project.path))
        assertEquals(listOf(stage), saved)

        stage.prefabRoot?.addChild(GameObject("Second"))
        assertTrue(file.delete())
        assertTrue(file.mkdirs())
        File(file, "blocker").writeText("a folder in the file's place")
        assertFalse(manager.saveScene(stage, project.path))
        assertEquals(1, saved.size)
        assertTrue(manager.saveError.orEmpty().startsWith("${file.absolutePath}: "), manager.saveError)
    }

    @Test
    fun OpenPrefab_UnreadableFile_ReportsAndOpensNothing() {
        file.parentFile.mkdirs()
        file.writeText("not json")

        assertEquals(null, manager.openPrefab(file))
        assertTrue(manager.openScenes.isEmpty())
        verify { logger.log(match { it.contains("Could not open prefab") }, LogLevel.ERROR) }
    }

    @Test
    fun SaveStage_WritesThePrefabAndUpdatesOpenInstancesKeepingOverrides(@TempDir scenes: File) {
        val (scene, instance) = sceneWithInstance(saved())
        manager.openScene(scene)
        val stage = manager.openPrefab(file).orFail()
        stage.prefabRoot.orFail().lid().transform().scale.set(0.25f)
        stage.isDirty = true

        assertTrue(manager.saveScene(stage, scenes.path))

        assertEquals(Vector3f(0.25f), service.instantiate(store.load(file)).lid().transform().scale)
        assertEquals(Vector3f(0.25f), instance.lid().transform().scale)
        assertEquals(Vector3f(5f, 0f, 0f), instance.transform().translation)
        assertTrue(scene.isDirty)
        assertFalse(stage.isDirty)
        assertFalse(File(scenes, "${stage.name}.scene").exists(), "a prefab stage must not write a scene file")
    }

    @Test
    fun SaveStage_OverridesOnRemovedChildrenAreDroppedAndReported(@TempDir scenes: File) {
        val asset = saved()
        val (scene, instance) = sceneWithInstance(asset)
        instance.lid().transform().scale.set(3f)
        service.captureOverrides(instance, asset)
        manager.openScene(scene)
        val stage = manager.openPrefab(file).orFail()
        val root = stage.prefabRoot.orFail()
        root.removeChild(root.lid())

        assertTrue(manager.saveScene(stage, scenes.path))

        assertTrue(instance.children.isEmpty())
        assertEquals(setOf(translationKey), instance.requireComponent<PrefabInstance>().overrides.keys)
        verify { logger.log(match { it.contains("dropped") && it.contains("Lid") }, LogLevel.WARN) }
    }

    @Test
    fun PrefabInstancesOf_SkipsPrefabStages() {
        val (scene, instance) = sceneWithInstance(saved())
        manager.openScene(scene)
        manager.openPrefab(file)

        assertEquals(listOf(instance), manager.prefabInstancesOf("crate"))
        assertEquals(file, manager.prefabFileOf("crate"))
    }

    @Test
    fun SaveStage_LeavesRuntimeOnlyInstancesAlone(@TempDir scenes: File) {
        val (scene, instance) = sceneWithInstance(saved())
        val scattered = service.instantiate(store.load(file)).apply { isRuntimeOnly = true }
        scattered.transform().translation.set(7f, 1f, 2f)
        instance.addChild(scattered)
        val children = scattered.children.toList()
        manager.openScene(scene)
        val stage = manager.openPrefab(file).orFail()
        stage.prefabRoot.orFail().lid().transform().scale.set(0.25f)
        stage.isDirty = true

        assertTrue(manager.saveScene(stage, scenes.path))

        assertEquals(listOf(instance), manager.prefabInstancesOf("crate"))
        assertEquals(Vector3f(0.25f), instance.lid().transform().scale)
        assertEquals(Vector3f(7f, 1f, 2f), scattered.transform().translation)
        assertEquals(children, scattered.children)
        assertSame(instance, scattered.parent, "rebuilding the instance keeps its runtime-only children")
        assertFalse(scattered.isDead)
        assertTrue(scattered.requireComponent<PrefabInstance>().overrides.isEmpty())
    }
}
