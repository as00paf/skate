package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.cutscene.Cutscene
import com.pafoid.skate.engine.animation.cutscene.CutsceneKey
import com.pafoid.skate.engine.animation.cutscene.CutsceneTrack
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CutsceneComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.CutsceneEvents
import com.pafoid.skate.engine.requireComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CutsceneSystemTest {

    private val events = EventSystem()
    private val log = mutableListOf<String>()
    private val scene = Scene("test")
    private val cameraObject = GameObject("Cam").addComponent(CameraComponent()).addComponent(Transform())
    private val component = CutsceneComponent(
        Cutscene(
            "intro",
            2f,
            listOf(
                CutsceneTrack(
                    "cam",
                    listOf(CutsceneKey.Camera(0f, x = 0f, fov = 40f), CutsceneKey.Camera(2f, x = 8f, fov = 60f)),
                ),
                CutsceneTrack("fx", listOf(CutsceneKey.Event(1f, "boom", "p"))),
            ),
        ),
        cameraName = "Cam",
    )
    private val system = CutsceneSystem(null, events, { null }) { _, _ -> log += "switch" }

    init {
        events.subscribe<CutsceneEvents.Fired> { log += "fired:${it.name}:${it.payload}" }
        events.subscribe<CutsceneEvents.Finished> { log += "finished:${it.skipped}" }
        scene.addChild(GameObject("Cutscene").addComponent(component))
        scene.addChild(cameraObject)
        system.init(scene)
        scene.isRunning = true
    }

    @Test
    fun Cutscene_PlaysFiresEventsAndFinishes() {
        component.play()
        system.update(0f)
        assertTrue(component.playing)
        system.update(1f)
        assertEquals(4f, cameraObject.requireComponent<Transform>().translation.x, 1e-4f)
        system.update(5f)
        assertFalse(component.playing)
        assertEquals(listOf("switch", "fired:boom:p", "finished:false"), log)
    }

    @Test
    fun Cutscene_SkipFinishesAtOnce() {
        component.play()
        system.update(0.1f)
        component.skip()
        system.update(0.1f)
        assertEquals(listOf("switch", "fired:boom:p", "finished:true"), log)
    }
}
