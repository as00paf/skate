package com.pafoid.skate.engine.render.particles

import com.pafoid.skate.engine.ecs.components.EmissionShape
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector4f
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class ParticleRuntime {
    val pool = ParticlePool()
    var playing = false

    /** Drives `playOnStart`. */
    var started = false

    var time = 0f

    /** Fractional particles carried over so low rates still emit. */
    var emitDebt = 0f
    var burstDone = false

    /** Particles a script's burst asks for, spawned on the next step even while not [playing]. */
    var pendingBurst = 0

    /** Changes whenever the pool is emptied ([restart], [reset]): particles of different runs never live together. */
    var run = 0
        private set

    /** This run's random seed: particle number `n` of the run is always launched from `(seed, n)`. */
    var seed = 0
        private set
    private var seeded = false

    /** Particles spawned since the run began, which numbers the next one. */
    var spawned = 0
        internal set

    /** Seconds since the last step that spawned particles. */
    var sinceSpawn = 0f
        internal set

    /** Length of the last step. */
    var lastStep = 0f
        internal set

    /**
     * Where an unseeded emitter (seed 0) draws each start's seed: `ParticleSystem` sets its own stream, which rewinds
     * with the project seed on every Play run, so captures and replays spawn the same particles. Null: a random seed.
     */
    var seedSource: Random? = null

    fun restart(emitter: ParticleEmitter) {
        beginRun()
        time = 0f
        emitDebt = 0f
        burstDone = false
        playing = true
        started = true
        takeSeed(emitter)
    }

    private fun beginRun() {
        pool.clear()
        run++
        spawned = 0
        sinceSpawn = 0f
        seeded = false
    }

    private fun takeSeed(emitter: ParticleEmitter) {
        seed = if (emitter.seed != 0) emitter.seed else (seedSource ?: Random).nextInt()
        seeded = true
    }

    /** An emitter that never started draws its burst from a seeded stream too, so replays match. */
    internal fun seedForBurst(emitter: ParticleEmitter) {
        if (!seeded) takeSeed(emitter)
    }

    /** The next Play run seeds its burst again, as the first one did. */
    fun reset() {
        beginRun()
        playing = false
        started = false
        time = 0f
        emitDebt = 0f
        burstDone = false
        pendingBurst = 0
    }

    /** Not playing, no live particle and no script burst waiting to spawn. */
    val isFinished: Boolean get() = !playing && pool.count == 0 && pendingBurst == 0
}

object ParticleSimulator {
    const val MAX_PARTICLES = 100_000

    private val tmpPos = Vector3f()
    private val tmpDir = Vector3f()
    private val launchRandom = LaunchRandom()

    /** Particles spawned in this step are not integrated until the next one. */
    fun step(emitter: ParticleEmitter, runtime: ParticleRuntime, dt: Float, emitterWorld: Matrix4f) {
        val pool = runtime.pool
        pool.ensureCapacity(emitter.maxParticles.coerceIn(0, MAX_PARTICLES))
        if (dt <= 0f) return
        runtime.lastStep = dt
        runtime.sinceSpawn += dt

        integrate(emitter, pool, dt)
        if (runtime.pendingBurst > 0) {
            runtime.seedForBurst(emitter)
            repeat(runtime.pendingBurst) { spawn(emitter, runtime, emitterWorld) }
            runtime.pendingBurst = 0
        }
        if (runtime.playing) emit(emitter, runtime, dt, emitterWorld)
    }

    private fun integrate(emitter: ParticleEmitter, pool: ParticlePool, dt: Float) {
        val g = emitter.gravity
        var i = 0
        while (i < pool.count) {
            pool.age[i] += dt
            if (pool.age[i] >= pool.life[i]) {
                pool.kill(i)
                continue
            }
            pool.accX[i] += g.x * dt
            pool.accY[i] += g.y * dt
            pool.accZ[i] += g.z * dt
            val scale = lerp(1f, emitter.endSpeedScale, pool.normalizedAge(i))
            pool.posX[i] += (pool.velX[i] * scale + pool.accX[i]) * dt
            pool.posY[i] += (pool.velY[i] * scale + pool.accY[i]) * dt
            pool.posZ[i] += (pool.velZ[i] * scale + pool.accZ[i]) * dt
            i++
        }
    }

    private fun emit(emitter: ParticleEmitter, runtime: ParticleRuntime, dt: Float, world: Matrix4f) {
        if (!runtime.burstDone) {
            repeat(emitter.burstCount.coerceAtLeast(0)) { spawn(emitter, runtime, world) }
            runtime.burstDone = true
        }

        val duration = emitter.duration
        val remaining = if (duration > 0f) (duration - runtime.time).coerceIn(0f, dt) else dt
        val emitTime = if (emitter.looping) dt else remaining
        runtime.emitDebt += emitter.emissionRate.coerceAtLeast(0f) * emitTime
        val count = floor(runtime.emitDebt).toInt()
        runtime.emitDebt -= count
        repeat(count) { spawn(emitter, runtime, world) }

        runtime.time += dt
        if (duration > 0f && runtime.time >= duration) {
            if (emitter.looping) {
                runtime.time %= duration
                runtime.burstDone = false
            } else {
                runtime.playing = false
            }
        }
    }

    private fun spawn(emitter: ParticleEmitter, runtime: ParticleRuntime, world: Matrix4f) {
        if (launch(emitter, runtime.pool, runtime.seed, runtime.spawned, world) < 0) return
        runtime.spawned++
        runtime.sinceSpawn = 0f
    }

    /**
     * Adds particle [number] of the run seeded with [seed] to [pool] as it leaves an emitter at [world]; its index, or
     * -1 when the pool is full.
     */
    internal fun launch(emitter: ParticleEmitter, pool: ParticlePool, seed: Int, number: Int, world: Matrix4f): Int {
        val i = pool.spawn()
        if (i < 0) return i
        val rng = launchRandom.at(seed, number)
        shapeSample(emitter, rng, tmpPos, tmpDir)
        world.transformPosition(tmpPos)
        world.transformDirection(tmpDir)
        if (tmpDir.lengthSquared() > 1e-12f) tmpDir.normalize()
        val speed = range(rng, emitter.speedMin, emitter.speedMax)
        pool.posX[i] = tmpPos.x; pool.posY[i] = tmpPos.y; pool.posZ[i] = tmpPos.z
        pool.velX[i] = tmpDir.x * speed; pool.velY[i] = tmpDir.y * speed; pool.velZ[i] = tmpDir.z * speed
        pool.life[i] = range(rng, emitter.lifetimeMin, emitter.lifetimeMax).coerceAtLeast(MIN_LIFETIME)
        return i
    }

    /**
     * Moves the just launched particle [i] to [age] in one go: where steps of [step] seconds would have taken it. A
     * particle past its life is removed.
     */
    internal fun advance(emitter: ParticleEmitter, pool: ParticlePool, i: Int, age: Float, step: Float) {
        if (age >= pool.life[i]) return pool.kill(i)
        pool.age[i] = age
        val twiceArea = age * (age + step)
        val travel = age + (emitter.endSpeedScale - 1f) * twiceArea / (2f * pool.life[i])
        val fall = twiceArea / 2f
        val g = emitter.gravity
        pool.posX[i] += pool.velX[i] * travel + g.x * fall
        pool.posY[i] += pool.velY[i] * travel + g.y * fall
        pool.posZ[i] += pool.velZ[i] * travel + g.z * fall
    }

    fun shapeSample(emitter: ParticleEmitter, rng: Random, pos: Vector3f, dir: Vector3f) {
        val radius = emitter.shapeRadius.coerceAtLeast(0f)
        when (emitter.shape) {
            EmissionShape.POINT -> {
                pos.zero()
                randomUnit(rng, dir)
            }

            EmissionShape.SPHERE -> {
                randomUnit(rng, dir)
                // cbrt keeps the density uniform through the volume
                pos.set(dir).mul(radius * Math.cbrt(rng.nextDouble()).toFloat())
            }

            EmissionShape.BOX -> {
                val b = emitter.boxSize
                pos.set((rng.nextFloat() - 0.5f) * b.x, (rng.nextFloat() - 0.5f) * b.y, (rng.nextFloat() - 0.5f) * b.z)
                dir.set(0f, 1f, 0f)
            }

            EmissionShape.CONE -> {
                val a = rng.nextFloat() * TWO_PI
                val r = radius * sqrt(rng.nextFloat())
                pos.set(cos(a) * r, 0f, sin(a) * r)
                val maxAngle = Math.toRadians(emitter.coneAngle.coerceIn(0f, 180f).toDouble()).toFloat()
                // uniform over the spherical cap around +Y
                val cosT = 1f - rng.nextFloat() * (1f - cos(maxAngle))
                val sinT = sqrt((1f - cosT * cosT).coerceAtLeast(0f))
                val b = rng.nextFloat() * TWO_PI
                dir.set(cos(b) * sinT, cosT, sin(b) * sinT)
            }
        }
    }

    fun sizeAt(emitter: ParticleEmitter, t: Float): Float = lerp(emitter.startSize, emitter.endSize, t)

    fun colorAt(emitter: ParticleEmitter, t: Float, dest: Vector4f): Vector4f =
        dest.set(emitter.startColor).lerp(emitter.endColor, t)

    fun frameCount(emitter: ParticleEmitter): Int =
        emitter.atlasColumns.coerceAtLeast(1) * emitter.atlasRows.coerceAtLeast(1)

    /** Frames run left to right, top to bottom. */
    fun frameAt(emitter: ParticleEmitter, t: Float): Int {
        val frames = frameCount(emitter)
        if (frames <= 1 || !emitter.animateFrames) return 0
        return (t.coerceIn(0f, 1f) * frames).toInt().coerceAtMost(frames - 1)
    }

    /**
     * (u0, v0, width, height), v0 at the frame's top edge: textures are loaded unflipped, so v = 0 is the image's top
     * row.
     */
    fun uvRect(emitter: ParticleEmitter, frame: Int, dest: FloatArray, offset: Int = 0): FloatArray {
        val cols = emitter.atlasColumns.coerceAtLeast(1)
        val rows = emitter.atlasRows.coerceAtLeast(1)
        val f = frame.coerceIn(0, cols * rows - 1)
        val w = 1f / cols
        val h = 1f / rows
        dest[offset] = (f % cols) * w
        dest[offset + 1] = (f / cols) * h
        dest[offset + 2] = w
        dest[offset + 3] = h
        return dest
    }

    private fun randomUnit(rng: Random, dest: Vector3f) {
        val z = rng.nextFloat() * 2f - 1f
        val a = rng.nextFloat() * TWO_PI
        val r = sqrt((1f - z * z).coerceAtLeast(0f))
        dest.set(cos(a) * r, z, sin(a) * r)
    }

    private fun range(rng: Random, a: Float, b: Float): Float {
        val lo = minOf(a, b)
        val hi = maxOf(a, b)
        return lo + (hi - lo) * rng.nextFloat()
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    private const val TWO_PI = (Math.PI * 2).toFloat()
    private const val MIN_LIFETIME = 0.001f
}
