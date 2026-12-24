package com.pafoid.skate.engine.render.clouds

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import org.joml.Vector2f
import org.joml.Vector3f
import org.joml.Vector4f
import kotlin.math.floor

/**
 * The clouds' shadow of a frame, for every lit shader (`cloudShadow` in `lighting.glsl`). [consume] hands it over once,
 * so a disabled shadow pass leaves no stale shadow behind.
 */
class CloudShadow {
    /** How much sunlight passes the layer, over the area [grid] covers. */
    var texture: RhiTexture? = null
        private set
    val area = Vector4f()
    val slant = Vector4f()
    private var valid = false

    fun reset() {
        valid = false
    }

    internal fun publish(map: RhiTexture, grid: CloudShadowGrid, clouds: CloudLayerComponent, wind: Vector2f) {
        texture = map
        area.set(grid.origin.x - wind.x, grid.origin.y - wind.y, 1f / CloudShadowGrid.SIDE, clouds.altitude)
        slant.set(grid.slant.x, grid.slant.y, clouds.thickness, clouds.shadowStrength * grid.daylight)
        valid = true
    }

    fun consume(): Boolean = valid.also { valid = false }

    companion object {
        /** Null [shadow]: the clouds cast none. [shader] must be bound. */
        fun upload(shader: Shader, shadow: CloudShadow?) {
            shader.uploadInt(Uniforms.CLOUD_SHADOW_MAP, Uniforms.CLOUD_SHADOW_TEXTURE_UNIT)
            shader.uploadVec4f(Uniforms.CLOUD_SHADOW_SLANT, shadow?.slant ?: OFF)
            if (shadow == null) return
            shader.uploadVec4f(Uniforms.CLOUD_SHADOW_AREA, shadow.area)
            RhiContext.require().commandList().setTexture(Uniforms.CLOUD_SHADOW_TEXTURE_UNIT, shadow.texture)
        }

        private val OFF = Vector4f(0f, 0f, 0f, 0f)
    }
}

/**
 * Where the shadow map lies: a square on the base of the cloud layer, around the point the sunlight that reaches the
 * camera passes. Its texels keep their places on the drifting clouds, so neither the camera nor the wind makes the
 * shadows swim.
 */
internal class CloudShadowGrid {
    /** The corner with the smallest x and z, on the drifting clouds: a whole number of texels. */
    val origin = Vector2f()

    /** Metres along x and z for each metre climbed towards the sun. */
    val slant = Vector2f()

    /** Metres of sunlight for each metre climbed. */
    var path = 1f
        private set

    /** The clouds' shadows fade out as the sun sets. */
    var daylight = 1f
        private set

    fun fit(eye: Vector3f, toSun: Vector3f, altitude: Float, wind: Vector2f) {
        path = 1f / maxOf(toSun.y, LOWEST_CLIMB)
        slant.set(toSun.x, toSun.z).mul(path)
        daylight = CloudMath.smoothstep(0f, LOWEST_CLIMB, toSun.y)
        val climb = altitude - eye.y
        origin.set(corner(eye.x + slant.x * climb + wind.x), corner(eye.z + slant.y * climb + wind.y))
    }

    private fun corner(centre: Float): Float = (floor(centre / TEXEL) - TEXELS / 2) * TEXEL

    companion object {
        const val TEXELS = 256

        /** Metres. */
        const val SIDE = 8000f
        const val TEXEL = SIDE / TEXELS

        /** A sun lower than this casts shadows as if it stood there: farther ones would come from clouds out of sight. */
        private const val LOWEST_CLIMB = 0.2f
    }
}
