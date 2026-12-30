package com.pafoid.skate.engine.render.terrain.deform

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.lighting.ModelBounds
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.terrain.surface.MeshTrails
import com.pafoid.skate.engine.terrain.surface.TrailStore
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector4f
import kotlin.math.floor

/**
 * The window of [MeshTrails] around the camera and the meshes that show it. Without trails it creates no texture and
 * asks for no program.
 * @param program the program that draws trails for a material's shader (null: the default one). It returns null when
 *   that shader does not handle them: the mesh then draws without.
 */
class MeshTrailField(
    private val device: () -> RhiDevice = { RhiContext.require() },
    private val program: (String?) -> Shader? = { null },
) : AutoCloseable {
    private var field: TrailFieldTexture? = null
    private var store: TrailStore? = null
    private val programs = HashSet<Shader>()
    private val center = Vector3f()
    private val window = Vector4f()

    /** Once per frame, before the pass begins: it uploads. */
    fun update(trails: TrailStore, camera: Vector3f) {
        programs.clear()
        store = trails.takeIf { it.tileCount > 0 }
        EngineStats.meshTrailTiles.set(trails.tileCount)
        EngineStats.meshTrailTexelsUploaded.set(0)
        if (store == null) return
        val current = field?.takeIf { it.size == MeshTrailSettings.windowTexels } ?: run {
            field?.close()
            TrailFieldTexture(device, MeshTrailSettings.windowTexels).also { field = it }
        }
        current.begin()
        current.add(trails, 0f, 0f)
        EngineStats.meshTrailTexelsUploaded.set(current.update(camera.x, camera.z))
    }

    /** Null: [mesh] draws as if it took no trails. It asks, and something is pressed near it in the window. */
    fun programFor(go: GameObject, mesh: RenderComponent, world: Matrix4f): Shader? {
        val trails = store?.takeIf { mesh.receiveTrails && MeshTrails.asks(go) } ?: return null
        val pressed = field?.let { isPressed(trails, it, mesh, world) } == true
        return if (pressed) program(mesh.material?.shader)?.also(programs::add) else null
    }

    private fun isPressed(
        trails: TrailStore, shown: TrailFieldTexture, mesh: RenderComponent, world: Matrix4f,
    ): Boolean {
        val radius = ModelBounds.of(mesh.model ?: return false).toWorld(world, center)
        val side = shown.sideMetres
        val xs = tile(maxOf(center.x - radius, shown.minX))..tile(minOf(center.x + radius, shown.minX + side))
        val zs = tile(maxOf(center.z - radius, shown.minZ))..tile(minOf(center.z + radius, shown.minZ + side))
        return zs.any { z -> xs.any { x -> trails.tile(x, z) != null } }
    }

    private fun tile(metres: Float): Int = floor(metres / TrailStore.TILE_METRES).toInt()

    /** Does nothing for a [shader] that [programFor] did not return this frame. It must be bound. */
    fun bind(shader: Shader) {
        val shown = field ?: return
        if (shader !in programs) return
        device().commandList().setTexture(UNIT, shown.texture)
        shader.uploadInt(Uniforms.TERRAIN_TRAIL_FIELD, UNIT)
        window.set(shown.minX, shown.minZ, shown.sideMetres, TrailFieldTexture.MAX_DEPTH)
        shader.uploadVec4f(Uniforms.TERRAIN_TRAIL_WINDOW, window)
        shader.uploadInt(Uniforms.TRAIL_FAST, if (shown.size < DeformationField.DEFAULT_SIZE) 1 else 0)
    }

    override fun close() {
        field?.close()
        field = null
        store = null
        programs.clear()
    }

    private companion object {
        /** After the material, shadow and environment maps. */
        const val UNIT = 11
    }
}

/** Engine-wide; [com.pafoid.skate.engine.render.MobileQualityTier] lowers it on phones. */
object MeshTrailSettings {
    /** Side of the window in 5 cm texels. Below the default a mesh also reads it three times a pixel, not five. */
    @Volatile
    var windowTexels: Int = DeformationField.DEFAULT_SIZE
}
