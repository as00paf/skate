package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.FrameBuffer
import com.pafoid.skate.engine.render.graph.RenderResourceIds
import com.pafoid.skate.engine.render.renderer.ShadowCasterSource
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.shadow.LocalShadowVolume
import com.pafoid.skate.engine.render.shadow.ShadowSignature
import com.pafoid.skate.engine.render.terrain.TerrainRenderer
import com.pafoid.skate.engine.render.terrain.TerrainScatterRenderer
import com.pafoid.skate.engine.terrain.TerrainChunkData
import com.pafoid.skate.engine.utils.EntityIdEncoder
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import org.joml.Matrix4f
import org.joml.Vector3f
import java.util.Collections
import java.util.IdentityHashMap

/**
 * After the geometry pass, lit by the frame's [SceneFrame]. Also feeds picking ([drawPicking], LOD 2) and shadows
 * ([shadowCaster]).
 */
class TerrainPass(
    private val shader: () -> Shader?,
    private val pickingShader: () -> Shader?,
    private val depthShader: () -> Shader?,
    private val renderer: TerrainRenderer,
    private val frameBuffer: FrameBuffer,
    private val sceneFrame: SceneFrame,
    private val cameraManager: CameraManager,
    private val useFbo: Boolean = true,
    private val device: () -> RhiDevice = RhiContext::require,
    /** Null draws no scatter. */
    private val scatter: TerrainScatterRenderer? = null,
    private val scatterShader: () -> Shader? = { null },
    private val scatterPickingShader: () -> Shader? = { null },
    private val scatterShadowShader: () -> Shader? = { null },
) : BaseRenderPass() {

    override val name: String = "TerrainPass"
    override val inputs: Set<String> = setOf(RenderResourceIds.SHADOW_MAP, RenderResourceIds.LOCAL_SHADOW_MAP, RenderResourceIds.SCENE_COLOR, RenderResourceIds.SCENE_DEPTH)
    override val optionalInputs: Set<String> = setOf(RenderResourceIds.SHADOW_MAP, RenderResourceIds.LOCAL_SHADOW_MAP)
    override val outputs: Set<String> = setOf(RenderResourceIds.SCENE_COLOR, RenderResourceIds.SCENE_DEPTH)
    override val description: String = "Renders terrain chunks with LOD and skirts"

    private val draws = ArrayList<TerrainRenderer.Draw>()
    private val cameraPosition = Vector3f()
    private val center = Vector3f()
    private val presentedViewport = PresentedViewport()

    /** Capped by the camera's far plane. */
    var farDistance: Float = 4000f

    /** Deterministic captures: every queued chunk uploads this frame, whatever the time budget says. */
    var unbudgetedUploads = false

    override fun prepare() {
        // Budgeted uploads of streamed chunks, before anything draws this frame
        renderer.drainUploads(budgeted = !unbudgetedUploads)
    }

    override fun execute(scene: Scene) {
        renderer.collect(scene, draws)
        renderer.retain(draws)
        if (draws.isEmpty() || !sceneFrame.began) return
        val program = shader() ?: return
        val camera = cameraManager.camera
        cameraManager.transform.worldMatrix.getTranslation(cameraPosition)
        // Trail uploads happen outside the render pass
        renderer.updateTrails(draws, cameraPosition)
        val cmd = device().commandList()
        cmd.beginPass(if (useFbo) frameBuffer.target else null, viewport = presentedViewport.of(frameBuffer, useFbo))
        program.start()
        sceneFrame.prepare(program)
        renderer.setFrustum(camera.projection, camera.view)
        renderer.resetCounters()
        val scale = renderer.projectionScale(camera)
        renderer.snowCover = scene.getComponent<EnvironmentComponent>()?.takeIf { it.enabled }?.snowCover ?: 0f
        for (draw in draws) {
            val chunks = renderer.sync(draw)
            renderer.bindMaterials(program, draw)
            program.uploadFloat(Uniforms.SELECTED, SelectionHighlight.stateOf(draw.go, scene))
            program.uploadFloat(Uniforms.TERRAIN_BASE, draw.position.y)
            val half = (draw.terrain.runtime.layout?.half ?: 0f)
            sceneFrame.selectObjectLights(program, center.set(draw.position), half * 1.42f)
            renderer.drawChunks(program, draw, chunks, cameraPosition, scale)
            renderer.drawFarField(program, draw, cameraPosition, minOf(farDistance, camera.farPlane), colour = true)
        }
        program.stop()
        drawScatter()
        cmd.endPass()
    }

    private val resident = ArrayList<TerrainChunkData>()

    private fun drawScatter() {
        val s = scatter ?: return
        resident.clear()
        for (d in draws) resident += d.terrain.runtime.chunks
        s.retain(resident)
        val program = scatterShader() ?: return
        val camera = cameraManager.camera
        program.start()
        sceneFrame.prepare(program)
        program.uploadFloat(Uniforms.SELECTED, 0f)
        // The geometry pass's instanced meshes share this program and leave their own texture scale on it
        program.uploadFloat(Uniforms.TEXTURE_SCALE, 1f)
        s.setFrustum(camera.projection, camera.view)
        s.resetCounters()
        for (draw in draws) {
            val rules = draw.terrain.runtime.generator?.scatterEntries ?: continue
            if (rules.isEmpty()) continue
            sceneFrame.selectObjectLights(program, center.set(draw.position), (draw.terrain.runtime.layout?.half ?: 0f) * 1.42f)
            for (c in renderer.sync(draw)) s.draw(program, c.data, rules, draw.position, c.min, c.max, cameraPosition, runtime = draw.terrain.runtime)
        }
        program.stop()
    }

    fun drawPicking(scene: Scene) {
        val program = pickingShader() ?: return
        // Same targets as mesh picking: rendered, unlocked, not NonPickable
        pickable.clear()
        PickingPass.forEachPickable(scene) { go -> if (go.getComponent<TerrainComponent>() != null) pickable += go }
        if (pickable.isEmpty()) return
        renderer.collect(scene, draws)
        draws.retainAll { it.go in pickable }
        if (draws.isEmpty()) return
        val camera = cameraManager.camera
        cameraManager.transform.worldMatrix.getTranslation(cameraPosition)
        program.start()
        program.uploadMat4f(Uniforms.PROJECTION_MATRIX, camera.projection)
        program.uploadMat4f(Uniforms.VIEW_MATRIX, camera.view)
        renderer.setFrustum(camera.projection, camera.view)
        for (draw in draws) {
            program.uploadFloat(Uniforms.ENTITY_ID, EntityIdEncoder.encode(draw.go.uId))
            renderer.drawChunks(program, draw, renderer.sync(draw), cameraPosition, 1f, fixedLod = PICKING_LOD)
            renderer.drawFarField(program, draw, cameraPosition, minOf(farDistance, camera.farPlane), colour = false)
        }
        program.stop()
        val s = scatter
        val itemProgram = scatterPickingShader()
        if (s != null && itemProgram != null) {
            itemProgram.start()
            itemProgram.uploadMat4f(Uniforms.PROJECTION_MATRIX, camera.projection)
            itemProgram.uploadMat4f(Uniforms.VIEW_MATRIX, camera.view)
            itemProgram.uploadBoolean(Uniforms.USE_BATCH, false)
            s.setFrustum(camera.projection, camera.view)
            for (draw in draws) {
                val rules = draw.terrain.runtime.generator?.scatterEntries ?: continue
                itemProgram.uploadFloat(Uniforms.ENTITY_ID, EntityIdEncoder.encode(draw.go.uId))
                for (c in renderer.sync(draw)) s.draw(itemProgram, c.data, rules, draw.position, c.min, c.max, cameraPosition, simple = true, runtime = draw.terrain.runtime)
            }
            itemProgram.stop()
        }
        draws.clear()
    }

    private val pickable = Collections.newSetFromMap(IdentityHashMap<GameObject, Boolean>())

    /**
     * At the LOD the camera draws: a coarser caster stands above the drawn surface wherever it is concave, and the
     * terrain shadows itself in blotches along its slopes.
     */
    val shadowCaster = object : ShadowCasterSource {
        private val casters = ArrayList<TerrainRenderer.Draw>()
        private val camera = Vector3f()

        override fun collect(root: GameObject) {
            renderer.collect(root, casters)
            casters.removeAll { !it.terrain.castShadows }
        }

        override fun signature(seed: Long): Long {
            var h = seed
            for (d in casters) {
                h = ShadowSignature.mix(h, System.identityHashCode(d.terrain))
                h = ShadowSignature.mix(h, d.terrain.runtime.version)
                h = ShadowSignature.mix(h, d.position.x); h = ShadowSignature.mix(h, d.position.y); h = ShadowSignature.mix(h, d.position.z)
            }
            return h
        }

        override fun reaches(volume: LocalShadowVolume): Boolean = casters.isNotEmpty()

        override fun draw(lightMatrix: Matrix4f) {
            if (casters.isEmpty()) return
            val program = depthShader() ?: return
            cameraManager.transform.worldMatrix.getTranslation(camera)
            val cam = cameraManager.camera
            val scale = renderer.projectionScale(cam)
            program.start()
            program.uploadMat4f(Uniforms.LIGHT_SPACE_MATRIX, lightMatrix)
            renderer.setFrustum(lightMatrix)
            for (d in casters) renderer.drawChunks(program, d, renderer.sync(d), camera, scale, shadow = true)
            val s = scatter ?: return
            val itemProgram = scatterShadowShader() ?: return
            itemProgram.start()
            itemProgram.uploadMat4f(Uniforms.LIGHT_SPACE_MATRIX, lightMatrix)
            s.setFrustum(lightMatrix)
            for (d in casters) {
                val rules = d.terrain.runtime.generator?.scatterEntries ?: continue
                for (c in renderer.sync(d)) s.drawShadow(itemProgram, c.data, rules, d.position, c.min, c.max, camera, runtime = d.terrain.runtime)
            }
        }
    }

    fun destroy() {
        renderer.destroy()
        scatter?.destroy()
    }
}

private const val PICKING_LOD = 2
