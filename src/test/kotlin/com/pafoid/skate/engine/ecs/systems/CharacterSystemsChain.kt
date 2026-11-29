package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.Scene

/**
 * Test helper (GPL-40c): the player systems in engine order (behavior adapter, on-foot locomotion, motion applier),
 * so rig tests can update characters as the engine does.
 */
class CharacterSystemsChain(cameras: CameraManager, inputSample: InputSampleSystem? = null) {
    val players = PlayerMotionSystem(cameras, inputSample)
    val locomotion = LocomotionSystem(cameras, inputSample)
    val motion = CharacterMotionSystem()

    fun init(scene: Scene): CharacterSystemsChain {
        players.init(scene)
        locomotion.init(scene)
        motion.init(scene)
        return this
    }

    fun update(dt: Float) {
        players.update(dt)
        locomotion.update(dt)
        motion.update(dt)
    }
}
