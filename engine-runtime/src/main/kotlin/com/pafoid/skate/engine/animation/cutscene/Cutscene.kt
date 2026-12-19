package com.pafoid.skate.engine.animation.cutscene

import org.joml.Quaternionf
import org.joml.Vector3f

sealed interface CutsceneKey {
    val time: Float
    val skippable: Boolean

    data class Camera(
        override val time: Float,
        val position: Vector3f,
        val rotation: Quaternionf,
        val fov: Float,
        override val skippable: Boolean = true,
    ) : CutsceneKey

    data class Animation(
        override val time: Float,
        val objectId: String,
        val clip: String,
        override val skippable: Boolean = true,
    ) : CutsceneKey

    data class Audio(
        override val time: Float,
        val objectId: String,
        val clip: String,
        val volume: Float = 1f,
        override val skippable: Boolean = true,
    ) : CutsceneKey

    data class Event(
        override val time: Float,
        val name: String,
        val payload: String = "",
        override val skippable: Boolean = false,
    ) : CutsceneKey
}

data class CutsceneTrack(val name: String, val keys: List<CutsceneKey>) {
    val sortedKeys: List<CutsceneKey> = keys.sortedBy { it.time }
}

data class Cutscene(
    val name: String,
    val duration: Float,
    val tracks: List<CutsceneTrack>,
    val skippable: Boolean = true,
)

interface CutsceneSink {
    fun camera(position: Vector3f, rotation: Quaternionf, fov: Float)
    fun playAnimation(objectId: String, clip: String)
    fun playAudio(objectId: String, clip: String, volume: Float)
    fun fireEvent(name: String, payload: String)
    fun finished(cutscene: Cutscene, skipped: Boolean)
}
