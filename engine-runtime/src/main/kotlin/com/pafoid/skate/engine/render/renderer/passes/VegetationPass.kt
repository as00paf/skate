package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.FrameBuffer
import com.pafoid.skate.engine.render.graph.RenderResourceIds
import com.pafoid.skate.engine.render.renderer.ShadowCasterSource
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.shadow.LocalShadowVolume
import com.pafoid.skate.engine.render.shadow.ShadowSignature
import com.pafoid.skate.engine.render.vegetation.VegetationRenderer
import com.pafoid.skate.engine.render.wind.WindUniforms
import com.pafoid.skate.engine.utils.EntityIdEncoder
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import org.joml.Matrix4f
import org.joml.Vector3f
import java.util.Collections
import java.util.IdentityHashMap

/**
 * With [windShadows] casters sway and the cascades re-render every frame; without it they cast their rest pose and stay
 * cached while the plants still sway.
 */
class VegetationPass(
    private val shader: () -> Shader?,
    private val pickingShader: () -> Shader?,
    /** With WIND (swaying casters) and without (rest pose). */
    private val shadowShader: () -> Shader?,
    private val restShadowShader: () -> Shader?,
    /** Far LOD. */
    private val impostorShader: () -> Shader? = { null },
    private val renderer: VegetationRenderer,
    private val frameBuffer: FrameBuffer,
    private val sceneFrame: SceneFrame,
    private val cameraManager: CameraManager,
    private val useFbo: Boolean = true,
    private val windShadows: () -> Boolean = { true },
    /** Metres, quality-scaled. */
    private val grassDistance: () -> Float = { VegetationRenderer.DEFAULT_GRASS_DISTANCE },
    private val device: () -> RhiDevice = RhiContext::require,
    /** Seconds, for LOD cross-fades. */
    private val clock: () -> Float = { System.nanoTime() / 1e9f },
) : BaseRenderPass() {

    override val name: String = "VegetationPass"
    override val inputs: Set<String> = setOf(
        RenderResourceIds.SHADOW_MAP, RenderResourceIds.LOCAL_SHADOW_MAP, RenderResourceIds.CLOUD_SHADOW_MAP,
        RenderResourceIds.SCENE_COLOR, RenderResourceIds.SCENE_DEPTH,
    )
    override val optionalInputs: Set<String> =
        setOf(RenderResourceIds.SHADOW_MAP, RenderResourceIds.LOCAL_SHADOW_MAP, RenderResourceIds.CLOUD_SHADOW_MAP)
    override val outputs: Set<String> = setOf(RenderResourceIds.SCENE_COLOR, RenderResourceIds.SCENE_DEPTH)
    override val description: String = "Renders grass, bushes and trees instanced, with LODs and wind"

    private val cameraPosition = Vector3f()
    private val viewProjection = Matrix4f()
    private val presentedViewport = PresentedViewport()

    private var frame = 0L
    private var updatedFrame = -1L

    /** Deterministic captures: LOD changes land at once, with no wall-clock cross-fade. */
    var settleFades = false

    override fun prepare() {
        frame++
    }

    /** Once per frame, whichever of shadows, picking or colour comes first. */
    private fun update(root: GameObject) {
        if (updatedFrame == frame) return
        updatedFrame = frame
        renderer.grassFadeEnd = grassDistance().coerceAtLeast(1f)
        renderer.settleFades = settleFades
        renderer.collect(root)
        if (renderer.draws.isEmpty()) return
        val camera = cameraManager.camera
        cameraManager.transform.worldMatrix.getTranslation(cameraPosition)
        viewProjection.set(camera.projection).mul(camera.view)
        renderer.update(viewProjection, cameraPosition, camera.verticalFovRadians, clock())
    }

    override fun execute(scene: Scene) {
        update(scene)
        if (renderer.draws.isEmpty() || !sceneFrame.began) return
        val program = shader() ?: return
        val cmd = device().commandList()
        cmd.beginPass(
            if (useFbo) frameBuffer.sceneTarget else null,
            viewport = presentedViewport.of(frameBuffer, useFbo),
        )
        program.start()
        sceneFrame.prepare(program)
        program.uploadFloat(Uniforms.SELECTED, 0f)
        WindUniforms.upload(program, sceneFrame.environment)
        renderer.drawColour(program, cameraPosition) { centre, radius -> sceneFrame.selectObjectLights(program, centre, radius) }
        program.stop()
        val impostors = if (renderer.hasImpostors()) impostorShader() else null
        if (impostors != null) {
            impostors.start()
            sceneFrame.prepare(impostors)
            impostors.uploadFloat(Uniforms.SELECTED, 0f)
            renderer.drawImpostors(impostors) { centre, radius -> sceneFrame.selectObjectLights(impostors, centre, radius) }
            impostors.stop()
        }
        cmd.endPass()
    }

    fun drawPicking(scene: Scene) {
        update(scene)
        if (renderer.draws.isEmpty()) return
        val program = pickingShader() ?: return
        val pickable = Collections.newSetFromMap(IdentityHashMap<GameObject, Boolean>())
        PickingPass.forEachPickable(scene) { pickable += it }
        val camera = cameraManager.camera
        program.start()
        program.uploadMat4f(Uniforms.PROJECTION_MATRIX, camera.projection)
        program.uploadMat4f(Uniforms.VIEW_MATRIX, camera.view)
        program.uploadBoolean(Uniforms.USE_BATCH, false)
        WindUniforms.upload(program, scene.getComponent<EnvironmentComponent>()?.takeIf { it.enabled })
        renderer.drawPicking(program, cameraPosition, include = { it in pickable }) { go ->
            program.uploadFloat(Uniforms.ENTITY_ID, EntityIdEncoder.encode(go.uId))
        }
        program.stop()
    }

    val shadowCaster = object : ShadowCasterSource {
        private var environment: EnvironmentComponent? = null

        override fun collect(root: GameObject) {
            update(root)
            environment = root.getComponent<EnvironmentComponent>()?.takeIf { it.enabled }
        }

        override fun signature(seed: Long): Long {
            if (!renderer.hasShadowCasters()) return seed
            var h = renderer.shadowSignature(seed)
            if (windShadows()) {
                h = ShadowSignature.mix(h, environment?.runtime?.renderTime() ?: 0f)
                h = ShadowSignature.mix(h, true)
            }
            return h
        }

        override fun reaches(volume: LocalShadowVolume): Boolean = renderer.castsInto(volume)

        override fun draw(lightMatrix: Matrix4f) {
            if (!renderer.hasShadowCasters()) return
            val wind = windShadows()
            val program = (if (wind) shadowShader() else restShadowShader()) ?: return
            program.start()
            program.uploadMat4f(Uniforms.LIGHT_SPACE_MATRIX, lightMatrix)
            if (wind) WindUniforms.upload(program, environment)
            renderer.drawShadow(program, wind)
        }
    }

    fun destroy() {
        renderer.destroy()
    }

    companion object {
        /** Swaying tree shadows at Medium and above, cached rest-pose shadows at Low. */
        fun windShadows(quality: PostProcessQuality): Boolean = quality != PostProcessQuality.LOW

        /** Metres. */
        fun grassDistance(quality: PostProcessQuality): Float = when (quality) {
            PostProcessQuality.LOW -> 35f
            PostProcessQuality.MEDIUM -> VegetationRenderer.DEFAULT_GRASS_DISTANCE
            PostProcessQuality.HIGH -> 80f
            PostProcessQuality.ULTRA -> 100f
        }
    }
}
