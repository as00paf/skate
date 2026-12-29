package com.pafoid.skate.engine.render.replay

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.DayNightCycleComponent
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.config.FogMode
import com.pafoid.skate.engine.ecs.replay.ReplayEntities
import com.pafoid.skate.engine.ecs.replay.ReplayTrack
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import org.joml.Vector2f
import org.joml.Vector3f
import kotlin.math.floor

/**
 * Records what the sky, light and weather looked like: the clock water, clouds and wind move by, the time of day, the
 * sun, the environment's sky, fog, ambient light, wind and snow cover, and the clouds' weather and drift. Playback
 * blends between two frames the short way round for angles and the time of day.
 */
@Suppress("TooManyFunctions")
class EnvironmentTrack : ReplayTrack {
    override val name: String get() = "environment"

    private var frames = 0
    private var values = FloatArray(0)
    private var modes = IntArray(0)
    private val live = FloatArray(FIELDS)
    private var liveModes = 0
    private var sunWasDriven = false
    private var ambientWasDriven = false
    private val blended = FloatArray(FIELDS)
    private val drift = Vector2f()
    private val shape = Vector2f()

    override val memoryBytes: Long get() = values.size * 4L + modes.size * 4L

    override fun allocate(frames: Int, entities: ReplayEntities) {
        this.frames = frames
        values = FloatArray(frames * FIELDS)
        modes = IntArray(frames)
    }

    override fun capture(scene: Scene, frame: Long) {
        val slot = slot(frame)
        modes[slot] = read(scene, values, slot * FIELDS)
    }

    override fun apply(scene: Scene, a: Long, b: Long, alpha: Float) {
        val from = slot(a) * FIELDS
        val to = slot(b) * FIELDS
        for (i in 0 until FIELDS) {
            val start = values[from + i]
            val change = values[to + i] - start
            val period = PERIODS[i]
            blended[i] = if (period == 0f) {
                start + change * alpha
            } else {
                wrap(start + (change - period * floor(change / period + 0.5f)) * alpha, period)
            }
        }
        write(scene, blended, modes[slot(if (alpha < 0.5f) a else b)])
        scene.getComponent<EnvironmentComponent>()?.runtime?.replayTime = blended[CLOCK]
        scene.getComponent<CloudLayerComponent>()?.motion
            ?.replay(blended[CLOUD_DRIFT], blended[CLOUD_DRIFT + 1], blended[CLOUD_SHAPE], blended[CLOUD_SHAPE + 1])
    }

    override fun enterReplay(scene: Scene) {
        liveModes = read(scene, live, 0)
        sunWasDriven = SceneSun.of(scene)?.isDriven == true
        ambientWasDriven = scene.getComponent<EnvironmentComponent>()?.isAmbientDriven == true
    }

    override fun exitReplay(scene: Scene) {
        write(scene, live, liveModes)
        if (!sunWasDriven) SceneSun.of(scene)?.release()
        if (!ambientWasDriven) scene.getComponent<EnvironmentComponent>()?.releaseAmbient()
        scene.getComponent<EnvironmentComponent>()?.runtime?.replayTime = Float.NaN
        scene.getComponent<CloudLayerComponent>()?.motion?.live()
    }

    override fun clear() = Unit

    private fun slot(frame: Long): Int = (frame % frames).toInt()

    private fun read(scene: Scene, out: FloatArray, at: Int): Int {
        val environment = scene.getComponent<EnvironmentComponent>()
        val cycle = scene.getComponent<DayNightCycleComponent>()
        environment?.let { readEnvironment(it, out, at) }
        val clouds = scene.getComponent<CloudLayerComponent>()
        clouds?.let { readClouds(it, environment, out, at) }
        cycle?.let {
            out[at + TIME_OF_DAY] = it.timeOfDay
        }
        SceneSun.of(scene)?.let { readSun(it, out, at) }
        return modesOf(environment, cycle)
    }

    private fun write(scene: Scene, from: FloatArray, modes: Int) {
        scene.getComponent<EnvironmentComponent>()?.let {
            writeEnvironment(it, from)
            it.renderSky = modes and SKY != 0
            it.renderFog = modes and FOG != 0
            it.fogMode = FogMode.entries[modes shr FOG_MODE_SHIFT]
        }
        scene.getComponent<DayNightCycleComponent>()?.let {
            it.timeOfDay = from[TIME_OF_DAY]
            it.isDaytime = modes and DAYTIME != 0
        }
        scene.getComponent<CloudLayerComponent>()?.let {
            it.coverage = from[CLOUD_COVERAGE]
            it.density = from[CLOUD_DENSITY]
            it.cloudType = from[CLOUD_TYPE]
            it.altitude = from[CLOUD_ALTITUDE]
        }
        SceneSun.of(scene)?.drive()?.let {
            from.get(SUN_DIRECTION, it.direction)
            from.get(SUN_COLOR, it.color)
            it.intensity = from[SUN_INTENSITY]
        }
    }

    private fun modesOf(environment: EnvironmentComponent?, cycle: DayNightCycleComponent?): Int {
        val sky = if (environment?.renderSky == true) SKY else 0
        val fog = if (environment?.renderFog == true) FOG else 0
        val day = if (cycle?.isDaytime == true) DAYTIME else 0
        return sky or fog or day or ((environment?.fogMode?.ordinal ?: 0) shl FOG_MODE_SHIFT)
    }

    private fun readClouds(clouds: CloudLayerComponent, env: EnvironmentComponent?, out: FloatArray, at: Int) {
        env?.let { clouds.motion.at(clouds, it, drift, shape) }
        out[at + CLOUD_DRIFT] = drift.x
        out[at + CLOUD_DRIFT + 1] = drift.y
        out[at + CLOUD_SHAPE] = shape.x
        out[at + CLOUD_SHAPE + 1] = shape.y
        out[at + CLOUD_COVERAGE] = clouds.coverage
        out[at + CLOUD_DENSITY] = clouds.density
        out[at + CLOUD_TYPE] = clouds.cloudType
        out[at + CLOUD_ALTITUDE] = clouds.altitude
    }

    private fun readSun(sun: DirectionalLightComponent, out: FloatArray, at: Int) {
        out.put(at + SUN_DIRECTION, sun.currentDirection)
        out.put(at + SUN_COLOR, sun.currentColor)
        out[at + SUN_INTENSITY] = sun.currentIntensity
    }

    private fun readEnvironment(e: EnvironmentComponent, out: FloatArray, at: Int) {
        out[at + CLOCK] = e.runtime.renderTime()
        out.put(at + SKY_COLOR, e.skyColor)
        out.put(at + SKY_TINT, e.skyTint)
        out[at + SKY_EXPOSURE] = e.skyExposure
        out[at + SKY_ROTATION] = e.skyRotation
        out.put(at + FOG_COLOR, e.fogColor)
        out[at + FOG_DENSITY] = e.fogDensity
        out[at + FOG_START] = e.fogStart
        out[at + FOG_END] = e.fogEnd
        out[at + FOG_HEIGHT] = e.fogHeight
        out[at + FOG_FALLOFF] = e.fogHeightFalloff
        out.put(at + AMBIENT_COLOR, e.currentAmbientColor)
        out[at + AMBIENT_INTENSITY] = e.currentAmbientIntensity
        out[at + REFLECTION] = e.reflectionIntensity
        out[at + SKY_LIGHT] = e.skyLightIntensity
        out[at + WIND_DIRECTION] = e.windDirection
        out[at + WIND_SPEED] = e.windSpeed
        out[at + WIND_GUSTS] = e.windGustStrength
        out[at + WIND_GUST_SCALE] = e.windGustScale
        out[at + WIND_TURBULENCE] = e.windTurbulence
        out[at + SNOW] = e.snowCover
    }

    private fun writeEnvironment(e: EnvironmentComponent, from: FloatArray) {
        from.get(SKY_COLOR, e.skyColor)
        from.get(SKY_TINT, e.skyTint)
        e.skyExposure = from[SKY_EXPOSURE]
        e.skyRotation = from[SKY_ROTATION]
        from.get(FOG_COLOR, e.fogColor)
        e.fogDensity = from[FOG_DENSITY]
        e.fogStart = from[FOG_START]
        e.fogEnd = from[FOG_END]
        e.fogHeight = from[FOG_HEIGHT]
        e.fogHeightFalloff = from[FOG_FALLOFF]
        from.get(AMBIENT_COLOR, e.driveAmbient(from[AMBIENT_INTENSITY]))
        e.reflectionIntensity = from[REFLECTION]
        e.skyLightIntensity = from[SKY_LIGHT]
        e.windDirection = from[WIND_DIRECTION]
        e.windSpeed = from[WIND_SPEED]
        e.windGustStrength = from[WIND_GUSTS]
        e.windGustScale = from[WIND_GUST_SCALE]
        e.windTurbulence = from[WIND_TURBULENCE]
        e.snowCover = from[SNOW]
    }
}

private const val CLOCK = 0
private const val TIME_OF_DAY = 1
private const val SUN_DIRECTION = 2
private const val SUN_COLOR = 5
private const val SUN_INTENSITY = 8
private const val SKY_COLOR = 9
private const val SKY_TINT = 12
private const val SKY_EXPOSURE = 15
private const val SKY_ROTATION = 16
private const val FOG_COLOR = 17
private const val FOG_DENSITY = 20
private const val FOG_START = 21
private const val FOG_END = 22
private const val FOG_HEIGHT = 23
private const val FOG_FALLOFF = 24
private const val AMBIENT_COLOR = 25
private const val AMBIENT_INTENSITY = 28
private const val REFLECTION = 29
private const val SKY_LIGHT = 30
private const val WIND_DIRECTION = 31
private const val WIND_SPEED = 32
private const val WIND_GUSTS = 33
private const val WIND_GUST_SCALE = 34
private const val WIND_TURBULENCE = 35
private const val SNOW = 36
private const val CLOUD_DRIFT = 37
private const val CLOUD_SHAPE = 39
private const val CLOUD_COVERAGE = 41
private const val CLOUD_DENSITY = 42
private const val CLOUD_TYPE = 43
private const val CLOUD_ALTITUDE = 44
private const val FIELDS = 45

private const val HOURS = 24f
private const val DEGREES = 360f

/** 0 for a field that does not wrap around. */
private val PERIODS = FloatArray(FIELDS).also {
    it[TIME_OF_DAY] = HOURS
    it[SKY_ROTATION] = DEGREES
    it[WIND_DIRECTION] = DEGREES
}

private const val SKY = 1
private const val FOG = 2
private const val DAYTIME = 4
private const val FOG_MODE_SHIFT = 3

private fun wrap(value: Float, period: Float): Float = value - period * floor(value / period)

private fun FloatArray.put(at: Int, v: Vector3f) {
    this[at] = v.x
    this[at + 1] = v.y
    this[at + 2] = v.z
}

private fun FloatArray.get(at: Int, v: Vector3f) {
    v.set(this[at], this[at + 1], this[at + 2])
}
