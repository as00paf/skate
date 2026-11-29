package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.Scene

/**
 * Test helper (GPL-40c, d): the player systems in engine order (respawns, behavior adapter, on-foot locomotion, motion
 * applier, mount placement), so rig tests can update characters as the engine does.
 */
class CharacterSystemsChain(cameras: CameraManager, inputSample: InputSampleSystem? = null) {
    val respawns = RespawnSystem()
    val players = PlayerMotionSystem(cameras, inputSample)
    val locomotion = LocomotionSystem(cameras, inputSample)
    val motion = CharacterMotionSystem()
    val mounts = MountSystem()

    fun init(scene: Scene): CharacterSystemsChain {
        respawns.init(scene)
        players.init(scene)
        locomotion.init(scene)
        motion.init(scene)
        mounts.init(scene)
        return this
    }

    fun update(dt: Float) {
        respawns.update(dt)
        players.update(dt)
        locomotion.update(dt)
        motion.update(dt)
        mounts.update(dt)
    }
}
