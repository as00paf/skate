package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.animation.cutscene.Cutscene
import com.pafoid.skate.engine.animation.cutscene.CutsceneKey
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

private val EVENT = CutsceneEdit.Kind.EVENT
private val CAMERA = CutsceneEdit.Kind.CAMERA

class CutsceneEditTest {

    private val empty = Cutscene("c", 4f, emptyList())

    private fun add(c: Cutscene, kind: CutsceneEdit.Kind, time: Float) = CutsceneEdit.addKey(c, kind, time)

    @Test
    fun CutsceneEdit_AddKeyCreatesOneTrackPerKindAndReusesIt() {
        val c = add(add(add(empty, EVENT, 1f), EVENT, 2f), CAMERA, 0f)
        assertEquals(listOf("Events", "Camera"), c.tracks.map { it.name })
        assertEquals(listOf(1f, 2f), c.tracks[0].keys.map { it.time })
    }

    @Test
    fun CutsceneEdit_ReplaceAndRemoveKeyTouchOnlyThatKey() {
        val c = add(add(empty, EVENT, 1f), EVENT, 2f)
        val moved = CutsceneEdit.replaceKey(c, 0, 1, CutsceneEdit.withTime(c.tracks[0].keys[1], 3f))
        assertEquals(listOf(1f, 3f), moved.tracks[0].keys.map { it.time })
        val removed = CutsceneEdit.removeKey(moved, 0, 0)
        assertEquals(listOf<CutsceneKey>(CutsceneKey.Event(3f, "")), removed.tracks[0].keys)
    }
}
