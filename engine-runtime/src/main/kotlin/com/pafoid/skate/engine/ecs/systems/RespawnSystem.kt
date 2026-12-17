package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.events.WaterEntered
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.RespawnParticipant
import com.pafoid.skate.engine.gameplay.WaterRespawns
import com.pafoid.skate.engine.gameplay.swim.SwimBreath
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.WeakHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.reflect.KClass

/**
 * A mount left elsewhere (floating where the player fell off) stays there until recalled, and a carried one is
 * dropped at the bail. Runs before the player's movement of the frame.
 */
class RespawnSystem : System(priority = ExecutionPriority.DEFAULT) {

    override val runsBefore: List<KClass<out System>> get() = listOf(LocomotionSystem::class)

    private val players = query(PlayerController::class, IPhysicsBody3D::class, topLevelOnly = true)

    private val startPoses = WeakHashMap<PlayerController, Pose>()
    private var events: EventSystem? = null
    private val participants = CopyOnWriteArrayList<RespawnParticipant>()

    fun addParticipant(participant: RespawnParticipant) {
        participants.addIfAbsent(participant)
    }

    private class Pose(val position: Vector3f, val rotation: Quaternionf)

    /** Calling again with the same [eventSystem] does nothing (it has no per-listener unsubscribe). */
    fun listenTo(eventSystem: EventSystem) {
        if (events === eventSystem) return
        events = eventSystem
        eventSystem.subscribe<WaterEntered> { onWaterEntered(it) }
    }

    fun onWaterEntered(event: WaterEntered) {
        if (!scene.isRunning) return
        val character = event.body
        val controller = character.getComponent<PlayerController>()?.takeIf { it.enabled } ?: return
        bail(character, controller, force = false)
    }

    fun forceBail(character: GameObject): Boolean {
        if (!scene.isRunning) return false
        val controller = character.getComponent<PlayerController>()?.takeIf { it.enabled } ?: return false
        return bail(character, controller, force = true)
    }

    private fun bail(character: GameObject, controller: PlayerController, force: Boolean): Boolean =
        WaterRespawns.enter(controller, force) {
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
