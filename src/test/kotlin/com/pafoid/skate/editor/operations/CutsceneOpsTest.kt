package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.cutscene.CutsceneKey
import com.pafoid.skate.engine.animation.cutscene.CutsceneTrack
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.CutsceneComponent
import com.pafoid.skate.engine.getComponent
import io.mockk.every
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Cutscenes are authored through the generic component operations, so the CLI and MCP need nothing of their own. */
class CutsceneOpsTest {
    private val logger = LoggerService()
    private val scene = Scene("Main")
    private val director = GameObject("Director").addComponent(CutsceneComponent()).also { scene.addChild(it) }
    private val session = mockEditorSession(UndoRedoManager(EventSystem(), logger), logger).also {
        every { it.engine.sceneManager.openScenes } returns mutableListOf(scene)
        every { it.engine.sceneManager.currentScene } returns scene
        every { it.engine.serializer } returns Serializer()
    }

    @Test
    fun Cutscene_InspectorSetEditsTheTimeline() {
        scene.setSelection(listOf(director))
        val type = "com.pafoid.skate.engine.animation.cutscene.CutsceneKey.Event"
        val event = """{"type": "$type", "time": 1.0, "name": "boom"}"""
        val cutscene = """{"name": "intro", "duration": 3.0, "tracks": [{"name": "Events", "keys": [$event]}]}"""
        val fields = """{"component": "CutsceneComponent", "fields": {"autoPlay": true, "cutscene": $cutscene}}"""
        val result = EditorAutomationOps.inspectorSet.invoke(session, Json.parseToJsonElement(fields).jsonObject)
        assertTrue(result is OpResult.Ok, result.toString())
        val component = director.getComponent<CutsceneComponent>()!!
        assertTrue(component.autoPlay)
        assertEquals(3f, component.cutscene.duration)
        assertEquals(CutsceneKey.Event(1f, "boom"), component.cutscene.tracks.single().keys.single())
    }

    @Test
    fun Cutscene_RoundTripsThroughTheSceneSerializer() {
        val component = director.getComponent<CutsceneComponent>()!!
        component.cutscene = component.cutscene.copy(
            name = "c",
            tracks = listOf(CutsceneTrack("Camera", listOf(CutsceneKey.Camera(0f, x = 2f, fov = 50f)))),
        )
        val serializer = Serializer()
        val back = serializer.decode<Component>(serializer.encode<Component>(component)) as CutsceneComponent
        assertEquals(component.cutscene, back.cutscene)
    }
}
