package com.pafoid.skate.engine.gameplay.combat

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.EmissionShape
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.systems.ParticleBurstPool
import com.pafoid.skate.engine.ecs.systems.ProjectileSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.events.Exploded
import com.pafoid.skate.engine.gameplay.weapons.ImpactEffects
import com.pafoid.skate.engine.gameplay.weapons.ImpactSurface
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.render.particles.DustPreset
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Vector3f
import org.joml.Vector4f
import kotlin.reflect.KClass

/**
 * Shows each [Exploded] with [ExplosionLooks.default], scaled by the blast's radius: a burst per [ExplosionLayer] and a
 * light. Its dust is only raised near a surface, in that surface's colour. A blast with a prefab shows that instead. At
 * most [maxLive] built-in explosions at once; one past that shows nothing.
 *
 * What explosions are drawn with is loaded when play starts in a scene with a weapon holder or an explosive prop.
 */
class ExplosionEffectsSystem(
    events: EventSystem,
    private val surfaces: ImpactSurface = ImpactSurface(),
    private val weapons: () -> List<WeaponDefinition> = { emptyList() },
    spawn: (String) -> GameObject? = { null },
    private val maxLive: Int = MAX_LIVE,
    private val queries: () -> ScenePhysicsQueries?,
) : System() {
    override val runsInEditMode: Boolean get() = true

    override val runsAfter: List<KClass<out System>> get() = listOf(ProjectileSystem::class)

    private class Ground(val point: Vector3f, val normal: Vector3f, val color: Vector3f)

    private val holders = query(WeaponHolderComponent::class)
    private val props = query(DestructibleComponent::class)
    private val pending = ArrayDeque<Exploded>()
    private val bursts = ParticleBurstPool("Explosion", maxLive * MAX_LAYERS)
    private val lights = BlastLights(maxLive)
    private val prefabs = BlastPrefabs(spawn)
    private var prepared: Scene? = null
    private var seed = 1

    init {
        events.subscribe<Exploded> { pending += it }
    }

    override fun init(scene: Scene) {
        super.init(scene)
        dropAll()
    }

    override fun update(dt: Float) {
        if (!bursts.update(scene, dt)) {
            dropAll()
            return
        }
        lights.update(dt)
        prefabs.update(dt)
        if (prepared !== scene && canExplode()) prepare()
        while (true) show(pending.removeFirstOrNull() ?: break)
    }

    private fun dropAll() {
        pending.clear()
        lights.dropAll()
        prefabs.dropAll()
    }

    private fun canExplode(): Boolean = holders.entities.isNotEmpty() ||
        props.entities.any { it.getComponent<DestructibleComponent>()?.explodes == true }

    /** Drivers finish compiling a program at its first draw with each blending: a particle of no size does it. */
    private fun prepare() {
        prepared = scene
        for (additive in listOf(false, true)) {
            val burst = bursts.acquire() ?: return
            UNSEEN.copy(additive = additive, lit = !additive).applyTo(burst.emitter, 1f, seed++)
            bursts.start(scene, burst, "prepare", Vector3f())
            burst.emitter.play()
        }
        weapons().map { it.projectile }.filter { it.splashRadius > 0f && it.blastPrefab.isNotBlank() }
            .mapTo(LinkedHashSet()) { it.blastPrefab }.forEach { prefabs.prepare(scene, it) }
    }

    private fun show(blast: Exploded) {
        if (blast.prefab.isNotBlank() && prefabs.show(scene, blast.prefab, blast.point, blast.normal)) return
        val radius = blast.radius.coerceIn(MIN_RADIUS, MAX_RADIUS)
        val ground = groundOf(blast, radius)
        val look = ExplosionLooks.default
        val layers = look.layers.filter { ground != null || !it.isDust }
        if (bursts.maxLive - bursts.liveCount < layers.size) return
        layers.forEach { burst(it, blast, radius, ground) }
        lights.flash(scene, look, Vector3f(blast.point).fma(radius * LIGHT_LIFT, blast.normal), radius)
    }

    private fun burst(layer: ExplosionLayer, blast: Exploded, radius: Float, ground: Ground?) {
        val burst = bursts.acquire() ?: return
        val emitter = burst.emitter
        layer.particlesFor(radius).applyTo(emitter, 1f, seed++, ground?.color)
        emitter.shape = EmissionShape.CONE
        emitter.shapeRadius = layer.source * radius
        emitter.coneAngle = if (ground == null) EVERY_WAY else layer.spread
        val up = ground?.normal ?: WORLD_UP
        val source = if (layer.isDust && ground != null) ground.point else blast.point
        val lift = if (ground == null) 0f else layer.lift * radius
        bursts.start(scene, burst, layer.name, Vector3f(source).fma(lift, up), up)
        emitter.play()
    }

    /** The surface behind the blast, or under a prop that went off above it. */
    private fun groundOf(blast: Exploded, radius: Float): Ground? {
        val from = Vector3f(blast.point).fma(OFF_SURFACE, blast.normal)
        val to = Vector3f(blast.point).fma(-radius * GROUND_REACH, blast.normal)
        val hit = queries()?.raycastAll(from, to)?.firstOrNull(::isGround) ?: return null
        val color = ImpactEffects.of(surfaces.of(hit)).particles.startColor
        return Ground(Vector3f(hit.point), Vector3f(hit.normal), Vector3f(color.x, color.y, color.z))
    }

    private fun isGround(hit: PhysicsHit): Boolean = hit.normal.lengthSquared() > 0f &&
        !Combat.isCharacter(hit.gameObject) && !Exposure.isLoose(hit.gameObject?.getComponent<RigidBody3D>())

    override fun destroy() {
        bursts.destroy()
        lights.dropAll()
        prefabs.dropAll()
        prepared = null
        super.destroy()
    }

    companion object {
        const val MAX_LIVE = 8
        private const val MAX_LAYERS = 6

        /** Metres. */
        private const val MIN_RADIUS = 0.5f
        private const val MAX_RADIUS = 20f
        private const val OFF_SURFACE = 0.1f

        /** Shares of the blast's radius. */
        private const val GROUND_REACH = 0.4f
        private const val LIGHT_LIFT = 0.2f
        private const val EVERY_WAY = 180f

        private val UNSEEN = DustPreset(
            count = 1, speedMin = 0f, speedMax = 0f, lifetimeMin = 0.2f, lifetimeMax = 0.2f, startSize = 0f,
            endSize = 0f, gravity = 0f, startColor = Vector4f(1f), endColor = Vector4f(1f),
        )
    }
}
