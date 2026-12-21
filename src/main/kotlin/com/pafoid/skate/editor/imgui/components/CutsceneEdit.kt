package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.animation.cutscene.Cutscene
import com.pafoid.skate.engine.animation.cutscene.CutsceneKey
import com.pafoid.skate.engine.animation.cutscene.CutsceneTrack

object CutsceneEdit {
    enum class Kind(val track: String) { CAMERA("Camera"), ANIMATION("Animation"), AUDIO("Audio"), EVENT("Events") }

    fun kindOf(key: CutsceneKey): Kind = when (key) {
        is CutsceneKey.Camera -> Kind.CAMERA
        is CutsceneKey.Animation -> Kind.ANIMATION
        is CutsceneKey.Audio -> Kind.AUDIO
        is CutsceneKey.Event -> Kind.EVENT
    }

    fun newKey(kind: Kind, time: Float): CutsceneKey = when (kind) {
        Kind.CAMERA -> CutsceneKey.Camera(time)
        Kind.ANIMATION -> CutsceneKey.Animation(time, "", "")
        Kind.AUDIO -> CutsceneKey.Audio(time, "", "")
        Kind.EVENT -> CutsceneKey.Event(time, "")
    }

    fun addKey(cutscene: Cutscene, kind: Kind, time: Float): Cutscene {
        val key = newKey(kind, time)
        val index = cutscene.tracks.indexOfFirst { track ->
            track.keys.any { kindOf(it) == kind } || (track.keys.isEmpty() && track.name == kind.track)
        }
        val tracks = if (index < 0) {
            cutscene.tracks + CutsceneTrack(kind.track, listOf(key))
        } else {
            cutscene.tracks.mapIndexed { i, t -> if (i == index) t.copy(keys = t.keys + key) else t }
        }
        return cutscene.copy(tracks = tracks)
    }

    fun removeKey(cutscene: Cutscene, track: Int, key: Int): Cutscene = editTrack(cutscene, track) { t ->
        t.copy(keys = t.keys.filterIndexed { k, _ -> k != key })
    }

    fun replaceKey(cutscene: Cutscene, track: Int, key: Int, new: CutsceneKey): Cutscene =
        editTrack(cutscene, track) { t -> t.copy(keys = t.keys.mapIndexed { k, old -> if (k == key) new else old }) }

    fun withTime(key: CutsceneKey, time: Float): CutsceneKey = when (key) {
        is CutsceneKey.Camera -> key.copy(time = time)
        is CutsceneKey.Animation -> key.copy(time = time)
        is CutsceneKey.Audio -> key.copy(time = time)
        is CutsceneKey.Event -> key.copy(time = time)
    }

    private fun editTrack(cutscene: Cutscene, track: Int, edit: (CutsceneTrack) -> CutsceneTrack): Cutscene =
        cutscene.copy(tracks = cutscene.tracks.mapIndexed { i, t -> if (i == track) edit(t) else t })
}
