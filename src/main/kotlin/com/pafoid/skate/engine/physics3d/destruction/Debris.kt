package com.pafoid.skate.engine.physics3d.destruction

import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RenderComponent
import org.joml.Quaternionf
import org.joml.Vector3f

/** Collision layer bits of debris pieces (PHY-29 §7.3): they skip each other, and characters skip them. */
const val DEBRIS_LAYER = 1 shl 30

/** Live debris budgets per quality (§7.1): `DebrisSystem.maxActiveDebris`. */
const val DEBRIS_BUDGET_HIGH = 256
const val DEBRIS_BUDGET_MEDIUM = 192
const val DEBRIS_BUDGET_LOW = 96

/** Seconds a piece lives before it shrinks away (§7.1). */
const val DEBRIS_LIFETIME = 10f

/** Seconds a piece takes to shrink to nothing before it goes back to the pool (§6.3). */
const val DEBRIS_SHRINK_TIME = 0.4f

/** Seconds of rest after which a piece freezes (kinematic, no solver cost) until it expires (§7.1). */
const val DEBRIS_REST_TIME = 1f

/** Pieces farther than this from the camera are returned at once (§7.1), in metres. */
const val DEBRIS_CULL_DISTANCE = 60f

/** Pieces spawned per break and per fixed step (§7.1, §12); the rest spawn on later steps. */
const val DEBRIS_PIECES_PER_BREAK = 32
const val DEBRIS_PIECES_PER_STEP = 64

/** Kilograms per cubic metre for the pieces of a prop with no mass of its own (a static fence): about wood. */
const val DEBRIS_FALLBACK_DENSITY = 500f

/** No piece is lighter than this, in kilograms, so the solver stays stable with tiny splinters. */
const val DEBRIS_MIN_PIECE_MASS = 0.05f

/**
 * A shattered prop handed to the debris (PHY-29 §5.4, slice 29c): its pose and motion when it broke and the pieces to
 * spawn in its place. All in world space; the pieces' hulls and centres in [fracture] are in the model's frame and are
 * placed with [position], [rotation] and [scale].
 */
class ShatterRequest(
    /** The prop that broke (already marked broken); its name names the remains. */
    val prop: GameObject,
    /** Where anchored pieces (the remains) go: the prop's parent. */
    val parent: GameObject,
    val fracture: FractureData,
    /** The `.skfracture` reference, the pool key of its pieces. */
    val fractureRef: String,
    /** The fractured model, its mesh parts the pieces' looks; null spawns pieces without a look (tests, missing model). */
    val model: `3dModel`?,
    /** The prop's render settings (material, shadows) the pieces copy; null for the defaults. */
    val render: RenderComponent?,
    val position: Vector3f,
    val rotation: Quaternionf,
    val scale: Vector3f,
    val linearVelocity: Vector3f,
    val angularVelocity: Vector3f,
    /** The prop's mass in kilograms; 0 or less uses [DEBRIS_FALLBACK_DENSITY]. */
    val mass: Float,
    /** World point the pieces fly away from. */
    val point: Vector3f,
    /** Outward speed added to every piece, in m/s (`DestructibleComponent.breakImpulse`, N·s per kg). */
    val breakImpulse: Float,
    val collidesWithCharacters: Boolean,
)

/** Spawns the pieces of a shattered prop; the scene's `DebrisSystem` implements it. */
fun interface DebrisSpawner {
    /** Schedules [request]'s pieces (all spawn within a few fixed steps); returns how many there are. */
    fun shatter(request: ShatterRequest): Int
}

/** Debris maths, free of the ECS so it can be tested on its own. */
object DebrisMath {
    /**
     * World velocity of a piece whose centre is at [center]: the prop's [linear] velocity, plus its [angular] velocity's
     * share at that point (around [propCenter]), plus [breakImpulse] m/s away from [point] (straight up when the piece
     * is at the point).
     */
    fun pieceVelocity(
        linear: Vector3f,
        angular: Vector3f,
        propCenter: Vector3f,
        center: Vector3f,
        point: Vector3f,
        breakImpulse: Float,
        dest: Vector3f = Vector3f(),
    ): Vector3f {
        val rx = center.x - propCenter.x; val ry = center.y - propCenter.y; val rz = center.z - propCenter.z
        dest.set(
            linear.x + angular.y * rz - angular.z * ry,
            linear.y + angular.z * rx - angular.x * rz,
            linear.z + angular.x * ry - angular.y * rx,
        )
        if (breakImpulse > 0f) {
            var dx = center.x - point.x; var dy = center.y - point.y; var dz = center.z - point.z
            val length = kotlin.math.sqrt(dx * dx + dy * dy + dz * dz)
            if (length < 1e-4f) { dx = 0f; dy = 1f; dz = 0f } else { dx /= length; dy /= length; dz /= length }
            dest.add(dx * breakImpulse, dy * breakImpulse, dz * breakImpulse)
        }
        return dest
    }

    /** Mass of [piece] for a prop of [propMass] kg (or, with none, [DEBRIS_FALLBACK_DENSITY] times its scaled volume). */
    fun pieceMass(fracture: FractureData, piece: FracturePiece, propMass: Float, scale: Vector3f): Float {
        val volumeScale = kotlin.math.abs(scale.x * scale.y * scale.z)
        val mass = if (propMass > 0f) fracture.massOf(piece, propMass) else piece.volume * volumeScale * DEBRIS_FALLBACK_DENSITY
        return mass.coerceAtLeast(DEBRIS_MIN_PIECE_MASS)
    }

    /**
     * Which of [count] live pieces to evict first to make room (§7.1): settled (frozen) pieces before moving ones,
     * oldest first among settled, smallest first among moving. Returns indices in eviction order.
     */
    fun evictionOrder(count: Int, frozen: (Int) -> Boolean, spawnOrder: (Int) -> Long, volume: (Int) -> Float): List<Int> =
        (0 until count).sortedWith(
            compareBy<Int>({ if (frozen(it)) 0 else 1 })
                .thenBy { if (frozen(it)) spawnOrder(it).toDouble() else volume(it).toDouble() }
                .thenBy { spawnOrder(it) },
        )
}
