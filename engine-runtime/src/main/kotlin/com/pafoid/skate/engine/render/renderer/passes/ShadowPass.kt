package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.render.ShadowMap
import com.pafoid.skate.engine.render.graph.RenderResourceIds
import com.pafoid.skate.engine.render.lighting.LightData
import com.pafoid.skate.engine.render.lighting.LightType
import com.pafoid.skate.engine.render.lighting.SceneLights
import com.pafoid.skate.engine.render.renderer.ShadowRenderer
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.ShaderLimits
import com.pafoid.skate.engine.render.shadow.CascadeFitter
import com.pafoid.skate.engine.render.shadow.CascadeSplits
import com.pafoid.skate.engine.render.shadow.LocalShadowVolume
import com.pafoid.skate.engine.render.shadow.LocalShadows
import com.pafoid.skate.engine.render.shadow.ShadowBudget
import com.pafoid.skate.engine.render.shadow.ShadowFrame
import com.pafoid.skate.engine.render.shadow.ShadowLayerCache
import com.pafoid.skate.engine.render.shadow.ShadowQualityLevel
import com.pafoid.skate.engine.render.shadow.ShadowSettings
import com.pafoid.skate.engine.render.shadow.ShadowSignature
import org.joml.Matrix4f
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

/**
 * Publishes the frame's shadow maps in [frame] for the geometry pass: cascades for the sun (one layer each in
 * [cascadeMap]) and, within the tier's layer budget, one layer per spot and six per point light in [localMap].
 */
class ShadowPass(
    private val shadowRenderer: ShadowRenderer,
    private val cascadeMap: ShadowMap,
    private val localMap: ShadowMap,
    private val cameraManager: CameraManager,
    val frame: ShadowFrame,
    private val quality: () -> ShadowQualityLevel = { ShadowSettings.quality },
    private val localUpdatesPerFrame: () -> Int = { ShadowSettings.localUpdatesPerFrame },
) : BaseRenderPass() {

    override val name: String = "ShadowPass"
    override val outputs: Set<String> = setOf(RenderResourceIds.SHADOW_MAP, RenderResourceIds.LOCAL_SHADOW_MAP)
    override val description: String = "Renders cascaded sun shadows and spot/point light shadow maps"
    override val canDisable: Boolean = true

    private val fitter = CascadeFitter()
    private val cascadeCache = ShadowLayerCache(CascadeSplits.MAX_CASCADES)
    private val localCache = ShadowLayerCache(LocalShadows.MAX_LAYERS)
    private var drawing = false

    /** Shown in the Render Graph window. */
    var layersRendered = 0
        private set
    var layersSkipped = 0
        private set

    /** Local layers out of date this frame but left for a later one ([ShadowSettings.localUpdatesPerFrame]). */
    var layersDeferred = 0
        private set

    /** Per local layer: the casters its last redraw drew, not counting terrain and vegetation. */
    val localCasters: IntArray get() = drawnCasters.copyOf()
    private val drawnCasters = IntArray(LocalShadows.MAX_LAYERS)
    private val volume = LocalShadowVolume()

    /** Per local layer: the light view its depth was drawn from, so a deferred layer keeps a matching matrix. */
    private val localViews = LongArray(LocalShadows.MAX_LAYERS) { NO_VIEW }

    /** Out-of-date layers whose view did not change: layer, signature, light index. */
    private val staleLayers = IntArray(LocalShadows.MAX_LAYERS)
    private val staleSignatures = LongArray(LocalShadows.MAX_LAYERS)
    private val staleLights = IntArray(LocalShadows.MAX_LAYERS)

    /** The first layer the next frame's budget goes to, so every deferred layer gets its turn. */
    private var localCursor = 0
    private val sceneLights = ArrayList<LightData>()
    private val cameraPosition = Vector3f()

    override fun execute(scene: Scene) {
        frame.reset()
        val q = quality()
        val b = ShadowSettings.budget
        frame.quality = q
        cameraManager.transform.worldMatrix.getTranslation(cameraPosition)

        val light = SceneSun.of(scene)?.takeIf { it.castShadows }
        SceneLights.collect(scene, sceneLights, cameraPosition)
        val localLayers = RhiContext.shaderLimit(ShaderLimits.MAX_LOCAL_SHADOW_LAYERS, b.localLayers(q))
        LocalShadows.allocate(sceneLights, cameraPosition, localLayers, frame.localSlots)
        layersRendered = 0
        layersSkipped = 0
        layersDeferred = 0
        if (light == null && frame.localSlots.isEmpty()) return

        shadowRenderer.collect(scene)
        try {
            if (light != null) renderCascades(light, q, b)
            if (frame.localSlots.isNotEmpty()) renderLocal(q, b)
        } finally {
            if (drawing) {
                shadowRenderer.end()
                drawing = false
            }
        }
        frame.publish()
    }

    private fun renderCascades(light: DirectionalLightComponent, q: ShadowQualityLevel, b: ShadowBudget) {
        if (cascadeMap.ensure(b.cascadeResolution(q), q.cascadeCount)) cascadeCache.invalidateAll()
        val res = cascadeMap.resolution
        val camera = cameraManager.camera
        val near = max(camera.nearPlane, MIN_NEAR)
        val far = max(near + 1f, min(b.distance(light.shadowDistance), camera.farPlane))

        val count: Int
        if (light.autoCalculateBounds) {
            count = q.cascadeCount
            CascadeSplits.compute(near, far, count, CascadeSplits.DEFAULT_LAMBDA, frame.splits)
            val fovY = camera.verticalFovRadians
            for (i in 0 until count) {
                val corners = if (camera.isOrthographic) {
                    fitter.orthographicSliceCorners(
                        camera.inverseView, camera.orthoHalfWidth,
                        camera.orthoHalfHeight, frame.splits[i], frame.splits[i + 1],
                    )
                } else {
                    fitter.perspectiveSliceCorners(camera.inverseView, fovY, camera.aspectRatio, frame.splits[i], frame.splits[i + 1])
                }
                fitter.fit(corners, light.direction, res, CASTER_EXTENSION, frame.cascades[i])
            }
        } else {
            // Manual bounds: one cascade of the component's ortho size centred on the camera.
            count = 1
            frame.splits[0] = near
            frame.splits[1] = far
            val radius = max(max(abs(light.orthoLeft), abs(light.orthoRight)), max(abs(light.orthoBottom), abs(light.orthoTop)))
            fitter.fitSphere(cameraPosition, max(radius, 1f), light.direction, res, CASTER_EXTENSION, frame.cascades[0])
        }

        for (i in 0 until count) {
            if (!needsRender(cascadeCache, i, shadowRenderer.cascadeSignature(frame.cascades[i]))) continue
            renderLayer(cascadeMap, i) { shadowRenderer.drawCascade(frame.cascades[i]) }
        }
        frame.cascadeCount = count
        frame.cascadeTexture = cascadeMap.target?.depthTexture()
        frame.cascadeResolution = res
        frame.extraDepthBias = light.depthBias
        frame.extraNormalOffset = light.slopeScaledBias
    }

    private fun renderLocal(q: ShadowQualityLevel, b: ShadowBudget) {
        if (localMap.ensure(b.localResolution(q), b.localLayers(q))) {
            localCache.invalidateAll()
            localViews.fill(NO_VIEW)
        }
        var stale = 0
        for (slot in frame.localSlots) {
            val l = sceneLights[slot.lightIndex]
            val faces = if (slot.type == LightType.SPOT) 1 else LocalShadows.POINT_FACES
            for (face in 0 until faces) {
                val layer = slot.baseLayer + face
                val m = if (slot.type == LightType.SPOT) {
                    LocalShadows.spotMatrix(l.position, l.direction, LocalShadows.spotFov(l.cosOuter), slot.near, slot.far, frame.localMatrices[layer])
                } else {
                    LocalShadows.pointFaceMatrix(l.position, face, slot.near, slot.far, frame.localMatrices[layer])
                }
                val signature = shadowRenderer.localSignature(volumeOf(l, m), m)
                if (localCache.isCurrent(layer, signature)) {
                    layersSkipped++
                    continue
                }
                val view = ShadowSignature.mix(ShadowSignature.SEED, m)
                if (view == localViews[layer]) {
                    // Same view, moved casters: it may wait for the budget
                    staleLayers[stale] = layer
                    staleSignatures[stale] = signature
                    staleLights[stale] = slot.lightIndex
                    stale++
                    continue
                }
                renderLocalLayer(layer, signature, view, l)
            }
        }
        renderStaleLocal(stale, localUpdatesPerFrame())
        frame.localTexture = localMap.target?.depthTexture()
        frame.localResolution = localMap.resolution
    }

    /** Up to [budget] of the [count] stale layers, from [localCursor] on (in layer order, wrapping). */
    private fun renderStaleLocal(count: Int, budget: Int) {
        if (count == 0) return
        var first = 0
        while (first < count && staleLayers[first] < localCursor) first++
        if (first == count) first = 0
        val updates = min(count, budget.coerceAtLeast(0))
        for (n in 0 until count) {
            val i = (first + n) % count
            val layer = staleLayers[i]
            if (n >= updates) {
                layersDeferred++
                continue
            }
            renderLocalLayer(layer, staleSignatures[i], localViews[layer], sceneLights[staleLights[i]])
            localCursor = layer + 1
        }
    }

    private fun volumeOf(light: LightData, matrix: Matrix4f): LocalShadowVolume {
        val tanHalfFov = if (light.type == LightType.SPOT) tan(LocalShadows.spotFov(light.cosOuter) * 0.5f) else 1f
        val margin = LocalShadowVolume.samplingMargin(tanHalfFov, localMap.resolution, frame.quality.pcfRadius)
        return volume.set(light, matrix, margin)
    }

    /** Its matrix is in `frame.localMatrices[layer]`. */
    private fun renderLocalLayer(layer: Int, signature: Long, view: Long, light: LightData) {
        if (!needsRender(localCache, layer, signature)) return
        localViews[layer] = view
        val m = frame.localMatrices[layer]
        val lit = volumeOf(light, m)
        renderLayer(localMap, layer) { drawnCasters[layer] = shadowRenderer.drawLocal(lit, m) }
    }

    private inline fun renderLayer(map: ShadowMap, layer: Int, draw: () -> Unit) {
        val cmd = RhiContext.require().commandList()
        cmd.beginPass(map.target, layer, ClearValues.DEPTH)
        try {
            draw()
        } finally {
            cmd.endPass()
        }
    }

    /** Starts the shadow draw state on the first rendered layer. */
    private fun needsRender(cache: ShadowLayerCache, layer: Int, signature: Long): Boolean {
        if (!cache.needsRender(layer, signature)) {
            layersSkipped++
            return false
        }
        layersRendered++
        if (!drawing) {
            shadowRenderer.begin()
            drawing = true
        }
        return true
    }
}

/** Casters outside the view slice still land in the cascade. */
private const val CASTER_EXTENSION = 50f
private const val MIN_NEAR = 0.05f
private const val NO_VIEW = Long.MIN_VALUE
