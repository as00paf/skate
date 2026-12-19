package com.pafoid.skate.engine.animation.cutscene

import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CutscenePlayerTest {

    private class Recorder : CutsceneSink {
        val log = mutableListOf<String>()
        var fov = 0f
        var x = 0f
        override fun camera(position: Vector3f, rotation: Quaternionf, fov: Float) {
            this.fov = fov
            x = position.x
        }
        override fun playAnimation(objectId: String, clip: String) { log += "anim:$objectId:$clip" }
        override fun playAudio(objectId: String, clip: String, volume: Float) { log += "audio:$clip" }
        override fun fireEvent(name: String, payload: String) { log += "event:$name" }
        override fun finished(cutscene: Cutscene, skipped: Boolean) { log += "done:$skipped" }
    }

    private fun cam(t: Float, x: Float, fov: Float) = CutsceneKey.Camera(t, Vector3f(x, 0f, 0f), Quaternionf(), fov)

    private fun scene(skippable: Boolean = true) = Cutscene(
        "intro",
        4f,
        listOf(
            CutsceneTrack("cam", listOf(cam(0f, 0f, 60f), cam(2f, 10f, 80f))),
            CutsceneTrack("fx", listOf(
                CutsceneKey.Animation(1f, "hero", "wave"),
                CutsceneKey.Audio(1f, "hero", "hi"),
                CutsceneKey.Event(3f, "door.open"),
            )),
        ),
        skippable,
    )

    @Test
    fun Cutscene_FiresKeysOnceInTimeOrderAndInterpolatesTheCamera() {
        val sink = Recorder()
        val player = CutscenePlayer(sink)
        player.play(scene())
        player.update(1f)
        assertEquals(5f, sink.x, 1e-4f)
        assertEquals(70f, sink.fov, 1e-4f)
        player.update(0.5f)
        assertEquals(listOf("anim:hero:wave", "audio:hi"), sink.log)
        player.update(10f)
        assertEquals(listOf("anim:hero:wave", "audio:hi", "event:door.open", "done:false"), sink.log)
        assertFalse(player.isPlaying)
    }

    @Test
    fun Cutscene_SkipFiresUnskippableKeysAndFinishesOnTheLastCameraKey() {
        val sink = Recorder()
        val player = CutscenePlayer(sink)
        player.play(scene())
        assertTrue(player.skip())
        assertEquals(listOf("event:door.open", "done:true"), sink.log)
        assertEquals(10f, sink.x, 1e-4f)
        assertFalse(player.skip())
    }

    @Test
    fun Cutscene_NonSkippableIgnoresSkip() {
        val player = CutscenePlayer(Recorder())
        player.play(scene(skippable = false))
        assertFalse(player.skip())
        assertTrue(player.isPlaying)
    }
}
