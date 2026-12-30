package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.StreamingFocus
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
import com.pafoid.skate.engine.terrain.surface.MeshTrails
import com.pafoid.skate.engine.terrain.surface.SurfaceQueries
import com.pafoid.skate.engine.terrain.surface.TrailDecay
import org.joml.Matrix4f
import org.joml.Vector3f
import kotlin.reflect.KClass

/**
 * Runs after [PhysicsSystem] refreshed [surfaces]. A stamp lands only where a ray down from it meets a terrain, or a
 * mesh that takes trails, within the writer's contact distance: ramps, rails and boxes over sand shield it.
 */
class TrailStampSystem(
    private val queries: ScenePhysicsQueries,
    private val surfaces: SurfaceQueries,
    events: EventSystem? = null,
) : System() {

    override val phase = SystemPhase.FIXED_UPDATE
    override val runsAfter: List<KClass<out System>> get() = listOf(PhysicsSystem::class)

    private val writers = query(TrailWriterComponent::class, Transform::class, nesting = Nesting.OUTERMOST)
    private val focusEntities = query(StreamingFocus::class)
    private var foci = FloatArray(16)
    private var focusCount = 0
    private var time = 0f
    private val feet = Vector3f()
    private val forward = Vector3f()

    init {
        events?.subscribe<AnimationEvent> { e -> onMarker(e.gameObject, e.name) }
    }

    fun onMarker(go: GameObject, marker: String) {
        if (!isFootstep(marker)) return
        val c = go.getComponent<TrailWriterComponent>()?.takeIf { it.enabled && it.feet } ?: return
        if (go.getComponent<MountRiderComponent>()?.takeIf { it.enabled }?.mounted == true) return
        TrailWriters.footstep(c, marker, go.worldPosition, go.worldRotation.transform(Vector3f(0f, 0f, 1f)), time)
    }

    override fun fixedUpdate(fixedDt: Float) {
        time += fixedDt
        writers.forEach { go -> write(go, fixedDt) }
        updateMeshTrails(fixedDt)
    }

    private fun write(go: GameObject, fixedDt: Float) {
        val c = go.getComponent<TrailWriterComponent>()?.takeIf { it.enabled } ?: return
        val scale = go.getComponent<Transform>()?.scale ?: return
        val position = go.worldPosition
        val rotation = go.worldRotation
        val m = Matrix4f().translationRotateScale(position, rotation, scale)
        val ground = groundFor(CharacterBodies.of(go))
        if (c.wheels) TrailWriters.wheels(c, m, ground)
        val mounted = go.getComponent<MountRiderComponent>()?.takeIf { it.enabled }?.mounted == true
        if (c.feet && !mounted) {
            val standing = go.getComponent<GroundStateComponent>()?.isGrounded ?: true
            val heading = rotation.transform(forward.set(0f, 0f, 1f))
            TrailWriters.stride(c, feet.set(position), heading, standing, fixedDt, time)
        } else {
            c.lastFeet = null
        }
        if (c.pending.isNotEmpty()) synchronized(surfaces) { TrailWriters.flush(c, ground) }
    }

    /** Over budget, the trails near a writer or a streaming focus go last. */
    private fun updateMeshTrails(dt: Float) {
        val trails = scene.meshTrails
        val decay = scene.getComponent<EnvironmentComponent>()?.trailDecay ?: TrailDecay.SURFACE
        trails.update(dt, decay)
        if (!trails.overBudget) return
        focusCount = 0
        writers.forEach(::addFocus)
        focusEntities.forEach(::addFocus)
        trails.enforceBudget(foci, focusCount)
    }

    private fun addFocus(go: GameObject) {
        if (2 * focusCount + 2 > foci.size) foci = foci.copyOf(foci.size * 2)
        val at = go.worldPosition
        foci[2 * focusCount] = at.x
        foci[2 * focusCount + 1] = at.z
        focusCount++
    }

    private val terrainSink = TrailStampSink { ax, az, bx, bz, radius, strength, kind ->
        surfaces.stamp(ax, az, bx, bz, radius, strength, kind)
    }

    private fun groundFor(body: IPhysicsBody3D?) = TrailGround { x, y, z, reach ->
        val hit = queries.raycast(Vector3f(x, y, z), Vector3f(x, y - reach, z), ALL, body) ?: return@TrailGround null
        val go = hit.gameObject
        if (go == null || go.getComponent<TerrainComponent>() != null) return@TrailGround terrainSink
        if (!MeshTrails.asks(go)) return@TrailGround null
        scene.meshTrails.sinkOn(synchronized(surfaces) { surfaces.surfaceOf(hit) })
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
