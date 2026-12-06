package com.pafoid.skate.engine.procedural

import com.pafoid.skate.engine.procedural.noise.FastNoiseLite
import org.joml.Vector2f
import org.joml.Vector3f

/**
 * Deterministic noise sampled at world positions (REN-28 §5.2), a thin wrapper over [FastNoiseLite].
 * Same [settings] and [seed] give the same values on every run, thread and machine; nothing depends on the order
 * samples are taken in, so terrain chunks can be generated independently on workers.
 *
 * Sampling allocates nothing and is thread-safe: FastNoiseLite only reads its configuration while sampling, and the
 * domain-warp scratch position is per thread. Build fields once (per recipe change), not per sample.
 */
class NoiseField(val settings: NoiseSettings, val seed: Int) {

    init {
        val problems = settings.problems()
        require(problems.isEmpty()) { "Invalid NoiseSettings: ${problems.joinToString("; ")}" }
    }

    private val noise = FastNoiseLite(seed).apply {
        noiseType = settings.kind.toFnl()
        frequency = settings.frequency
        fractalType = settings.fractal.toFnl()
        octaves = settings.octaves
        lacunarity = settings.lacunarity
        gain = settings.gain
        weightedStrength = settings.weightedStrength
        pingPongStrength = settings.pingPongStrength
        cellularDistanceFunction = settings.cellularDistance.toFnl()
        cellularReturnType = settings.cellularReturn.toFnl()
        cellularJitter = settings.cellularJitter
        // 3D sampling with Y up: rotate so XZ slices don't show the simplex grid (FastNoiseLite's recommendation)
        rotationType3D = FastNoiseLite.RotationType3D.IMPROVE_XZ_PLANES
    }

    /** A second instance for the warp, so it has its own frequency and a seed that differs from the noise's. */
    private val warp: FastNoiseLite? = if (settings.warp == WarpKind.NONE) null else FastNoiseLite(seed xor WARP_SEED_SALT).apply {
        domainWarpType = settings.warp.toFnl()
        domainWarpAmp = settings.warpAmplitude
        frequency = settings.warpFrequency
        rotationType3D = FastNoiseLite.RotationType3D.IMPROVE_XZ_PLANES
    }

    private val scratch2 = ThreadLocal.withInitial { Vector2f() }
    private val scratch3 = ThreadLocal.withInitial { Vector3f() }

    /** Noise at world (x, z), on the ground plane: `amplitude * noise + bias`. */
    fun sample(x: Float, z: Float): Float {
        val w = warp ?: return settings.amplitude * noise.getNoise(x, z) + settings.bias
        val p = scratch2.get()
        p.x = x
        p.y = z
        w.domainWarp(p)
        return settings.amplitude * noise.getNoise(p.x, p.y) + settings.bias
    }

    /** Noise at world (x, y, z), for volumes (clouds, caves later, 3D masks). */
    fun sample(x: Float, y: Float, z: Float): Float {
        val w = warp ?: return settings.amplitude * noise.getNoise(x, y, z) + settings.bias
        val p = scratch3.get()
        p.x = x
        p.y = y
        p.z = z
        w.domainWarp(p)
        return settings.amplitude * noise.getNoise(p.x, p.y, p.z) + settings.bias
    }

    /**
     * Fills [out] with a [countX] × [countZ] grid of 2D samples starting at ([originX], [originZ]) every [step] metres,
     * row by row (index `z * countX + x`). Each value equals [sample] at that point, so neighbouring grids that share an
     * edge produce identical edge values.
     */
    fun fill(out: FloatArray, originX: Float, originZ: Float, step: Float, countX: Int, countZ: Int, offset: Int = 0) {
        require(countX >= 0 && countZ >= 0) { "Negative grid size" }
        require(offset >= 0 && offset + countX * countZ <= out.size) { "Output too small for $countX x $countZ at $offset" }
        var i = offset
        for (iz in 0 until countZ) {
            val z = originZ + iz * step
            for (ix in 0 until countX) out[i++] = sample(originX + ix * step, z)
        }
    }
}

private const val WARP_SEED_SALT = 0x5EED_A11

private fun NoiseKind.toFnl() = when (this) {
    NoiseKind.OPEN_SIMPLEX2 -> FastNoiseLite.NoiseType.OPEN_SIMPLEX2
    NoiseKind.OPEN_SIMPLEX2S -> FastNoiseLite.NoiseType.OPEN_SIMPLEX2S
    NoiseKind.CELLULAR -> FastNoiseLite.NoiseType.CELLULAR
    NoiseKind.PERLIN -> FastNoiseLite.NoiseType.PERLIN
    NoiseKind.VALUE_CUBIC -> FastNoiseLite.NoiseType.VALUE_CUBIC
    NoiseKind.VALUE -> FastNoiseLite.NoiseType.VALUE
}

private fun FractalKind.toFnl() = when (this) {
    FractalKind.NONE -> FastNoiseLite.FractalType.NONE
    FractalKind.FBM -> FastNoiseLite.FractalType.FBM
    FractalKind.RIDGED -> FastNoiseLite.FractalType.RIDGED
    FractalKind.PING_PONG -> FastNoiseLite.FractalType.PING_PONG
}

private fun CellularDistance.toFnl() = when (this) {
    CellularDistance.EUCLIDEAN -> FastNoiseLite.CellularDistanceFunction.EUCLIDEAN
    CellularDistance.EUCLIDEAN_SQ -> FastNoiseLite.CellularDistanceFunction.EUCLIDEAN_SQ
    CellularDistance.MANHATTAN -> FastNoiseLite.CellularDistanceFunction.MANHATTAN
    CellularDistance.HYBRID -> FastNoiseLite.CellularDistanceFunction.HYBRID
}

private fun CellularReturn.toFnl() = when (this) {
    CellularReturn.CELL_VALUE -> FastNoiseLite.CellularReturnType.CELL_VALUE
    CellularReturn.DISTANCE -> FastNoiseLite.CellularReturnType.DISTANCE
    CellularReturn.DISTANCE2 -> FastNoiseLite.CellularReturnType.DISTANCE2
    CellularReturn.DISTANCE2_ADD -> FastNoiseLite.CellularReturnType.DISTANCE2_ADD
    CellularReturn.DISTANCE2_SUB -> FastNoiseLite.CellularReturnType.DISTANCE2_SUB
    CellularReturn.DISTANCE2_MUL -> FastNoiseLite.CellularReturnType.DISTANCE2_MUL
    CellularReturn.DISTANCE2_DIV -> FastNoiseLite.CellularReturnType.DISTANCE2_DIV
}

private fun WarpKind.toFnl() = when (this) {
    WarpKind.NONE -> error("no warp")
    WarpKind.OPEN_SIMPLEX2 -> FastNoiseLite.DomainWarpType.OPEN_SIMPLEX2
    WarpKind.OPEN_SIMPLEX2_REDUCED -> FastNoiseLite.DomainWarpType.OPEN_SIMPLEX2_REDUCED
    WarpKind.BASIC_GRID -> FastNoiseLite.DomainWarpType.BASIC_GRID
}
