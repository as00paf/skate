package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.prefab.PrefabOverrideKey
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** ECS-28: reverting one override of a prefab instance, undone and redone. */
class RevertPrefabOverrideCommandTest {
    private val service = PrefabService(Serializer())
    private val asset = service.createAsset("crate", GameObject("Crate").addComponent(Transform(scale = Vector3f(1f))))
    private val scaleKey = PrefabOverrideKey.of("", "Transform#0", "scale")
    private val translationKey = PrefabOverrideKey.of("", "Transform#0", "translation")

    private val resolved = mutableListOf<GameObject>()

    private fun GameObject.transform() = getComponent<Transform>()!!

    @Test
    fun Revert_SetsThePropertyBackAndKeepsTheOtherChanges() {
        val instance = service.instantiate(asset)
        // Both changed in the inspector, never captured as overrides.
        instance.transform().scale.set(2f)
        instance.transform().translation.set(4f, 0f, 0f)

        RevertPrefabOverrideCommand(instance, scaleKey, asset, service, resolved::add).execute()

        assertEquals(Vector3f(1f), instance.transform().scale)
        assertEquals(Vector3f(4f, 0f, 0f), instance.transform().translation)
        assertEquals(setOf(translationKey), service.liveOverrides(instance, asset).keys)
        assertEquals(listOf(instance), resolved, "the rebuilt instance's models were not loaded")
    }

    @Test
    fun Revert_UndoBringsTheOverrideBackAndRedoRevertsAgain() {
        val instance = service.instantiate(asset)
        instance.transform().scale.set(2f)
        instance.transform().translation.set(4f, 0f, 0f)
        val command = RevertPrefabOverrideCommand(instance, scaleKey, asset, service, resolved::add)

        command.execute()
        command.undo()
        assertEquals(Vector3f(2f), instance.transform().scale)
        assertEquals(Vector3f(4f, 0f, 0f), instance.transform().translation)
        assertEquals(setOf(scaleKey, translationKey), service.liveOverrides(instance, asset).keys)

        command.execute()
        assertEquals(Vector3f(1f), instance.transform().scale)
        assertEquals(Vector3f(4f, 0f, 0f), instance.transform().translation)
    }

    @Test
    fun Revert_IsANoOpWhenThePropertyFollowsThePrefab() {
        val instance = service.instantiate(asset)
        instance.transform().scale.set(2f)

        assertFalse(RevertPrefabOverrideCommand(instance, scaleKey, asset, service, resolved::add).isNoOp)
        assertTrue(RevertPrefabOverrideCommand(instance, translationKey, asset, service, resolved::add).isNoOp)
    }
}
