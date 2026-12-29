package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.render.clouds.CloudShadow
import com.pafoid.skate.engine.render.fog.FogUniforms
import com.pafoid.skate.engine.render.lighting.ShadowMatrixUbo
import com.pafoid.skate.engine.render.post.ToneUniforms
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.shadow.LocalShadows
import com.pafoid.skate.engine.render.shadow.ShadowBias
import com.pafoid.skate.engine.render.shadow.ShadowFrame
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import org.joml.Vector3f
import org.joml.Vector4f

/**
 * Sun, ambient, shadow, fog and tone curve; point and spot lights go through
 * [com.pafoid.skate.engine.render.lighting.LightBuffer].
 */
class LightingUniformsLoader {

    /**
     * Null [environmentComponent] means no ambient light; null [shadows] disables shadows, null [cloudShadow] those of
     * the clouds.
     */
    fun loadLightingUniforms(
        shader: Shader,
        directionalLight: DirectionalLightComponent?,
        environmentComponent: EnvironmentComponent? = null,
        shadows: ShadowFrame? = null,
        cloudShadow: CloudShadow? = null,
    ) {
        if (directionalLight != null) {
            shader.uploadVec3f(Uniforms.SUN_DIRECTION, directionalLight.currentDirection)
            sunColor.set(directionalLight.currentColor).mul(directionalLight.currentIntensity)
            shader.uploadVec3f(Uniforms.SUN_COLOR, sunColor)
        } else {
            shader.uploadVec3f(Uniforms.SUN_DIRECTION, ZERO)
            shader.uploadVec3f(Uniforms.SUN_COLOR, ZERO)
        }

        if (environmentComponent?.enabled == true) environmentComponent.ambient(ambient) else ambient.zero()
        shader.uploadVec3f(Uniforms.AMBIENT_LIGHT, ambient)

        loadShadowUniforms(shader, shadows)
        CloudShadow.upload(shader, cloudShadow)

        FogUniforms.upload(shader, environmentComponent)
        ToneUniforms.upload(shader)
    }

    /**
     * Null [frame] turns shadows off. The sampler units are always set so the shadow samplers never alias the material
     * samplers on unit 0, and the light-space matrices block is always backed by [ShadowMatrixUbo].
     */
    fun loadShadowUniforms(shader: Shader, frame: ShadowFrame?) {
        shader.uploadInt(Uniforms.CASCADE_SHADOW_MAP, Uniforms.SHADOW_TEXTURE_UNIT)
        shader.uploadInt(Uniforms.LOCAL_SHADOW_MAP, Uniforms.LOCAL_SHADOW_TEXTURE_UNIT)
        val cascades = if (frame != null && frame.cascadeTexture != null) frame.cascadeCount else 0
        val local = if (frame != null && frame.localTexture != null) frame.localSlots.size else 0
        shader.uploadInt(Uniforms.CASCADE_COUNT, cascades)
        shader.uploadInt(Uniforms.SHADOWED_LIGHT_COUNT, local)
        if (frame == null || (cascades == 0 && local == 0)) {
            ShadowMatrixUbo.bind(shader, null)
            return
        }
        var localLayers = 0
        for (s in 0 until local) localLayers = maxOf(localLayers, frame.localSlots[s].baseLayer + frame.localSlots[s].layerCount)
        ShadowMatrixUbo.bind(shader, frame, cascades, localLayers)

        val pcf = frame.quality.pcfRadius
        shader.uploadInt(Uniforms.PCF_RADIUS, pcf)

        if (cascades > 0) {
            for (i in 0 until cascades) {
                val fit = frame.cascades[i]
                vec4Set(splits, i, frame.splits[i + 1])
                vec4Set(normalOffsets, i, ShadowBias.normalOffset(fit.texelWorldSize, pcf, frame.extraNormalOffset))
                vec4Set(depthBiases, i, ShadowBias.depthBias(fit.depthRange, frame.extraDepthBias))
            }
            shader.uploadVec4f(Uniforms.CASCADE_SPLITS, splits)
            shader.uploadVec4f(Uniforms.CASCADE_NORMAL_OFFSET, normalOffsets)
            shader.uploadVec4f(Uniforms.CASCADE_DEPTH_BIAS, depthBiases)
            shader.uploadFloat(Uniforms.SHADOW_TEXEL_SIZE, 1f / frame.cascadeResolution)
            shader.uploadFloat(Uniforms.SHADOW_FADE_START, frame.splits[cascades] * FADE_START_FRACTION)
            RhiContext.require().commandList().setTexture(Uniforms.SHADOW_TEXTURE_UNIT, frame.cascadeTexture)
        }

        if (local > 0) {
            lightIndices.fill(-1)
            lightBases.fill(0)
            for ((s, slot) in frame.localSlots.withIndex()) {
                lightIndices[s] = slot.lightIndex
                lightBases[s] = slot.baseLayer
                shader.uploadFloat(LIGHT_TEXEL_NAMES[s], LocalShadows.texelWorldSize(1f, slot.tanHalfFov, frame.localResolution))
            }
            shader.uploadIntArray(Uniforms.SHADOW_LIGHT_INDEX, lightIndices)
            shader.uploadIntArray(Uniforms.SHADOW_LIGHT_BASE, lightBases)
            shader.uploadFloat(Uniforms.LOCAL_SHADOW_TEXEL_SIZE, 1f / frame.localResolution)
            RhiContext.require().commandList().setTexture(Uniforms.LOCAL_SHADOW_TEXTURE_UNIT, frame.localTexture)
        }
    }

    fun loadCameraPosition(shader: Shader, cameraPosition: Vector3f) {
        shader.uploadVec3f(Uniforms.CAMERA_POSITION, cameraPosition)
    }

    private val sunColor = Vector3f()
    private val ambient = Vector3f()
    private val splits = Vector4f()
    private val normalOffsets = Vector4f()
    private val depthBiases = Vector4f()
    private val lightIndices = IntArray(LocalShadows.MAX_SHADOWED_LIGHTS)
    private val lightBases = IntArray(LocalShadows.MAX_SHADOWED_LIGHTS)

    private fun vec4Set(v: Vector4f, i: Int, value: Float) {
        v.setComponent(i, value)
    }

    companion object {
        /** Sun shadows fade out over the last 10% of the shadow distance instead of ending in a hard line. */
        const val FADE_START_FRACTION = 0.9f
        private val ZERO = Vector3f()
        private val LIGHT_TEXEL_NAMES = Array(LocalShadows.MAX_SHADOWED_LIGHTS) { "${Uniforms.SHADOW_LIGHT_TEXEL}[$it]" }

        /** For draws that reuse the default shader outside the scene (thumbnails). */
        fun disableShadows(shader: Shader) {
            shader.uploadInt(Uniforms.CASCADE_SHADOW_MAP, Uniforms.SHADOW_TEXTURE_UNIT)
            shader.uploadInt(Uniforms.LOCAL_SHADOW_MAP, Uniforms.LOCAL_SHADOW_TEXTURE_UNIT)
            shader.uploadInt(Uniforms.CASCADE_COUNT, 0)
            shader.uploadInt(Uniforms.SHADOWED_LIGHT_COUNT, 0)
            CloudShadow.upload(shader, null)
            ShadowMatrixUbo.bind(shader, null)
        }
    }
}
