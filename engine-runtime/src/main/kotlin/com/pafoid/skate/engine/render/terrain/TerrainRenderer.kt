package com.pafoid.skate.engine.render.terrain

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainLayer
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.platform.memory.NativeMemory
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.data.VertexLayouts
import com.pafoid.skate.engine.render.lod.LodSettings
import com.pafoid.skate.engine.render.lod.ScreenErrorLod
import com.pafoid.skate.engine.render.material.MaterialAsset
import com.pafoid.skate.engine.render.renderer.RenderTraversal
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.RhiBuffer
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiVertexInput
import com.pafoid.skate.engine.render.rhi.RhiVertexLayout
import com.pafoid.skate.engine.render.state.PipelineCache
import com.pafoid.skate.engine.render.state.PipelineStates
import com.pafoid.skate.engine.render.terrain.deform.TrailFieldTexture
import com.pafoid.skate.engine.render.terrain.deform.TrailPatchMesh
import com.pafoid.skate.engine.terrain.TerrainChunkData
import com.pafoid.skate.engine.terrain.TerrainMacro
import com.pafoid.skate.engine.terrain.TerrainOverview
import com.pafoid.skate.engine.terrain.TerrainWeights
import com.pafoid.skate.engine.terrain.streaming.StreamingUploadQueue
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import org.joml.FrustumIntersection
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector4f
import java.nio.ByteBuffer
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.CompletableFuture
import kotlin.math.sqrt

/**
 * Uploads resident chunks into pooled slots (again when a chunk is replaced or dirty), keeps each chunk's world AABB,
 * LOD errors and current LOD, and draws the visible chunks for the colour, picking and shadow passes.
 */
class TerrainRenderer(
    private val device: () -> RhiDevice = RhiContext::require,
    /** Null: missing. */
    private val material: (String) -> MaterialAsset? = { null },
    /** RGBA8; null: missing. */
    private val decode: (String) -> RgbaImage? = { null },
    private val layerSize: Int = TerrainLayerArrays.DEFAULT_SIZE,
) {

    class Draw(val go: GameObject, val terrain: TerrainComponent, val position: Vector3f)

    class GpuChunk(val data: TerrainChunkData, val slot: ChunkBufferPool.Slot, val errors: FloatArray, val splatLayer: Int) {
        /** The uploaded heights' range, read once per upload: scanning every sample per sync cost a mobile frame ~6 ms. */
        val minHeight: Float = data.minHeight
        val maxHeight: Float = data.maxHeight
        val min = Vector3f()
        val max = Vector3f()
        var lod = -1
    }

    private class Resident(val pool: ChunkBufferPool, val atlas: SplatAtlas) {
        val chunks = IdentityHashMap<TerrainChunkData, GpuChunk>()
        /** By `cz * chunksPerSide + cx`; the far field skips them. */
        val byIndex = HashMap<Int, GpuChunk>()

        /** [chunks] by `cz`, then `cx`: identity-hash order changes between runs, and seams and scatter follow it. */
        val ordered = ArrayList<GpuChunk>()
        var orderStale = false
        var far: FarFieldRenderer? = null
        var macroFor: TerrainOverview? = null
        var macroVersion = Long.MIN_VALUE
        var macroJob: CompletableFuture<*>? = null
        var version = -1L
        var layers: TerrainLayerArrays? = null
        var layersKey: List<TerrainLayer>? = null
        /** The trail patch rebuilds over the new data. */
        var uploadCount = 0L
        var patch: TrailPatch? = null
    }

    /**
     * One grid, stream and index buffer for all pieces, grown when a build needs more. [active] while deep trails lie
     * under it this frame.
     */
    private class TrailPatch {
        val mesh = TrailPatchMesh()
        val deepCache = HashMap<Long, Pair<Long, Boolean>>()
        var grid: RhiBuffer? = null
        var stream: RhiBuffer? = null
        var indices: RhiBuffer? = null
        var input: RhiVertexInput? = null
        var indexStaging: ByteBuffer? = null
        var capacityVertices = 0
        var capacityIndices = 0
        var builtX = Float.NaN
        var builtZ = Float.NaN
        var builtVersion = Long.MIN_VALUE
        var builtUploads = Long.MIN_VALUE
        var active = false
        /** Min x, min z, max x, max z. */
        val rect = Vector4f()

        fun close() {
            input?.close(); grid?.close(); stream?.close(); indices?.close()
            input = null; grid = null; stream = null; indices = null
            indexStaging?.let(NativeMemory::free); indexStaging = null
            capacityVertices = 0; capacityIndices = 0
        }
    }

    private val vec4 = Vector4f()
    private val vec3 = Vector3f()

    private val terrains = IdentityHashMap<TerrainComponent, Resident>()
    private var layout: RhiVertexLayout? = null
    private val colourPipelines = PipelineCache(PipelineStates.TERRAIN, device)
    private val shadowPipelines = PipelineCache(PipelineStates.SHADOW, device)
    private val frustum = FrustumIntersection()
    private val viewProjection = Matrix4f()
    private val corner = Vector3f()
    private val seen = Collections.newSetFromMap(IdentityHashMap<TerrainComponent, Boolean>())

    /** Shared by every terrain. */
    private val trails = TrailFieldTexture(device)

    /** Since [resetCounters]. */
    var chunksDrawn = 0
        private set
    var chunksCulled = 0
        private set

    fun resetCounters() { chunksDrawn = 0; chunksCulled = 0; patchPiecesDrawn = 0 }

    /** Only terrains whose chunks are built, in scene order. */
    fun collect(root: GameObject, out: MutableList<Draw>) {
        out.clear()
        RenderTraversal.forEachRendered(root) { go ->
            val terrain = go.getComponent<TerrainComponent>()?.takeIf { it.enabled && it.runtime.layout != null } ?: return@forEachRendered
            val transform = go.getComponent<Transform>()?.takeIf { it.enabled } ?: return@forEachRendered
            out += Draw(go, terrain, transform.worldMatrix.getTranslation(Vector3f()))
        }
    }

    /** Also releases replaced chunks and refreshes the world AABBs. */
    fun sync(draw: Draw): Collection<GpuChunk> {
        val runtime = draw.terrain.runtime
        val chunkLayout = runtime.layout ?: return emptyList()
        var resident = terrains[draw.terrain]
        if (resident == null || resident.pool.mesh.chunkQuads != chunkLayout.chunkQuads) {
            resident?.let { release(it) }
            val d = device()
            val vertexLayout = layout ?: d.createVertexLayout(VertexLayouts.TERRAIN).also { layout = it }
            resident = Resident(
                ChunkBufferPool(TerrainMeshBuilder(chunkLayout.chunkQuads), d, vertexLayout),
                SplatAtlas(d, chunkLayout.chunkQuads, chunkLayout.chunkCount),
            )
            terrains[draw.terrain] = resident
        }
        if (resident.version != runtime.version || resident.chunks.keys.any { it.dirty }) {
            val current = runtime.chunks
            val keep = Collections.newSetFromMap(IdentityHashMap<TerrainChunkData, Boolean>()).apply { addAll(current) }
            val it = resident.chunks.entries.iterator()
            while (it.hasNext()) {
                val e = it.next()
                if (e.key !in keep) {
                    resident.pool.release(e.value.slot); resident.atlas.release(e.value.splatLayer)
                    resident.byIndex.remove(e.key.cz * chunkLayout.chunksPerSide + e.key.cx)
                    it.remove()
                    resident.orderStale = true
                }
            }
            uploads.removeIf { item -> item.resident === resident && item.data !in keep }
            for (data in current) {
                val existing = resident.chunks[data]
                if (existing != null && !data.dirty) continue
                // Streamed chunks upload within the frame budget; the far field covers them meanwhile
                if (runtime.streamed) {
                    if (!uploads.contains(Upload(resident, data, chunkLayout.chunksPerSide))) {
                        uploads.add(Upload(resident, data, chunkLayout.chunksPerSide), uploadBytes(resident))
                    }
                } else upload(resident, data, chunkLayout.chunksPerSide)
            }
            resident.version = runtime.version
            refreshLayers(resident, draw.terrain)
            if (!runtime.streamed) {
                runtime.macro = TerrainMacro.bake(chunkLayout, current, resident.layers?.averageColors ?: TerrainLayerImages.DEFAULT_COLORS)
            }
        }
        if (runtime.streamed) bakeStreamedMacro(resident, draw.terrain)
        refreshLayers(resident, draw.terrain)
        if (resident.orderStale) {
            resident.ordered.clear()
            resident.ordered.addAll(resident.chunks.values)
            resident.ordered.sortWith(GRID_ORDER)
            resident.orderStale = false
        }
        for (c in resident.ordered) {
            val size = c.data.chunkQuads * c.data.spacing
            c.min.set(draw.position.x + c.data.cornerX, draw.position.y + c.minHeight, draw.position.z + c.data.cornerZ)
            c.max.set(c.min.x + size, draw.position.y + c.maxHeight, c.min.z + size)
        }
        return resident.ordered
    }

    /** Equal when it is the same chunk object of the same terrain. */
    private class Upload(val resident: Resident, val data: TerrainChunkData, val chunksPerSide: Int) {
        override fun equals(other: Any?) = other is Upload && other.resident === resident && other.data === data
        override fun hashCode() = System.identityHashCode(data)
    }

    private val uploads = StreamingUploadQueue<Upload>()

    /** Stats, tests. */
    val pendingUploads: Int get() = uploads.size

    fun setUploadBudget(timeNs: Long, bytes: Long) { uploads.timeBudgetNs = timeNs; uploads.byteBudget = bytes }

    /** Call once per frame before drawing. [budgeted] false uploads every queued chunk (deterministic captures). */
    fun drainUploads(budgeted: Boolean = true): Int {
        val n = uploads.drain(budgeted) { item ->
            // Skip chunks that were evicted or replaced since they were queued
            if (terrains.values.any { it === item.resident }) upload(item.resident, item.data, item.chunksPerSide)
        }
        EngineStats.terrainUploadNs.set(uploads.lastDrainNs)
        EngineStats.terrainGpuBytes.set(terrains.values.sumOf { r -> r.chunks.size.toLong() * uploadBytes(r) })
        return n
    }

    private fun uploadBytes(r: Resident): Long =
        r.pool.mesh.vertexCount.toLong() * TerrainMeshBuilder.STREAM_FLOATS * 4 + 2L * r.atlas.samples * r.atlas.samples * 4

    private fun upload(resident: Resident, data: TerrainChunkData, chunksPerSide: Int) {
        val existing = resident.chunks[data]
        val slot = existing?.slot ?: resident.pool.acquire()
        resident.pool.upload(slot, data)
        val layer = when {
            data.splat == null -> { existing?.let { resident.atlas.release(it.splatLayer) }; -1 }
            existing != null && existing.splatLayer >= 0 -> existing.splatLayer
            else -> resident.atlas.acquire()
        }
        if (layer >= 0) resident.atlas.upload(layer, data)
        val gpu = GpuChunk(data, slot, resident.pool.mesh.lodErrors(data), layer)
        resident.chunks[data] = gpu
        resident.byIndex[data.cz * chunksPerSide + data.cx] = gpu
        resident.uploadCount++
        resident.orderStale = true
        data.dirty = false
    }

    /** On a worker, once per overview. */
    private fun bakeStreamedMacro(resident: Resident, terrain: TerrainComponent) {
        val runtime = terrain.runtime
        val overview = runtime.overview ?: return
        val generator = runtime.generator ?: return
        if (resident.macroFor === overview && resident.macroVersion == runtime.overviewVersion) return
        resident.macroFor = overview
        resident.macroVersion = runtime.overviewVersion
        resident.macroJob?.cancel(true)
        val colours = resident.layers?.averageColors ?: TerrainLayerImages.DEFAULT_COLORS
        resident.macroJob = CompletableFuture.supplyAsync { TerrainMacro.bakeFromOverview(generator, overview, colours) }
            .thenAccept { m -> if (runtime.overview === overview) runtime.macro = m }
    }

    /**
     * Streamed terrains only, once the overview exists. [shader] is the bound colour ([colour]) or picking program;
     * uses the frustum set by [setFrustum].
     */
    fun drawFarField(shader: Shader, draw: Draw, camera: Vector3f, farDistance: Float, colour: Boolean) {
        val runtime = draw.terrain.runtime
        if (!runtime.streamed) return
        val overview = runtime.overview ?: return
        val chunkLayout = runtime.layout ?: return
        val resident = terrains[draw.terrain] ?: return
        val vertexLayout = layout ?: return
        val far = resident.far ?: FarFieldRenderer(device(), vertexLayout).also { resident.far = it }
        far.draw(shader, chunkLayout, overview, runtime.macro, draw.position, camera, farDistance, frustum,
            { cx, cz -> resident.byIndex.containsKey(cz * chunkLayout.chunksPerSide + cx) }, colour, runtime.overviewVersion,
        ) { colourPipelines.get(shader, vertexLayout) }
    }

    private fun refreshLayers(resident: Resident, terrain: TerrainComponent) {
        val key = terrain.effectiveLayers()
        if (resident.layers != null && key == resident.layersKey) return
        resident.layers?.close()
        resident.layers = TerrainLayerArrays(device(), TerrainLayerImages.buildAll(key, layerSize, material, decode), layerSize)
        resident.layersKey = key
    }

    /** Set by the pass each frame. */
    var snowCover = 0f
    private val snowUniform = Vector4f()

    fun bindMaterials(shader: Shader, draw: Draw) {
        val resident = terrains[draw.terrain] ?: return
        val layers = resident.layers ?: return
        val cmd = device().commandList()
        cmd.setTexture(UNIT_SPLAT_0, resident.atlas.first); cmd.setTexture(UNIT_SPLAT_1, resident.atlas.second)
        cmd.setTexture(UNIT_ALBEDO, layers.albedo); cmd.setTexture(UNIT_NORMAL, layers.normal); cmd.setTexture(UNIT_ORM, layers.orm)
        shader.uploadInt(Uniforms.TERRAIN_SPLAT_0, UNIT_SPLAT_0); shader.uploadInt(Uniforms.TERRAIN_SPLAT_1, UNIT_SPLAT_1)
        shader.uploadInt(Uniforms.TERRAIN_ALBEDO, UNIT_ALBEDO); shader.uploadInt(Uniforms.TERRAIN_NORMAL, UNIT_NORMAL)
        shader.uploadInt(Uniforms.TERRAIN_ORM, UNIT_ORM)
        // The far field binds the macro map; detail chunks still need uMacro off the splat arrays' units
        shader.uploadInt(Uniforms.TERRAIN_MACRO, UNIT_MACRO)
        shader.uploadFloat(Uniforms.TERRAIN_CHUNK_QUADS, resident.pool.mesh.chunkQuads.toFloat())
        val l = draw.terrain.effectiveLayers()
        fun tiling(i: Int) = l.getOrNull(i)?.tilingMetres?.coerceAtLeast(0.01f) ?: 4f
        fun tri(i: Int) = if (l.getOrNull(i)?.triplanar == true) 1f else 0f
        shader.uploadVec4f(Uniforms.TERRAIN_TILING_A, vec4.set(tiling(0), tiling(1), tiling(2), tiling(3)))
        shader.uploadVec4f(Uniforms.TERRAIN_TILING_B, vec4.set(tiling(4), tiling(5), tiling(6), tiling(7)))
        shader.uploadVec4f(Uniforms.TERRAIN_TRIPLANAR_A, vec4.set(tri(0), tri(1), tri(2), tri(3)))
        shader.uploadVec4f(Uniforms.TERRAIN_TRIPLANAR_B, vec4.set(tri(4), tri(5), tri(6), tri(7)))
        shader.uploadInt(Uniforms.TERRAIN_BIOME_DEBUG, if (TerrainDebug.showBiomes) 1 else 0)
        for (b in 0 until TerrainWeights.LAYERS) {
            val c = draw.terrain.biomes.getOrNull(b)?.debugColor
            shader.uploadVec3f(Uniforms.TERRAIN_BIOME_COLORS[b], if (c != null && c.size >= 3) vec3.set(c[0], c[1], c[2]) else vec3.set(1f, 0f, 1f))
        }
        // The depth field, or a zero texture with an empty window
        cmd.setTexture(UNIT_TRAIL, trails.texture)
        shader.uploadInt(Uniforms.TERRAIN_TRAIL_FIELD, UNIT_TRAIL)
        shader.uploadVec4f(Uniforms.TERRAIN_TRAIL_WINDOW, vec4.set(trails.minX, trails.minZ, trails.sideMetres, TrailFieldTexture.MAX_DEPTH))
        // SnowCover.weight in the shader, the terrain's snow layer if it has one
        val heightScale = draw.terrain.runtime.key?.heightScale ?: draw.terrain.heightScaleMetres
        val snowLayer = if (snowCover > 0f) l.indices.firstOrNull { i -> i < TerrainWeights.LAYERS && l[i].surfaceType(i).id == SurfaceTypes.SNOW.id } ?: -1 else -1
        shader.uploadVec4f(Uniforms.TERRAIN_SNOW, snowUniform.set(snowCover, heightScale, snowLayer.toFloat(), 0f))
        // Surface debug view: the shader tints by the dominant layer
        val surfaces = SurfaceDebugView.enabled
        shader.uploadInt(Uniforms.TERRAIN_SURFACE_DEBUG, if (surfaces) 1 else 0)
        if (surfaces) for (i in 0 until TerrainWeights.LAYERS) {
            val s = l.getOrNull(i)?.surfaceType(i) ?: SurfaceTypes.forLayerRole(i)
            shader.uploadVec3f(Uniforms.TERRAIN_SURFACE_COLORS[i], vec3.set(s.debugRed, s.debugGreen, s.debugBlue))
        }
    }

    /** Uploads newly exposed strips and changed tiles only. Call once per frame before [bindMaterials]. */
    fun updateTrails(draws: List<Draw>, camera: Vector3f) {
        trails.begin()
        var tiles = 0
        for (d in draws) {
            trails.add(d.terrain.runtime.trails, d.position.x, d.position.z)
            tiles += d.terrain.runtime.trails.tileCount
        }
        EngineStats.trailTiles.set(tiles)
        trails.update(camera.x, camera.z)
    }

    /** Removed or disabled terrains. */
    fun retain(draws: List<Draw>) {
        seen.clear()
        draws.forEach { seen += it.terrain }
        val it = terrains.entries.iterator()
        while (it.hasNext()) { val e = it.next(); if (e.key !in seen) { release(e.value); it.remove() } }
    }

    fun setFrustum(projection: Matrix4f, view: Matrix4f) { frustum.set(viewProjection.set(projection).mul(view)) }
    fun setFrustum(viewProjection: Matrix4f) { frustum.set(viewProjection) }

    /**
     * [shader] is bound with frame uniforms uploaded. LOD per chunk from the screen error at its nearest point to
     * [camera]; [fixedLod] forces a level (picking); [shadow] uses the depth-only pipeline.
     */
    fun drawChunks(
        shader: Shader, draw: Draw, chunks: Collection<GpuChunk>, camera: Vector3f, projectionScale: Float,
        lodBias: Int = 0, fixedLod: Int = -1, shadow: Boolean = false,
    ) {
        val vertexLayout = layout ?: return
        val pipeline = (if (shadow) shadowPipelines else colourPipelines).get(shader, vertexLayout) ?: return
        val resident = terrains[draw.terrain] ?: return
        val pool = resident.pool
        val cmd = device().commandList()
        cmd.setPipeline(pipeline)
        shader.uploadFloat(Uniforms.TERRAIN_SPACING, draw.terrain.runtime.layout?.spacing ?: 1f)
        // Real trail depth in the colour pass only: LOD 0 sinks, the patch replaces deep-trail ground
        val colour = !shadow && fixedLod < 0
        val geometry = colour && TerrainDebug.trailGeometry
        val patch = if (geometry) updatePatch(resident, draw, camera) else null
        if (colour) shader.uploadInt(Uniforms.TERRAIN_TRAIL_PATCH_MODE, 0)
        val lodSettings = LodSettings.current() // Project-wide error scale and bias
        for (c in chunks) {
            if (!frustum.testAab(c.min.x, c.min.y - SKIRT_MARGIN, c.min.z, c.max.x, c.max.y, c.max.z)) { chunksCulled++; continue }
            val lod = when {
                fixedLod >= 0 -> fixedLod
                else -> {
                    val selected = TerrainLod.select(c.errors, distanceTo(c, camera), projectionScale, c.lod, lodSettings.pixelErrorScale)
                    if (!shadow) c.lod = selected
                    selected + lodBias + lodSettings.bias
                }
            }.coerceIn(0, pool.mesh.lodCount - 1)
            shader.uploadVec3f(Uniforms.TERRAIN_CORNER, corner.set(c.min.x, draw.position.y, c.min.z))
            if (colour) {
                shader.uploadInt(Uniforms.TERRAIN_SPLAT_LAYER, c.splatLayer)
                shader.uploadInt(Uniforms.TERRAIN_TRAIL_DISPLACE, if (geometry && lod == 0) 1 else 0)
                val covered = patch != null && patch.mesh.pieces.any { it.cx == c.data.cx && it.cz == c.data.cz }
                shader.uploadVec4f(Uniforms.TERRAIN_TRAIL_PATCH, if (covered) patch!!.rect else NO_PATCH)
            }
            shader.uploadFloat(Uniforms.TERRAIN_SKIRT_DROP, TerrainLod.skirtDrop(c.errors, lod))
            cmd.setVertexInput(c.slot.inputs[lod])
            cmd.drawIndexed(pool.lodIndexCounts[lod])
            chunksDrawn++
            EngineStats.terrainTriangles.addAndGet(pool.lodIndexCounts[lod] / 3)
        }
        if (patch != null) drawPatch(shader, resident, draw, patch)
        if (colour) {
            // The far field draws next with this program: nothing sinks or is clipped there
            shader.uploadInt(Uniforms.TERRAIN_TRAIL_DISPLACE, 0)
            shader.uploadVec4f(Uniforms.TERRAIN_TRAIL_PATCH, NO_PATCH)
        }
    }

    /** Stats, tests. */
    var patchPiecesDrawn = 0
        private set

    /**
     * Active when deep trails (snow, mud) lie in the square under the camera; rebuilt when the camera crosses a
     * [TrailPatchMesh.SNAP] step or chunks changed. Null when there is nothing to draw.
     */
    private fun updatePatch(resident: Resident, draw: Draw, camera: Vector3f): TrailPatch? {
        val runtime = draw.terrain.runtime
        val chunkLayout = runtime.layout ?: return null
        if (runtime.trails.tileCount == 0) { resident.patch?.active = false; return null }
        val p = resident.patch ?: TrailPatch().also { resident.patch = it }
        TrailPatchMesh.origin(camera.x - draw.position.x, camera.z - draw.position.z, origin)
        p.active = TrailPatchMesh.deepTrailsIn(runtime.trails, origin[0], origin[1], p.deepCache)
        if (!p.active) return null
        if (origin[0] != p.builtX || origin[1] != p.builtZ || runtime.version != p.builtVersion || resident.uploadCount != p.builtUploads) {
            p.builtX = origin[0]; p.builtZ = origin[1]; p.builtVersion = runtime.version; p.builtUploads = resident.uploadCount
            p.mesh.build(origin[0], origin[1], chunkLayout) { cx, cz -> resident.byIndex[cz * chunkLayout.chunksPerSide + cx]?.data }
            uploadPatch(p)
        }
        if (p.mesh.pieces.isEmpty()) return null
        p.rect.set(draw.position.x + origin[0], draw.position.z + origin[1], draw.position.x + origin[0] + TrailPatchMesh.SIDE, draw.position.z + origin[1] + TrailPatchMesh.SIDE)
        return p
    }

    private val origin = FloatArray(2)

    private fun uploadPatch(p: TrailPatch) {
        val m = p.mesh
        if (m.vertexCount == 0) return
        val d = device()
        val vertexLayout = layout ?: return
        if (m.vertexCount > p.capacityVertices || m.indexCount > p.capacityIndices) {
            p.close()
            p.capacityVertices = m.grid.size / 3
            p.capacityIndices = m.indices.size
            p.grid = d.createBuffer(BufferUsage.VERTEX, BufferUpdate.DYNAMIC, FloatArray(p.capacityVertices * 3))
            p.stream = d.createBuffer(BufferUsage.VERTEX, BufferUpdate.DYNAMIC, FloatArray(p.capacityVertices * TrailPatchMesh.STREAM_FLOATS))
            p.indices = d.createBuffer(BufferUsage.INDEX, BufferUpdate.DYNAMIC, IntArray(p.capacityIndices))
            p.input = d.createVertexInput(vertexLayout, listOf(p.grid!!, p.stream!!), p.indices)
            p.indexStaging = NativeMemory.alloc(p.capacityIndices * Int.SIZE_BYTES)
        }
        p.grid!!.update(0L, m.grid)
        p.stream!!.update(0L, m.stream)
        val staging = p.indexStaging!!
        staging.clear()
        staging.asIntBuffer().put(m.indices, 0, m.indexCount)
        staging.limit(m.indexCount * Int.SIZE_BYTES)
        p.indices!!.update(0L, staging)
    }

    private fun drawPatch(shader: Shader, resident: Resident, draw: Draw, p: TrailPatch) {
        val input = p.input ?: return
        val chunkLayout = draw.terrain.runtime.layout ?: return
        val cmd = device().commandList()
        shader.uploadInt(Uniforms.TERRAIN_TRAIL_PATCH_MODE, 1)
        shader.uploadInt(Uniforms.TERRAIN_TRAIL_DISPLACE, 1)
        shader.uploadVec4f(Uniforms.TERRAIN_TRAIL_PATCH, p.rect)
        shader.uploadFloat(Uniforms.TERRAIN_SKIRT_DROP, 0f)
        cmd.setVertexInput(input)
        for (piece in p.mesh.pieces) {
            val c = resident.byIndex[piece.cz * chunkLayout.chunksPerSide + piece.cx] ?: continue
            shader.uploadVec3f(Uniforms.TERRAIN_CORNER, corner.set(c.min.x, draw.position.y, c.min.z))
            shader.uploadFloat(Uniforms.TERRAIN_SPACING, c.data.spacing)
            shader.uploadInt(Uniforms.TERRAIN_SPLAT_LAYER, c.splatLayer)
            cmd.drawIndexed(piece.indexCount, piece.firstIndex)
            patchPiecesDrawn++
            EngineStats.terrainTriangles.addAndGet(piece.indexCount / 3)
        }
        shader.uploadInt(Uniforms.TERRAIN_TRAIL_PATCH_MODE, 0)
    }

    /** To the nearest point of [c]'s box. */
    fun distanceTo(c: GpuChunk, camera: Vector3f): Float {
        val dx = maxOf(c.min.x - camera.x, 0f, camera.x - c.max.x)
        val dy = maxOf(c.min.y - camera.y, 0f, camera.y - c.max.y)
        val dz = maxOf(c.min.z - camera.z, 0f, camera.z - c.max.z)
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    fun projectionScale(camera: CameraComponent) = ScreenErrorLod.projectionScale(camera)

    private fun release(resident: Resident) {
        uploads.removeIf { it.resident === resident }
        resident.macroJob?.cancel(true)
        resident.far?.close()
        resident.pool.close(); resident.atlas.close(); resident.layers?.close(); resident.chunks.clear(); resident.byIndex.clear(); resident.ordered.clear()
        resident.patch?.close(); resident.patch = null
    }

    fun destroy() {
        terrains.values.forEach(::release)
        terrains.clear()
        layout?.close(); layout = null
        colourPipelines.close(); shadowPipelines.close()
        trails.close()
    }

    companion object {
        /** Row by row, `cz * chunksPerSide + cx`: the order [sync] returns. */
        internal val GRID_ORDER: Comparator<GpuChunk> = compareBy<GpuChunk> { it.data.cz }.thenBy { it.data.cx }

        /** Material slots meshes use, free while terrain draws. */
        const val UNIT_SPLAT_0 = 0
        const val UNIT_SPLAT_1 = 1
        const val UNIT_ALBEDO = 2
        const val UNIT_NORMAL = 3
        const val UNIT_ORM = 4

        /**
         * Its own unit: sharing one with the splat sampler2DArray fails validation, and strict drivers then drop every
         * chunk draw. Clear of shadows (5, 6) and IBL (7–9).
         */
        const val UNIT_MACRO = 10

        /** On its own unit after the macro map. */
        const val UNIT_TRAIL = 11

        /** No chunk fragment is under the trail patch. */
        private val NO_PATCH = Vector4f()

        /** Skirts hang below the chunk's lowest sample; the culling box extends down by this much. */
        const val SKIRT_MARGIN = 8f
    }
}

/** The editor toggles them. */
object TerrainDebug {
    @Volatile
    var showBiomes = false

    /** Off leaves shading-only depth, for comparisons. */
    @Volatile
    var trailGeometry = true
}
