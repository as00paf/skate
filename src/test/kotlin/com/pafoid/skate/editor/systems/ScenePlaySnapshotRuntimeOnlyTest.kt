package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ScenePlaySnapshotRuntimeOnlyTest {
    @Test
    fun Selection_SurvivesRestore_WhenRuntimeOnlySiblingsComeFirst() {
        val serializer = Serializer()
        val scene = Scene("s")
        val terrain = GameObject("Terrain").also { scene.addChild(it) }
        repeat(3) { terrain.addChild(GameObject("Rock$it").apply { isRuntimeOnly = true }) }
        val sign = GameObject("Sign").also { terrain.addChild(it) }
        scene.setSelection(listOf(sign))

        val snapshot = ScenePlaySnapshot.capture(scene, serializer)
        val fresh = snapshot.decode(serializer)

        assertEquals(listOf(sign.guid), snapshot.selectionIn(fresh).map { it.guid })
    }
}
