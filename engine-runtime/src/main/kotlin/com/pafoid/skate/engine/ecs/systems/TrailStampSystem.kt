package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TrailWriterComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.AnimationEvent
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.trails.TrailGround
import com.pafoid.skate.engine.gameplay.trails.TrailStampSink
import com.pafoid.skate.engine.gameplay.trails.TrailWriters
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.terrain.surface.SurfaceQueries
import org.joml.Matrix4f
import org.joml.Vector3f
import kotlin.reflect.KClass

/**
 * Runs after [PhysicsSystem] refreshed [surfaces]. A stamp lands only where a ray down from it meets a terrain within
 * the writer's contact distance, so ramps, rails and boxes over sand shield it.
 */
class TrailStampSystem(
    private val queries: ScenePhysicsQueries,
    private val surfaces: SurfaceQueries,
    events: EventSystem? = null,
) : System() {

    override val phase = SystemPhase.FIXED_UPDATE
    override val runsAfter: List<KClass<out System>> get() = listOf(PhysicsSystem::class)

    private val writers = query(TrailWriterComponent::class, Transform::class, nesting = Nesting.OUTERMOST)
    private var time = 0f
    private val feet = Vector3f()
    private val forward = Vector3f()

    init {
        // Never unsubscribed: EventSystem.unsubscribe drops every listener of the type.
        events?.subscribe<AnimationEvent> { e -> onMarker(e.gameObject, e.name) }
    }

    fun onMarker(go: GameObject, marker: String) {
        if (!isFootstep(marker)) return
        val c = go.getComponent<TrailWriterComponent>()?.takeIf { it.enabled && it.feet } ?: return
        if (go.getComponent<MountRiderComponent>()?.takeIf { it.enabled }?.mounted == true) return
        TrailWriters.footstep(c, marker, go.worldPosition, go.worldRotation.transform(Vector3f(0f, 0f, 1f)), time)
    }

    override fun fixedUpdate(fixedDt: Float) {
        if (!scene.isRunning) return
        time += fixedDt
        writers.forEach { go ->
            val c = go.getComponent<TrailWriterComponent>()?.takeIf { it.enabled } ?: return@forEach
            val scale = go.getComponent<Transform>()?.scale ?: return@forEach
            val position = go.worldPosition
            val rotation = go.worldRotation
            val m = Matrix4f().translationRotateScale(position, rotation, scale)
            val body = CharacterBodies.of(go)
            val ground = groundFor(body)
            if (c.wheels) TrailWriters.wheels(c, m, ground)
            val mounted = go.getComponent<MountRiderComponent>()?.takeIf { it.enabled }?.mounted == true
            if (c.feet && !mounted) {
                val standing = go.getComponent<GroundStateComponent>()?.isGrounded ?: true
                val heading = rotation.transform(forward.set(0f, 0f, 1f))
                TrailWriters.stride(c, feet.set(position), heading, standing, fixedDt, time)
            } else {
                c.lastFeet = null
            }
            if (c.pending.isEmpty()) return@forEach
            synchronized(surfaces) {
                if (surfaces.terrainCount == 0) c.pending.clear() else TrailWriters.flush(c, ground, sink)
            }
        }
    }

    private val sink = TrailStampSink { ax, az, bx, bz, radius, strength, kind -> surfaces.stamp(ax, az, bx, bz, radius, strength, kind) }

    private fun groundFor(body: IPhysicsBody3D?) = TrailGround { x, y, z, reach ->
        val hit = queries.raycast(Vector3f(x, y, z), Vector3f(x, y - reach, z), ALL, body) ?: return@TrailGround false
        hit.gameObject == null || hit.gameObject.getComponent<TerrainComponent>() != null
    }

    override fun init(scene: Scene) {
        super.init(scene)
        time = 0f
    }

    companion object {
        private const val ALL = -1

        fun isFootstep(marker: String): Boolean = marker.startsWith("footstep", ignoreCase = true)
    }
}
