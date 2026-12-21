package com.pafoid.skate.engine.gameplay.skate.player
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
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
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.reflect.KClass

object BoardSurfaceEvents {

    /** A grind slides on its trucks ([grind]); the air has no contact. */
    private val ROLLING = setOf(SkateState.IDLE, SkateState.PUSH, SkateState.RIDE, SkateState.MANUAL)

    fun rolling(state: SkateState, grounded: Boolean): Boolean = grounded && state in ROLLING

    /** Null for terrain or no object, so `AudioSystem` blends the terrain surfaces at the point. */
    fun surfaceOf(hit: PhysicsHit?): String? {
        val go = hit?.gameObject ?: return null
        if (go.getComponent<TerrainComponent>() != null) return null
        return SurfaceQueries.surfaceOfMesh(go).id
    }

    /** Not grounded unless [rolling] and something is under the board. */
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

    /**
     * A grind on the rail, ledge or coping under the board: [SurfaceContact.grindSpeed] is the board's speed along it,
     * with no roll or slide. Not grounded when nothing is under the board.
     */
    fun grind(board: GameObject, hit: PhysicsHit?, origin: Vector3f, velocity: Vector3f): SurfaceContact {
        val grounded = hit != null
        return SurfaceContact(
            body = board,
            point = Vector3f(hit?.point ?: origin),
            rollSpeed = 0f,
            grounded = grounded,
            surface = surfaceOf(hit),
            grindSpeed = if (grounded) velocity.length() else 0f,
        )
    }

    fun landed(board: GameObject, hit: PhysicsHit?, origin: Vector3f, impactSpeed: Float): SurfaceLanded =
        SurfaceLanded(board, Vector3f(hit?.point ?: origin), impactSpeed, surfaceOf(hit))
}

/**
 * Runs after [GroundProbeSystem]. Getting off the board publishes one ungrounded contact, so the roll fades at once
 * rather than after the timeout.
 */
class SkateSurfaceAudioSystem(
    private val queries: GroundQueries,
    private val events: EventSystem,
) : System() {
    override val phase = SystemPhase.FIXED_UPDATE
    override val runsAfter: List<KClass<out System>> get() = listOf(GroundProbeSystem::class)

    private val skaters = query(SkateStateComponent::class, RigidBody3D::class, nesting = Nesting.OUTERMOST)

    /** By identity. */
    private val last = IdentityHashMap<GameObject, Pair<SkateState, GameObject>>()

    override fun fixedUpdate(fixedDt: Float) {
        if (!scene.isRunning) return
        val riding = Collections.newSetFromMap(IdentityHashMap<GameObject, Boolean>())
        skaters.forEach { go ->
            val skater = SkateCharacter.of(go)?.takeIf { it.skate.enabled && it.mounted } ?: return@forEach
            val body = go.getComponent<RigidBody3D>() ?: return@forEach
            val board = findMountObject(scene, skater.rider.mountTargetName, go) ?: return@forEach
            val origin = board.worldPosition
            riding += go
            val from = Vector3f(origin).add(0f, PROBE_UP, 0f)
            val to = Vector3f(origin).sub(0f, PROBE_DOWN, 0f)
            val state = skater.skate.state
            val grinding = state == SkateState.GRIND
            val hit = queries.raycast(from, to, body.collisionMask, body)
                ?: if (grinding) queries.sphereCast(GRIND_PROBE_RADIUS, from, to, body.collisionMask, body) else null
            if (last[go]?.first == SkateState.AIR && state != SkateState.AIR) {
                events.publish(BoardSurfaceEvents.landed(board, hit, origin, skater.skate.landingImpact))
            }
            val contact = if (grinding) {
                BoardSurfaceEvents.grind(board, hit, origin, body.linearVelocity)
            } else {
                val rolling = BoardSurfaceEvents.rolling(state, skater.skate.grounded)
                BoardSurfaceEvents.contact(board, hit, origin, body.linearVelocity, body.getRotation(), rolling)
            }
            events.publish(contact)
            last[go] = state to board
        }
        last.entries.removeIf { (go, entry) ->
            (go !in riding).also { gone ->
                if (gone) events.publish(SurfaceContact(entry.second, Vector3f(), 0f, grounded = false))
            }
        }
    }

    private companion object {
        /** Metres above and below the board's centre. */
        const val PROBE_UP = 0.3f
        const val PROBE_DOWN = 0.6f

        /** Metres: about half a board's width, so a grind on a thin rail off the board's centre line still finds it. */
        const val GRIND_PROBE_RADIUS = 0.12f
    }
}
