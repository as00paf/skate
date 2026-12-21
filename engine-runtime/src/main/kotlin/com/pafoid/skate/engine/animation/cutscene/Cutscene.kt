package com.pafoid.skate.engine.animation.cutscene

import kotlinx.serialization.Serializable
import org.joml.Vector3f

@Serializable
sealed interface CutsceneKey {
    val time: Float
    val skippable: Boolean

    @Serializable
    data class Camera(
        override val time: Float,
        val x: Float = 0f,
        val y: Float = 0f,
        val z: Float = 0f,
        val rx: Float = 0f,
        val ry: Float = 0f,
        val rz: Float = 0f,
        val fov: Float = 45f,
        override val skippable: Boolean = true,
    ) : CutsceneKey

    @Serializable
    data class Animation(
        override val time: Float,
        val objectId: String,
        val clip: String,
        override val skippable: Boolean = true,
    ) : CutsceneKey

    @Serializable
    data class Audio(
        override val time: Float,
        val objectId: String,
        val clip: String,
        val volume: Float = 1f,
        override val skippable: Boolean = true,
    ) : CutsceneKey

    @Serializable
    data class Event(
        override val time: Float,
        val name: String,
        val payload: String = "",
        override val skippable: Boolean = false,
    ) : CutsceneKey
}

@Serializable
data class CutsceneTrack(val name: String, val keys: List<CutsceneKey>) {
    val sortedKeys: List<CutsceneKey> get() = keys.sortedBy { it.time }
}

@Serializable
data class Cutscene(
    val name: String,
    val duration: Float,
    val tracks: List<CutsceneTrack>,
    val skippable: Boolean = true,
)

interface CutsceneSink {
    /** [rotation] is Euler degrees, like Transform.rotation. */
    fun camera(position: Vector3f, rotation: Vector3f, fov: Float)
    fun playAnimation(objectId: String, clip: String)
    fun playAudio(objectId: String, clip: String, volume: Float)
    fun fireEvent(name: String, payload: String)
    fun finished(cutscene: Cutscene, skipped: Boolean)
}
