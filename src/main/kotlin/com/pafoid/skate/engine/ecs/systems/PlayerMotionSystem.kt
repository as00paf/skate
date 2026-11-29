package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.assets.PrefabsGenerator
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.WaterEntered
import com.pafoid.skate.engine.gameplay.WaterRespawns
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.gameplay.WalksWithLocomotion
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.Mountable
import com.pafoid.skate.engine.gameplay.ik.FootIkBinder
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * The player driver (GPL-40c): water bails and respawns for every player, foot IK, and, for a player with a game
 * behavior (the skater until GPL-40e), the behavior adapter: it feeds the [InputStateComponent] (filled by
 * [InputSampleSystem]) to the behavior and writes the returned motion as the player's `MotionIntent`, which
 * [CharacterMotionSystem] applies. Players without a behavior walk through [LocomotionSystem]. Behaviors read their
 * actions from the input component; the contexts they ask for are held through [inputSample] (none without it).
 */
class PlayerMotionSystem(
    private val cameraManager: CameraManager,
    private val inputSample: InputSampleSystem? = null,
) : System(priority = ExecutionPriority.DEFAULT) {

    private val footBinders = java.util.WeakHashMap<PlayerController, FootIkBinder>()

    private val players = query(PlayerController::class, GroundStateComponent::class, IPhysicsBody3D::class, topLevelOnly = true)

    /** Pending water bails (GPL-32) and where each player was when Play started, the fallback respawn point. */
    private val waterRespawns = WaterRespawns()
    private val startPoses = java.util.WeakHashMap<PlayerController, Pose>()
    private var events: EventSystem? = null

    private class Pose(val position: Vector3f, val rotation: Quaternionf)

    /**
     * Reacts to PHY-16's [WaterEntered] with each player's [PlayerController.waterResponse]. Call once per engine;
     * calling again with the same [eventSystem] does nothing (it has no per-listener unsubscribe).
     */
    fun listenTo(eventSystem: EventSystem) {
        if (events === eventSystem) return
        events = eventSystem
        eventSystem.subscribe<WaterEntered> { onWaterEntered(it) }
    }

    /** Starts [event]'s player's bail when its policy asks for one; the respawn happens in [update]. */
    fun onWaterEntered(event: WaterEntered) {
        if (!scene.isRunning) return
        event.body.getComponent<PlayerController>()?.let(waterRespawns::enter)
    }

    override fun init(scene: Scene) {
        super.init(scene)
        waterRespawns.clear()
        startPoses.clear()
    }

    override fun update(dt: Float) {
        if (!scene.isRunning) return
        players.forEach { go ->
            val controller = go.getComponent<PlayerController>()?.takeIf { it.enabled } ?: return@forEach
            val body = go.getComponent<RigidBody3D>() ?: return@forEach
            val groundState = go.getComponent<GroundStateComponent>() ?: return@forEach
            val locomotion = go.getComponent<LocomotionComponent>()
            val behavior = controller.behavior
            // A walking behavior uses the entity's own on-foot tuning and state (GPL-40c).
            if (behavior is WalksWithLocomotion && locomotion != null && behavior.locomotion !== locomotion) behavior.locomotion = locomotion

            if (body.rawBody != null) startPoses.getOrPut(controller) { Pose(body.getWorldPosition(), body.getRotation()) }
            if (waterRespawns.tick(controller, dt)) respawn(controller, locomotion, body)

            val mountable = behavior as? Mountable
            if (behavior != null) {
                val inputState = go.getComponent<InputStateComponent>() ?: return@forEach
                val mount = mountable?.let { findMountObject(scene, it.mountTargetName, go)?.getComponent<RigidBody3D>() }
                val input = CharacterInputs.build(
                    inputState, groundState, body, cameraManager.camera, inputSample, mountable,
                    mountDistance = mount?.getWorldPosition()?.distance(body.getWorldPosition()) ?: Float.NaN,
                )
                val motion = behavior.update(input, dt)
                CharacterInputs.intentOf(go).set(motion)
                controller.state = CharacterAnimationDriver.drive(behavior, motion, controller.state, go.getComponent<Animator>())
            }

            go.getComponent<Animator>()?.let { animator ->
                val footIk = footBinders.getOrPut(controller) { FootIkBinder(controller.footIk) }
                val riding = mountable?.mounted == true
                footIk.update(animator.ik, controller.footTargets, controller.footIk.enabled && groundState.ground.standing && !riding, dt, go.getComponent<SkeletonComponent>()?.pose?.skeleton)
            }
        }
    }

    /**
     * Moves [body] to the first object tagged [PrefabsGenerator.SPAWN_POINT_TAG] (its position and heading), or to
     * where the player was when Play started, stops it and resets the behavior and on-foot state. A ridden mount
     * follows when [CharacterMotionSystem] syncs it.
     */
    private fun respawn(controller: PlayerController, locomotion: LocomotionComponent?, body: RigidBody3D) {
        val spawn = scene.findFirstByTag(PrefabsGenerator.SPAWN_POINT_TAG)?.getComponent<Transform>()
        val start = startPoses[controller]
        val position = spawn?.worldMatrix?.getTranslation(Vector3f()) ?: start?.position ?: return
        val rotation = spawn?.let { Quaternionf().rotateY(MotionMath.yawOfRotation(it.worldMatrix.getNormalizedRotation(Quaternionf()))) }
            ?: start?.rotation ?: Quaternionf()
        body.rawBody?.setLocation(position)
        body.setRotation(rotation)
        body.linearVelocity = Vector3f()
        body.angularVelocity = Vector3f()
        locomotion?.reset()
        controller.behavior?.respawn()
    }
}
