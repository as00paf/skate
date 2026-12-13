package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.game.player.SkateIntentSystem
import com.pafoid.skate.game.player.SkateStateSystem

class CharacterSystemsChain(cameras: CameraManager, inputSample: InputSampleSystem? = null) {
    val respawns = RespawnSystem()
    val intents = SkateIntentSystem(cameras, inputSample)
    val skates = SkateStateSystem(cameras, inputSample)
    val locomotion = LocomotionSystem(cameras, inputSample)
    val motion = CharacterMotionSystem()
    val mounts = MountSystem()
    val animations = CharacterAnimationSystem()

    private val all get() = listOf(respawns, intents, skates, locomotion, motion, mounts, animations)

    init {
        respawns.addParticipant(skates)
    }

    fun init(scene: Scene): CharacterSystemsChain {
        all.forEach { it.init(scene) }
        return this
    }

    fun update(dt: Float) {
        all.forEach { it.update(dt) }
    }
}
