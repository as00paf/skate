package com.pafoid.skate.game.player

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.GroundProbeSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.ecs.systems.findMountObject
import com.pafoid.skate.engine.events.SurfaceContact
import com.pafoid.skate.engine.events.SurfaceLanded
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.terrain.surface.SurfaceQueries
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.reflect.KClass

/**
 * The board's surface sound events (GPL-52, for AUD-19's `AudioSystem`). Pure: the hit under the board and the skater's
 * motion in, events out.
 */
object BoardSurfaceEvents {

    /** States in which the wheels roll on the ground (a grind slides on its trucks, the air has no contact). */
    private val ROLLING = setOf(SkateState.IDLE, SkateState.PUSH, SkateState.RIDE, SkateState.MANUAL)

    /** Whether the wheels roll in [state] while [grounded]. */
    fun rolling(state: SkateState, grounded: Boolean): Boolean = grounded && state in ROLLING

    /**
     * The surface id of [hit] for a mesh (its material's surface, `SurfaceQueries.surfaceOfMesh`); null for terrain or
     * no object, so `AudioSystem` blends the terrain surfaces at the point.
     */
    fun surfaceOf(hit: PhysicsHit?): String? {
        val go = hit?.gameObject ?: return null
        if (go.getComponent<TerrainComponent>() != null) return null
        return SurfaceQueries.surfaceOfMesh(go).id
    }

    /**
     * The wheel contact of [board] this step: [velocity] split along [heading] (roll) and across it (slide), at the
     * [hit] point (else [origin]); not grounded unless [rolling] and something is under the board.
     */
    fun contact(board: GameObject, hit: PhysicsHit?, origin: Vector3f, velocity: Vector3f, heading: Quaternionf, rolling: Boolean): SurfaceContact {
        val forward = heading.transform(Vector3f(0f, 0f, 1f))
        val right = heading.transform(Vector3f(1f, 0f, 0f))
        val grounded = rolling && hit != null
        return SurfaceContact(
            body = board,
            point = Vector3f(hit?.point ?: origin),
            rollSpeed = if (grounded) abs(velocity.x * forward.x + velocity.z * forward.z) else 0f,
            slideSpeed = if (grounded) abs(velocity.x * right.x + velocity.z * right.z) else 0f,
            grounded = grounded,
            surface = surfaceOf(hit),
        )
    }

    /** [board] touched down at the [hit] point (else [origin]) at [impactSpeed] m/s. */
    fun landed(board: GameObject, hit: PhysicsHit?, origin: Vector3f, impactSpeed: Float): SurfaceLanded =
        SurfaceLanded(board, Vector3f(hit?.point ?: origin), impactSpeed, surfaceOf(hit))
}

/**
 * Publishes the board's surface sounds (GPL-52, AUD-19) every fixed step, after [GroundProbeSystem]: for each skater
 * riding its board, a [SurfaceContact] for the board (roll and slide speeds, the surface under it) and, on the step it
 * leaves the AIR state (a landing, a grind lock or a bail), a [SurfaceLanded] with its fall speed. Getting off the board publishes one ungrounded contact,
 * so the roll fades at once.
 */
class SkateSurfaceAudioSystem(
    private val queries: GroundQueries,
    private val events: EventSystem,
) : System() {
    override val phase = SystemPhase.FIXED_UPDATE
    override val runsAfter: List<KClass<out System>> get() = listOf(GroundProbeSystem::class)

    private val skaters = query(SkateStateComponent::class, RigidBody3D::class, topLevelOnly = true)

    /** Each riding skater's state at the last step and its board, by identity. */
    private val last = IdentityHashMap<GameObject, Pair<SkateState, GameObject>>()

    override fun fixedUpdate(fixedDt: Float) {
        if (!scene.isRunning) return
        val riding = java.util.Collections.newSetFromMap(IdentityHashMap<GameObject, Boolean>())
        skaters.forEach { go ->
            val skater = SkateCharacter.of(go)?.takeIf { it.skate.enabled && it.mounted } ?: return@forEach
            val body = go.getComponent<RigidBody3D>() ?: return@forEach
            val board = findMountObject(scene, skater.rider.mountTargetName, go) ?: return@forEach
            val origin = board.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) ?: return@forEach
            riding += go
            val hit = queries.raycast(Vector3f(origin).add(0f, PROBE_UP, 0f), Vector3f(origin).sub(0f, PROBE_DOWN, 0f), body.collisionMask, body)
            val state = skater.skate.state
            if (last[go]?.first == SkateState.AIR && state != SkateState.AIR) {
                events.publish(BoardSurfaceEvents.landed(board, hit, origin, skater.skate.landingImpact))
            }
            val rolling = BoardSurfaceEvents.rolling(state, skater.skate.grounded)
            events.publish(BoardSurfaceEvents.contact(board, hit, origin, body.linearVelocity, body.getRotation(), rolling))
            last[go] = state to board
        }
        // Off the board (or gone): one ungrounded contact fades the roll now rather than after the timeout.
        last.entries.removeIf { (go, entry) ->
            (go !in riding).also { gone ->
                if (gone) events.publish(SurfaceContact(entry.second, Vector3f(), 0f, grounded = false))
            }
        }
    }

    private companion object {
        /** The probe starts this far above the board's centre and ends this far below it (m). */
        const val PROBE_UP = 0.3f
        const val PROBE_DOWN = 0.6f
    }
}
