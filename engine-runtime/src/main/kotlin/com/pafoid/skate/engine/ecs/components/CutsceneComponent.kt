package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.animation.cutscene.Cutscene
import com.pafoid.skate.engine.animation.cutscene.CutsceneActions
import com.pafoid.skate.engine.input.InputActionRef
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.jvm.Transient as JvmTransient

@Serializable
class CutsceneComponent(
    var cutscene: Cutscene = Cutscene("Cutscene", 5f, emptyList()),
    @GameObjectRef var cameraName: String = "",
    var autoPlay: Boolean = false,
    @InputActionRef var playActionId: String = "",
    @InputActionRef var skipActionId: String = CutsceneActions.SKIP,
) : Component() {
    /** True while the cutscene plays; scripts read it to hold gameplay input. */
    @Transient
    @JvmTransient
    var playing = false
        internal set

    @Transient
    @JvmTransient
    var time = 0f
        internal set

    @Transient
    @JvmTransient
    internal var playRequested = false

    @Transient
    @JvmTransient
    internal var skipRequested = false

    @Transient
    @JvmTransient
    internal var autoPlayed = false

    fun play() {
        playRequested = true
    }

    fun skip() {
        skipRequested = true
    }
}
