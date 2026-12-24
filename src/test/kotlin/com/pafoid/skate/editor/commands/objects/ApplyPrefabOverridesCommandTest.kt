package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.prefab.PrefabOverrideKey
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ApplyPrefabOverridesCommandTest {
    @TempDir
    lateinit var project: File

    private val serializer by lazy { Serializer().apply { assetPaths.projectRoot = project } }
    private val service by lazy { PrefabService(serializer) }
    private val store by lazy { PrefabStore(serializer) }
    private val events = EventSystem()
    private val manager by lazy { SceneManager(mockk(relaxed = true), events, serializer, mockk(relaxed = true), mockk(relaxed = true)) }
    private val file by lazy { File(project, "Assets/Prefabs/Crate.prefab") }
    private val scaleKey = PrefabOverrideKey.of("", "Transform#0", "scale")
    private val translationKey = PrefabOverrideKey.of("", "Transform#0", "translation")

    private fun GameObject.transform() = requireComponent<Transform>()

    private class Setup(val applying: GameObject, val follower: GameObject, val keeper: GameObject, val scene: Scene)

    private fun setup(): Setup {
        val asset = service.createAsset("crate", GameObject("Crate").addComponent(Transform()))
        store.save(asset, file)
        val applying = service.instantiate(asset).also { it.transform().scale.set(2f); it.transform().translation.set(4f, 0f, 0f) }
        val follower = service.instantiate(asset)
        val keeper = service.instantiate(asset).also { it.transform().scale.set(3f) }
        val scene = Scene("Level").also { s -> listOf(applying, follower, keeper).forEach(s::addChild) }
        manager.openScene(scene)
        return Setup(applying, follower, keeper, scene)
    }

    private fun command(instance: GameObject, keys: List<String>) =
        ApplyPrefabOverridesCommand(instance, keys, manager.findPrefab("crate").orFail(), service, store, manager)

    @Test
    fun Apply_WritesThePrefabAndUpdatesEveryOpenInstance() {
        val s = setup()

        val command = command(s.applying, listOf(scaleKey))
        command.execute()

        assertTrue(command.wasSuccessful(), command.getFailureReason())
        assertEquals(Vector3f(2f), service.instantiate(store.load(file)).transform().scale)
        assertEquals(Vector3f(2f), s.applying.transform().scale)
        assertEquals(Vector3f(4f, 0f, 0f), s.applying.transform().translation)
        assertEquals(setOf(translationKey), service.liveOverrides(s.applying, store.load(file)).keys)
        assertEquals(Vector3f(2f), s.follower.transform().scale, "an instance without its own value follows the prefab")
        assertEquals(Vector3f(3f), s.keeper.transform().scale, "an instance's own override wins over the prefab")
        assertTrue(s.scene.isDirty)
    }

    @Test
    fun Undo_RestoresThePrefabFileAndEveryInstance() {
        val s = setup()
        val before = file.readText()
        val command = command(s.applying, listOf(scaleKey))
        command.execute()

        command.undo()

        assertEquals(before, file.readText())
        assertEquals(Vector3f(2f), s.applying.transform().scale)
        assertEquals(setOf(scaleKey, translationKey), service.liveOverrides(s.applying, store.load(file)).keys)
        assertEquals(Vector3f(1f), s.follower.transform().scale)
        assertEquals(Vector3f(3f), s.keeper.transform().scale)
        assertEquals(
            manager.findPrefab("crate").orFail().hash,
            store.load(file).hash,
            "the library did not see the restored file",
        )
    }

    @Test
    fun Undo_KeepsAPrefabChangedSince() {
        val s = setup()
        val command = command(s.applying, listOf(scaleKey))
        command.execute()
        val edited = file.readText() + "\n"
        file.writeText(edited)

        command.undo()

        assertEquals(edited, file.readText())
        assertEquals(Vector3f(2f), s.follower.transform().scale, "the instances still match the prefab on disk")
        assertEquals(listOf(file.name), command.keptFiles.map { it.name })
    }

    @Test
    fun ApplyAll_WritesEveryKeyAndLeavesNoOverride() {
        val s = setup()

        command(s.applying, listOf(scaleKey, translationKey)).execute()

        assertTrue(service.liveOverrides(s.applying, store.load(file)).isEmpty())
        assertEquals(Vector3f(4f, 0f, 0f), s.follower.transform().translation)
    }

    @Test
    fun IsNoOp_WhenTheKeyIsNotOverridden() {
        val s = setup()

        assertTrue(command(s.follower, listOf(scaleKey)).isNoOp)
        assertFalse(command(s.applying, listOf(scaleKey)).isNoOp)
    }

    @Test
    fun Apply_WithoutAPrefabFile_FailsAndChangesNothing() {
        val s = setup()
        val asset = manager.findPrefab("crate").orFail()
        file.delete()

        val command = ApplyPrefabOverridesCommand(s.applying, listOf(scaleKey), asset, service, store, manager)
        command.execute()

        assertFalse(command.wasSuccessful())
        assertEquals("crate", command.getFailureReason(), "EDT-140: the dialog's detail names the prefab; its message is translated")
        assertEquals(Vector3f(1f), s.follower.transform().scale)
        assertFalse(file.exists())
    }

    @Test
    fun Undo_UnwritablePrefab_ReportsTheErrorAndChangesNothing() {
        val s = setup()
        val errors = mutableListOf<EditorError>()
        events.subscribe<EditorError> { errors += it }
        val undoRedo = UndoRedoManager(events, mockk(relaxed = true))
        val command = command(s.applying, listOf(scaleKey))
        undoRedo.executeCommand(command)
        val applied = file.readText()
        assertTrue(file.setReadOnly(), "could not make the prefab read-only")
        try {
            val undone = assertDoesNotThrow<Boolean> { undoRedo.undo() }

            assertFalse(undone)
            assertTrue(command.undoFailure().orFail().contains(file.name), command.undoFailure())
            assertEquals(listOf("error.prefab_apply.title"), errors.map { it.titleKey })
            assertEquals(applied, file.readText())
            assertEquals(Vector3f(2f), s.follower.transform().scale, "instances keep the applied prefab")
            assertEquals(1, undoRedo.getUndoCount(), "a failed undo stays undoable")
            assertEquals(0, undoRedo.getRedoCount())
        } finally {
            file.setWritable(true)
        }

        assertTrue(undoRedo.undo(), "undo works once the file is writable again")
        assertEquals(Vector3f(1f), s.follower.transform().scale)
    }
}
