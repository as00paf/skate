package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.assets.PrefabsGenerator
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.events.WaterEntered
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.WaterRespawns
import com.pafoid.skate.engine.getComponent
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.reflect.KClass

/**
 * Water bails and respawns of players (GPL-32, GPL-40d). On PHY-16's [WaterEntered], a player whose
 * [PlayerController.waterResponse] is `BAIL` bails (its game behavior, if any, falls) and counts
 * [PlayerController.respawnIn] down; then the body moves to the first object tagged [PrefabsGenerator.SPAWN_POINT_TAG]
 * (its position and heading), or to where the player was when Play started, stops, and the on-foot and behavior
 * state reset. A ridden mount follows when [MountSystem] syncs it. Runs before the player's movement of the frame.
 */
class RespawnSystem : System(priority = ExecutionPriority.DEFAULT) {

    override val runsBefore: List<KClass<out System>> get() = listOf(PlayerMotionSystem::class, LocomotionSystem::class)

    private val players = query(PlayerController::class, RigidBody3D::class, topLevelOnly = true)

    /** Where each player was when Play started: the respawn point when the scene has no spawn point. */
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
        val controller = event.body.getComponent<PlayerController>()?.takeIf { it.enabled } ?: return
        WaterRespawns.enter(controller) { controller.behavior?.bail() ?: 0f }
    }

    override fun init(scene: Scene) {
        super.init(scene)
        startPoses.clear()
        players.forEach { go -> go.getComponent<PlayerController>()?.let(WaterRespawns::clear) }
    }

    override fun update(dt: Float) {
        if (!scene.isRunning) return
        players.forEach { go ->
            val controller = go.getComponent<PlayerController>()?.takeIf { it.enabled } ?: return@forEach
            val body = go.getComponent<RigidBody3D>() ?: return@forEach
            if (body.rawBody != null) startPoses.getOrPut(controller) { Pose(body.getWorldPosition(), body.getRotation()) }
            if (WaterRespawns.tick(controller, dt)) respawn(controller, go.getComponent<LocomotionComponent>(), body)
        }
    }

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
