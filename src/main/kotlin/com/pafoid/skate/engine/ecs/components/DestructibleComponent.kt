package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.assets.project.AssetFolder
import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import org.joml.Vector3f

/** What happens to a [DestructibleComponent] prop when it breaks (`docs/design/PHY-29.md` §5.4). */
enum class DestructionMode {
    /** The object disappears; effects still play through `Fractured`. */
    REMOVE,

    /** The object is replaced by [DestructibleComponent.brokenPrefab] at the same place, with its velocities. */
    SWAP,

    /** The object shatters into physical pieces (slice 29c; until then it breaks like [REMOVE]). */
    SHATTER,
}

/** Where a [DestructionMode.SHATTER] prop's pieces come from (§4.1, §6.4). */
enum class FractureSource {
    /** [DestructibleComponent.fracture] when set, runtime fracture otherwise. */
    AUTO,
    PREFRACTURED,
    RUNTIME,
}

/**
 * A prop that takes damage and breaks (PHY-29, `docs/design/PHY-29.md` §4.1). Plain data: `DestructionSystem` applies
 * impact and API damage, queues the break and publishes `DestructibleDamaged` and `Fractured`.
 *
 * Impact damage is `max(0, J − impactThreshold) × impactDamagePerNs`, where `J` is the backend-neutral contact impulse
 * (`Collision.impulse`, reduced mass × closing speed). With the defaults a 70 kg skater at 6 m/s (≈ 420 N·s) breaks a
 * prop, a 20 kg crate thrown at 5 m/s (100 N·s) does not.
 */
@Serializable
data class DestructibleComponent(
    var mode: DestructionMode = DestructionMode.SHATTER,
    /** Own hit points, used while the object has no `HealthComponent` (§5.3). */
    @field:Range(min = 0.0, step = 1.0) var integrity: Float = 100f,
    /** Impacts below this impulse (N·s) do nothing. */
    @field:Range(min = 0.0, step = 1.0) var impactThreshold: Float = 150f,
    /** Damage per N·s above [impactThreshold]. */
    @field:Range(min = 0.0, step = 0.01) var impactDamagePerNs: Float = 0.5f,
    var fractureSource: FractureSource = FractureSource.AUTO,
    /** `.skfracture` asset for [DestructionMode.SHATTER] (slice 29b). */
    @field:AssetRef(AssetFolder.MODELS, endsWith = ".skfracture") var fracture: String = "",
    /** Upper bound on runtime pieces, 4–16 (§6.4.3). */
    @field:Range(min = 4.0, max = 16.0, step = 1.0) var maxRuntimePieces: Int = 12,
    /** Prefab path or GUID for [DestructionMode.SWAP]. */
    @field:AssetRef(AssetFolder.PREFABS) var brokenPrefab: String = "",
    /** Outward push of the pieces from the break point, in N·s per kg. */
    @field:Range(min = 0.0, step = 0.1) var breakImpulse: Float = 2f,
    /** Key for break sounds and dust (§8), a free string like damage types. */
    var surface: String = "wood",
    /** Small pieces don't trip characters unless this is on (§7.3). */
    var debrisCollidesWithCharacters: Boolean = false,
    /**
     * Radius (m) of the explosion the prop sets off when it breaks (PHY-56, an explosive barrel): 0 for none. It goes
     * through `DestructionService.explode` at the prop's centre with [explosionDamage] and [explosionImpulse].
     */
    @field:Range(min = 0.0, step = 0.1) var explosionRadius: Float = 0f,
    /** Damage at the centre of the explosion, falling off to 0 at [explosionRadius]. */
    @field:Range(min = 0.0, step = 1.0) var explosionDamage: Float = 0f,
    /** Push (N·s) given to bodies at the centre of the explosion, falling off to 0 at [explosionRadius]. */
    @field:Range(min = 0.0, step = 10.0) var explosionImpulse: Float = 0f,
    /** The prop is already broken (saved and replicated, §9, §10). */
    var broken: Boolean = false,
    /** Runtime fracture seed (§6.4.5); saved with [broken]. */
    var fractureSeed: Long = 0L,
    /** Quantized impact point in the prop's frame that rebuilds the runtime base piece (§6.4.5). */
    @Contextual
    val fracturePoint: Vector3f = Vector3f(),
    /** 0 for an authored prop; a runtime piece is one deeper than the prop it came from (§6.4.6). */
    @field:Range(min = 0.0, step = 1.0) var fractureDepth: Int = 0,
) : Component() {

    override fun reset() {
        mode = DestructionMode.SHATTER
        integrity = 100f
        impactThreshold = 150f
        impactDamagePerNs = 0.5f
        fractureSource = FractureSource.AUTO
        fracture = ""
        maxRuntimePieces = 12
        brokenPrefab = ""
        breakImpulse = 2f
        surface = "wood"
        debrisCollidesWithCharacters = false
        explosionRadius = 0f
        explosionDamage = 0f
        explosionImpulse = 0f
        broken = false
        fractureSeed = 0L
        fracturePoint.zero()
        fractureDepth = 0
    }

    /** True when breaking sets off an explosion (a radius and something to deal). */
    val explodes: Boolean
        get() = explosionRadius.isFinite() && explosionRadius > 0f &&
            ((explosionDamage.isFinite() && explosionDamage > 0f) || (explosionImpulse.isFinite() && explosionImpulse > 0f))

    /** Damage an impact of [impulse] N·s deals (0 below [impactThreshold]). */
    fun impactDamage(impulse: Float): Float =
        if (impulse.isFinite()) (impulse - impactThreshold).coerceAtLeast(0f) * impactDamagePerNs else 0f
}
