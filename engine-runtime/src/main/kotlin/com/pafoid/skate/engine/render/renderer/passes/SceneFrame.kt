package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.DayNightCycleComponent
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.RuntimeMeshPool
import com.pafoid.skate.engine.render.clouds.CloudShadow
import com.pafoid.skate.engine.render.fog.FogUniforms
import com.pafoid.skate.engine.render.lighting.EnvironmentProbe
import com.pafoid.skate.engine.render.lighting.LightBuffer
import com.pafoid.skate.engine.render.lighting.LightCulling
import com.pafoid.skate.engine.render.lighting.LightData
import com.pafoid.skate.engine.render.lighting.ModelBounds
import com.pafoid.skate.engine.render.lighting.SceneLights
import com.pafoid.skate.engine.render.lighting.ShadowMatrixUbo
import com.pafoid.skate.engine.render.material.FramePrograms
import com.pafoid.skate.engine.render.material.TextureCompositor
import com.pafoid.skate.engine.render.post.ToneUniforms
import com.pafoid.skate.engine.render.renderer.LightingUniformsLoader
import com.pafoid.skate.engine.render.shadow.ShadowFrame
import com.pafoid.skate.engine.render.state.DrawQueue
import com.pafoid.skate.engine.render.terrain.deform.MeshTrailField
import com.pafoid.skate.engine.render.water.UnderwaterView
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import org.joml.Vector3f

/**
 * Shared by the geometry, transparent and water passes: the geometry pass [begin]s the frame, later passes only
 * [uploadFrame]. Carries blended draws to the transparent pass, keyed far to near.
 */
class SceneFrame(
    private val lightingUniformsLoader: LightingUniformsLoader,
    private val shadowFrame: ShadowFrame? = null,
    private val cloudShadow: CloudShadow? = null,
    val environmentProbe: EnvironmentProbe? = null,
    /** Runs queued texture composites before any pass of the frame begins. */
    val textureCompositor: TextureCompositor? = null,
) : InstanceFrame {
    /** With a [group], [program] is the instanced program and the item draws every member of the group. */
    data class DrawItem(
        val go: GameObject, val renderComponent: RenderComponent, val transform: Transform, val program: Shader,
        val group: MeshInstancing.Group? = null,
    )

    var camera: CameraComponent? = null
        private set
    override val cameraPosition = Vector3f()
    var sun: DirectionalLightComponent? = null
        private set
    var environment: EnvironmentComponent? = null
        private set
    var shadows: ShadowFrame? = null
        private set
    private var clouds: CloudShadow? = null

    /** True between [begin] and the next frame. */
    var began = false
        private set

    /** Null: never under water. */
    var underwaterView: UnderwaterView? = null

    /** Null: meshes show no trails. */
    var meshTrails: MeshTrailField? = null

    /** In submission (scene) order. */
    val transparent = DrawQueue<DrawItem>()

    private val lightBuffer = LightBuffer()
    private val sceneLights = ArrayList<LightData>()
    private val objectLights = IntArray(LightCulling.MAX_LIGHTS_PER_OBJECT)
    private val lightScores = FloatArray(LightCulling.MAX_LIGHTS_PER_OBJECT)
    private val boundsCenter = Vector3f()
    private val programs = FramePrograms<Shader>()

    /**
     * The environment probe may bake into its own target, so call this before any render pass begins. The tone curve
     * is resolved before the underwater fog, whose colour goes through it.
     */
    fun begin(scene: Scene, camera: CameraComponent, cameraPosition: Vector3f, environment: EnvironmentComponent?) {
        textureCompositor?.process()
        RuntimeMeshPool.shared.beginFrame()
        environmentProbe?.update(environment, scene.getComponent<DayNightCycleComponent>())
        this.camera = camera
        this.cameraPosition.set(cameraPosition)
        this.sun = SceneSun.of(scene)
        this.environment = environment
        this.shadows = GeometryPass.shadowsThisFrame(shadowFrame) // consumed once per frame
        clouds = cloudShadow?.takeIf { it.consume() }
        ToneUniforms.resolve(scene)
        FogUniforms.underwater = underwaterView?.update(
            scene, cameraPosition.x, cameraPosition.y, cameraPosition.z, environment?.runtime?.renderTime() ?: 0f, environment, sun,
        )
        SceneLights.collect(scene, sceneLights, cameraPosition)
        lightBuffer.upload(sceneLights)
        programs.beginFrame()
        transparent.clear()
        began = true
    }

    /** 0: the default program. */
    fun programId(reference: String?): Int = programs.idOf(reference)

    /** [program] must be bound. */
    fun prepare(program: Shader) {
        if (!programs.firstUse(program)) return
        uploadFrame(program)
        meshTrails?.bind(program)
    }

    /** [program] must be bound. */
    fun uploadFrame(program: Shader) {
        val camera = camera ?: return
        program.uploadMat4f(Uniforms.PROJECTION_MATRIX, camera.projection)
        program.uploadMat4f(Uniforms.VIEW_MATRIX, camera.view)
        lightingUniformsLoader.loadCameraPosition(program, cameraPosition)
        lightBuffer.bind(program)
        lightingUniformsLoader.loadLightingUniforms(program, sun, environment, shadows, clouds)
        environmentProbe?.bind(program) ?: run {
            program.uploadInt(Uniforms.ENV_ENABLED, 0)
            EnvironmentProbe.uploadSamplerUnits(program)
        }
    }

    fun selectObjectLights(program: Shader, model: `3dModel`?, transform: Transform) {
        val count = if (model == null) 0 else objectLights(model, transform, objectLights)
        lightBuffer.setObjectLights(program, objectLights, count)
    }

    /** The lights [selectObjectLights] would pick. */
    override fun objectLights(model: `3dModel`, transform: Transform, out: IntArray): Int {
        if (sceneLights.isEmpty()) return 0
        val radius = ModelBounds.of(model).toWorld(transform.worldMatrix, boundsCenter)
        return LightCulling.select(sceneLights, boundsCenter, radius, out, lightScores)
    }

    override fun setObjectLights(program: Shader, lights: IntArray, count: Int) =
        lightBuffer.setObjectLights(program, lights, count)

    /** For draws without a model (water surfaces). */
    fun selectObjectLights(program: Shader, center: Vector3f, radius: Float) {
        val count = if (sceneLights.isEmpty()) 0 else LightCulling.select(sceneLights, center, radius, objectLights, lightScores)
        lightBuffer.setObjectLights(program, objectLights, count)
    }

    fun destroy() {
        transparent.clear()
        lightBuffer.destroy()
        ShadowMatrixUbo.destroy()
        environmentProbe?.destroy()
        meshTrails?.close()
        textureCompositor?.destroy()
        RuntimeMeshPool.shared.clear()
    }
}
