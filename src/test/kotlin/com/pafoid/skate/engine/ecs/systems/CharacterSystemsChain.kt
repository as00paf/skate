package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.game.player.SkateIntentSystem
import com.pafoid.skate.game.player.SkateStateSystem

/**
 * Test helper (GPL-40c-e): the player systems in engine order (respawns, the skater's intent and state systems, the
 * behavior adapter and foot IK, on-foot locomotion, motion applier, mount placement, animation requests: GPL-40f), so rig tests can update
 * characters as the engine does. The skate systems take part in the respawns, as `SkateGameplay.install` wires them.
 */
class CharacterSystemsChain(cameras: CameraManager, inputSample: InputSampleSystem? = null) {
    val respawns = RespawnSystem()
    val intents = SkateIntentSystem(cameras, inputSample)
    val skates = SkateStateSystem(cameras, inputSample)
    val players = PlayerMotionSystem(cameras, inputSample)
    val locomotion = LocomotionSystem(cameras, inputSample)
    val motion = CharacterMotionSystem()
    val mounts = MountSystem()
    val animations = CharacterAnimationSystem()

    private val all get() = listOf(respawns, intents, skates, players, locomotion, motion, mounts, animations)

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
