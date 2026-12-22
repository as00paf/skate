package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.Scene

class CharacterSystemsChain(cameras: CameraManager, inputSample: InputSampleSystem? = null) {
    val respawns = RespawnSystem()
    val intents = SkateIntentSystem(cameras, inputSample)
    val skates = SkateStateSystem(cameras, inputSample)
    val locomotion = LocomotionSystem(cameras, inputSample)
    val motion = CharacterMotionSystem()
    val mounts = MountSystem()
    val animations = CharacterAnimationSystem()

    /** The chain's systems in update order, to register them in a SystemManager. */
    val systems: List<System> get() = listOf(respawns, intents, skates, locomotion, motion, mounts, animations)

    init {
        respawns.addParticipant(skates)
    }

    fun init(scene: Scene): CharacterSystemsChain {
        systems.forEach { it.init(scene) }
        return this
    }

    fun update(dt: Float) {
        systems.forEach { it.update(dt) }
    }
}
