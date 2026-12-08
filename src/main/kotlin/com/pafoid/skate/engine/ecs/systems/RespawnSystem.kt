package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.gameplay.swim.SwimBreath
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.events.WaterEntered
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.RespawnParticipant
import com.pafoid.skate.engine.gameplay.WaterRespawns
import com.pafoid.skate.engine.getComponent
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.reflect.KClass

/**
 * Water bails and respawns of players (GPL-32, GPL-40d). On PHY-16's [WaterEntered], a player whose
 * [PlayerController.waterResponse] is `BAIL` bails (its game state falls, through each [RespawnParticipant]) and counts
 * [PlayerController.respawnIn] down; then the body moves to the first object tagged [PrefabsGenerator.SPAWN_POINT_TAG]
 * (its position and heading), or to where the player was when Play started, stops, and the on-foot and game
 * state reset. A ridden mount follows when [MountSystem] syncs it; a mount left elsewhere (floating where the player
 * fell off) stays there until recalled, and a carried one is dropped at the bail (GPL-71). Runs before the player's movement of the frame.
 */
class RespawnSystem : System(priority = ExecutionPriority.DEFAULT) {

    override val runsBefore: List<KClass<out System>> get() = listOf(LocomotionSystem::class)

    private val players = query(PlayerController::class, IPhysicsBody3D::class, topLevelOnly = true)

    /** Where each player was when Play started: the respawn point when the scene has no spawn point. */
    private val startPoses = java.util.WeakHashMap<PlayerController, Pose>()
    private var events: EventSystem? = null
    private val participants = java.util.concurrent.CopyOnWriteArrayList<RespawnParticipant>()

    /** Adds a game system that bails and resets its characters with the respawns (GPL-40e). Adding it again does nothing. */
    fun addParticipant(participant: RespawnParticipant) {
        participants.addIfAbsent(participant)
    }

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
        val character = event.body
        val controller = character.getComponent<PlayerController>()?.takeIf { it.enabled } ?: return
        bail(character, controller, force = false)
    }

    /**
     * Bails [character] whatever its water response, then respawns it (a swimmer out of breath, GPL-68); nothing when
     * it is bailing already or not a player. True when a respawn is now pending.
     */
    fun forceBail(character: GameObject): Boolean {
        if (!scene.isRunning) return false
        val controller = character.getComponent<PlayerController>()?.takeIf { it.enabled } ?: return false
        return bail(character, controller, force = true)
    }

    private fun bail(character: GameObject, controller: PlayerController, force: Boolean): Boolean =
        WaterRespawns.enter(controller, force) {
            // GPL-71: a bail drops a carried mount where the player is.
            MountCarry.drop(character)
            participants.fold(0f) { wait, p -> maxOf(wait, p.bail(character)) }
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
            val body = CharacterBodies.of(go) ?: return@forEach
            if (CharacterBodies.inWorld(body)) startPoses.getOrPut(controller) { Pose(body.getWorldPosition(), body.getRotation()) }
            if (WaterRespawns.tick(controller, dt)) respawn(go, controller, go.getComponent<LocomotionComponent>(), body)
        }
    }

    private fun respawn(go: GameObject, controller: PlayerController, locomotion: LocomotionComponent?, body: IPhysicsBody3D) {
        val spawn = scene.findFirstByTag(PrefabsGenerator.SPAWN_POINT_TAG)?.getComponent<Transform>()
        val start = startPoses[controller]
        val position = spawn?.worldMatrix?.getTranslation(Vector3f()) ?: start?.position ?: return
        val rotation = spawn?.let { Quaternionf().rotateY(MotionMath.yawOfRotation(it.worldMatrix.getNormalizedRotation(Quaternionf()))) }
            ?: start?.rotation ?: Quaternionf()
        CharacterBodies.place(body, position, rotation, Vector3f(), stop = true)
        locomotion?.reset()
        go.getComponent<SwimComponent>()?.let(SwimBreath::refill) // GPL-68: breath is full again
        participants.forEach { it.respawned(go) }
    }
}
