package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TrailWriterComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.AnimationEvent
import com.pafoid.skate.engine.gameplay.trails.TrailGround
import com.pafoid.skate.engine.gameplay.trails.TrailStampSink
import com.pafoid.skate.engine.gameplay.trails.TrailWriters
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.terrain.surface.SurfaceQueries
import org.joml.Vector3f
import kotlin.reflect.KClass

/**
 * Presses trails into deformable ground (GPL-50, REN-44 §4.1, §11 task 6). Each fixed step, after [PhysicsSystem]
 * refreshed [surfaces], every [TrailWriterComponent] queues its wheel contacts and automatic foot plants
 * ([TrailWriters]) and the stamps queued since the last step (footstep markers from [AnimationEvent], bail craters from
 * the game) are pressed into the terrain under them through [SurfaceQueries.stamp]. A stamp lands only where a ray
 * down from it meets a terrain within the writer's contact distance, so ramps, rails and boxes over sand shield it.
 */
class TrailStampSystem(
    private val queries: ScenePhysicsQueries,
    private val surfaces: SurfaceQueries,
    events: EventSystem? = null,
) : System() {

    override val phase = SystemPhase.FIXED_UPDATE
    override val runsAfter: List<KClass<out System>> get() = listOf(PhysicsSystem::class)

    private val writers = query(TrailWriterComponent::class, Transform::class, topLevelOnly = true)
    /** Game time of the fixed steps, for footstep markers and decay. */
    private var time = 0f
    private val feet = Vector3f()
    private val forward = Vector3f()

    init {
        // Never unsubscribed: EventSystem.unsubscribe drops every listener of the type.
        events?.subscribe<AnimationEvent> { e -> onMarker(e.gameObject, e.name) }
    }

    /** A footstep marker of [go]'s animation: plants that foot (queued for the next fixed step). */
    fun onMarker(go: GameObject, marker: String) {
        if (!isFootstep(marker)) return
        val c = go.getComponent<TrailWriterComponent>()?.takeIf { it.enabled && it.feet } ?: return
        if (go.getComponent<MountRiderComponent>()?.takeIf { it.enabled }?.mounted == true) return
        val m = go.getComponent<Transform>()?.worldMatrix ?: return
        TrailWriters.footstep(c, marker, m.getTranslation(Vector3f()), m.positiveZ(Vector3f()), time)
    }

    override fun fixedUpdate(fixedDt: Float) {
        if (!scene.isRunning) return
        time += fixedDt
        writers.forEach { go ->
            val c = go.getComponent<TrailWriterComponent>()?.takeIf { it.enabled } ?: return@forEach
            val m = go.getComponent<Transform>()?.worldMatrix ?: return@forEach
            val body = go.getComponent<RigidBody3D>()
            val ground = groundFor(body)
            if (c.wheels) TrailWriters.wheels(c, m, ground)
            val mounted = go.getComponent<MountRiderComponent>()?.takeIf { it.enabled }?.mounted == true
            if (c.feet && !mounted) {
                val standing = go.getComponent<GroundStateComponent>()?.isGrounded ?: true
                TrailWriters.stride(c, m.getTranslation(feet), m.positiveZ(forward), standing, fixedDt, time)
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

    /** Terrain under a point, ignoring the writer's own [body]. */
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

        /** Animation markers that plant a foot (the same names footstep sounds use). */
        fun isFootstep(marker: String): Boolean = marker.startsWith("footstep", ignoreCase = true)
    }
}
