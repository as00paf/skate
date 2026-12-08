package com.pafoid.skate.engine.render.vegetation

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.FoliageComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.instancing.InstanceBatch
import com.pafoid.skate.engine.render.instancing.InstancePacking
import com.pafoid.skate.engine.render.renderer.ModelRenderer
import com.pafoid.skate.engine.render.renderer.RenderTraversal
import com.pafoid.skate.engine.render.shadow.ShadowSignature
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import org.joml.FrustumIntersection
import org.joml.Matrix4f
import org.joml.Vector2f
import org.joml.Vector3f
import java.util.IdentityHashMap
import kotlin.math.sqrt

/**
 * Draws [FoliageComponent] patches instanced (REN-29 §4.2). Per patch and layer:
 * - **Grass**: one static [InstanceBatch] per cell, uploaded once when the cell is placed; one draw per visible cell.
 *   Thinning with distance happens in the vertex shader (`uFoliageFade`), and cells beyond the fade end are skipped.
 * - **Meshes** (trees, bushes): every frame [update] picks each instance's LOD by projected size ([VegetationLod],
 *   with hysteresis) and buckets the visible ones into one stream batch per LOD and mesh part, so one draw per part ×
 *   LOD. A LOD change cross-fades over [FADE_SECONDS] with a screen-door dither (`lodFade`), drawing the instance in
 *   both LODs meanwhile. Shadow casters use a LOD one coarser; instances at LOD ≥ 2 and grass never cast.
 *
 * Types, models and grass meshes are cached; [destroy] frees every GPU resource.
 */
class VegetationRenderer(
    private val modelRenderer: ModelRenderer,
    private val vaoLoader: () -> VAOLoader?,
    /** A `.skfoliage` by path (null: missing; the layer draws nothing). */
    private val loadType: (String) -> FoliageType? = { null },
    private val loadModel: (String) -> `3dModel`? = { null },
    private val loadMaterial: (String) -> Material? = { null },
    private val loadTexture: (String) -> Texture? = { null },
    /** Bumped when a `.skfoliage` changes (hot reload): its type is prepared again and its patches rebuilt. */
    private val typeVersion: (String) -> Long = { 0L },
) {
    /** A type ready to draw: per LOD, its parts with their materials; bounds for LOD selection and the wind bend. */
    class Prepared(
        val type: FoliageType,
        val lods: List<List<Pair<MeshPart, Material>>>,
        val minScreen: FloatArray,
        /** Bounding sphere radius at scale 1. */
        val radius: Float,
        /** Model-space root height and height (`uWindHeight`). */
        val rootY: Float,
        val height: Float,
        /** The far LOD (REN-29 §4.3): when set, it is the last entry of [lods], after the mesh LODs. */
        val impostor: ImpostorFrame? = null,
    ) {
        val isGrass: Boolean get() = type.kind == FoliageKind.GRASS

        /** Mesh LODs in [lods] (all of them but the impostor). */
        val meshLods: Int get() = if (impostor != null) lods.size - 1 else lods.size
    }

    /**
     * A patch being drawn this frame: a [FoliageComponent]'s cells, or one terrain chunk's foliage scatter. [key]
     * identifies its cached batches, [go] is what a click selects, [layerTypes] holds the cell layers' `.skfoliage`
     * (null: the layer is not vegetation), and a new [version] rebuilds the batches.
     */
    class Draw(val key: Any, val go: GameObject, val cells: List<FoliageCell>, val layerTypes: List<String?>, val version: Int)

    private class CellState(val cell: FoliageCell, layerCount: Int) {
        /** Grass layers: static batches, one per part. */
        val grass = arrayOfNulls<List<InstanceBatch>>(layerCount)
        /** Mesh layers: per instance, current LOD, previous LOD and cross-fade progress (0..1). */
        val lod = arrayOfNulls<IntArray>(layerCount)
        val previous = arrayOfNulls<IntArray>(layerCount)
        val fade = arrayOfNulls<FloatArray>(layerCount)
        val min = Vector3f()
        val max = Vector3f()
        var visible = false
    }

    private class PatchState(
        val version: Int,
        val layerTypes: List<String?>,
        val prepared: List<Prepared?>,
        val cells: List<CellState>,
    ) {
        /** Mesh layers: per LOD, one batch per part (colour pass) ... */
        val colour = arrayOfNulls<List<List<InstanceBatch>>>(prepared.size)
        /** ... and for the shadow casters. */
        val shadow = arrayOfNulls<List<List<InstanceBatch>>>(prepared.size)
        val centre = Vector3f()
        var radius = 0f
        var shadowHash = 0L
        /** False until the first [update]: a new or rebuilt patch appears at once instead of fading in. */
        var shown = false

        fun close() {
            for (c in cells) c.grass.forEach { it?.forEach(InstanceBatch::close) }
            colour.forEach { l -> l?.forEach { it.forEach(InstanceBatch::close) } }
            shadow.forEach { l -> l?.forEach { it.forEach(InstanceBatch::close) } }
        }
    }

    private val patches = IdentityHashMap<Any, PatchState>()
    private val seen = java.util.Collections.newSetFromMap(IdentityHashMap<Any, Boolean>())
    private val position = Vector3f()

    /** Foliage scatter rules of terrains, as one patch per resident chunk (REN-29 §4.5). */
    val terrainFoliage = TerrainFoliage()
    private class TypeEntry(val version: Long, val prepared: Prepared?)
    private val types = HashMap<String, TypeEntry>()
    private val grassMeshes = HashMap<GrassParams, MeshPart>()
    private var quad: MeshPart? = null
    private val frustum = FrustumIntersection()
    private val viewProjection = Matrix4f()
    private val vec2 = Vector2f()
    private val impostorFrame = Vector3f()
    private val centre = Vector3f()
    private var lastTime = Float.NaN

    /** Patches collected by the last [collect]. */
    val draws = ArrayList<Draw>()

    /** Grass is drawn up to this distance, thinning out from half of it (m, quality-scaled by the pass). */
    var grassFadeEnd = DEFAULT_GRASS_DISTANCE

    /** Instances and draws of the last colour pass (stats, tests). */
    var instancesDrawn = 0
        private set
    var drawsIssued = 0
        private set

    /** Every rendered, enabled patch under [root] with placed cells, and the foliage of every terrain's resident chunks. */
    fun collect(root: GameObject): List<Draw> {
        draws.clear()
        terrainFoliage.beginCollect()
        RenderTraversal.forEachRendered(root) { go ->
            go.getComponent<FoliageComponent>()?.takeIf { it.enabled }?.let { foliage ->
                val runtime = foliage.runtime
                if (runtime.cells.isNotEmpty()) draws += Draw(foliage, go, runtime.cells, foliage.effectiveLayers().map { it.foliageType }, runtime.version)
            }
            go.getComponent<TerrainComponent>()?.takeIf { it.enabled && it.runtime.layout != null }?.let { terrain ->
                val transform = go.getComponent<Transform>()?.takeIf { it.enabled } ?: return@let
                terrainFoliage.collect(go, terrain, transform.worldMatrix.getTranslation(position), draws)
            }
        }
        terrainFoliage.endCollect()
        // Patches gone or emptied free their batches
        seen.clear()
        for (d in draws) seen += d.key
        val it = patches.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            if (e.key !in seen) { e.value.close(); it.remove() }
        }
        // Types are loaded here, before any pass binds a target: a first use in the editor may bake an impostor (GL)
        for (d in draws) for (id in d.layerTypes) prepared(id)
        return draws
    }

    /** The type of a layer: the built-in grass for a blank id, otherwise loaded and cached (null when missing or no type). */
    fun prepared(id: String?): Prepared? {
        if (id == null) return null
        val key = id.ifBlank { FoliageType.DEFAULT_GRASS_ID }
        val builtIn = key == FoliageType.DEFAULT_GRASS_ID
        val version = if (builtIn) 0L else typeVersion(key)
        types[key]?.takeIf { it.version == version }?.let { return it.prepared }
        val type = if (builtIn) FoliageType.DEFAULT_GRASS else runCatching { loadType(key) }.getOrNull()
        val prepared = type?.let(::prepare)
        types[key] = TypeEntry(version, prepared)
        return prepared
    }

    private fun prepare(type: FoliageType): Prepared? = when (type.kind) {
        FoliageKind.GRASS -> {
            val part = grassMesh(type.grass) ?: return null
            val override = type.material.takeIf { it.isNotBlank() }?.let { runCatching { loadMaterial(it) }.getOrNull() }
            val h = GrassMeshBuilder.maxHeight(type.grass)
            Prepared(type, listOf(listOf(part to (override ?: part.material))), floatArrayOf(0f), radius = h, rootY = 0f, height = h)
        }
        FoliageKind.MESH -> {
            val lods = type.effectiveLods()
            val models = lods.map { runCatching { loadModel(it.model) }.getOrNull() }
            if (models.isEmpty() || models.any { it == null }) null else {
                val override = type.material.takeIf { it.isNotBlank() }?.let { runCatching { loadMaterial(it) }.getOrNull() }
                val parts = models.map { m -> m!!.mesh.map { it to (override ?: it.material) } }
                var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var r2 = 0f
                for (part in models[0]!!.mesh) {
                    val v = part.vertices
                    for (i in 0 until v.size / 3) {
                        val x = v[i * 3]; val y = v[i * 3 + 1]; val z = v[i * 3 + 2]
                        if (y < minY) minY = y; if (y > maxY) maxY = y
                        r2 = maxOf(r2, x * x + y * y + z * z)
                    }
                }
                if (minY > maxY) { minY = 0f; maxY = 1f }
                val impostor = impostorOf(type, models.last()!!)
                val allParts = if (impostor != null) parts + listOf(listOf(impostor.second)) else parts
                // With an impostor the last mesh LOD ends at its own minScreenSize and the impostor lasts to the cull size
                val minScreen = FloatArray(allParts.size) { lods.getOrNull(it)?.minScreenSize ?: 0f }
                Prepared(type, allParts, minScreen, sqrt(r2).coerceAtLeast(0.1f), minY, maxY - minY, impostor?.first)
            }
        }
    }

    /** The impostor of [type] (its atlas and frame, from the last LOD [last]), or null without a baked atlas. */
    private fun impostorOf(type: FoliageType, last: `3dModel`): Pair<ImpostorFrame, Pair<MeshPart, Material>>? {
        val atlas = type.impostor.takeIf { it.isNotBlank() }?.let { runCatching { loadTexture(it) }.getOrNull() } ?: return null
        val quad = impostorQuad() ?: return null
        val material = Material(
            baseColorTexture = atlas, roughnessFactor = 0.9f, doubleSided = true, alphaMode = AlphaMode.MASK, alphaCutoff = 0.5f,
            name = "Impostor",
        )
        return ImpostorFrame.of(last.mesh.map { it.vertices }) to (quad to material)
    }

    /** The far LOD's quad: x −0.5..0.5, y 0..1; the IMPOSTOR shader turns it towards the camera. */
    private fun impostorQuad(): MeshPart? = quad ?: run {
        val loader = vaoLoader() ?: return null
        val positions = floatArrayOf(-0.5f, 0f, 0f, 0.5f, 0f, 0f, 0.5f, 1f, 0f, -0.5f, 1f, 0f)
        loader.loadToVAO(
            positions, floatArrayOf(0f, 1f, 1f, 1f, 1f, 0f, 0f, 0f), FloatArray(12) { if (it % 3 == 2) 1f else 0f },
            intArrayOf(0, 1, 2, 0, 2, 3), rawVertices = positions,
            tangents = FloatArray(12) { if (it % 3 == 0) 1f else 0f }, colors = FloatArray(16) { 1f },
            material = Material(name = "Impostor"),
        ).also { quad = it }
    }

    private fun grassMesh(params: GrassParams): MeshPart? = grassMeshes[params] ?: run {
        val loader = vaoLoader() ?: return null
        val mesh = GrassMeshBuilder.build(params)
        val texture = params.texture.takeIf { it.isNotBlank() }?.let { runCatching { loadTexture(it) }.getOrNull() }
        val material = Material(
            baseColorTexture = texture, roughnessFactor = 0.85f, doubleSided = true,
            alphaMode = if (texture != null) AlphaMode.MASK else AlphaMode.OPAQUE, name = "Grass",
        )
        loader.loadToVAO(
            mesh.positions, mesh.uvs, mesh.normals, mesh.indices, rawVertices = mesh.positions,
            tangents = mesh.tangents, colors = mesh.colors, material = material,
        ).also { grassMeshes[params] = it }
    }

    /** [draw]'s batches, rebuilt when its cells or layer types changed. */
    private fun sync(draw: Draw): PatchState {
        val ids = draw.layerTypes
        val existing = patches[draw.key]
        val prepared = ids.map(::prepared)
        if (existing != null && existing.version == draw.version && existing.layerTypes == ids && sameTypes(existing.prepared, prepared)) return existing
        existing?.close()
        val cells = draw.cells.map { cell -> buildCell(cell, prepared) }
        val state = PatchState(draw.version, ids.toList(), prepared, cells)
        for ((i, p) in prepared.withIndex()) {
            if (p == null || p.isGrass) continue
            state.colour[i] = p.lods.map { parts -> parts.map { (part, material) -> InstanceBatch(part, material) } }
            if (p.type.casts) state.shadow[i] = p.lods.take(p.meshLods).map { parts -> parts.map { (part, material) -> InstanceBatch(part, material) } }
        }
        // Patch bounds (light selection for mesh buckets)
        val min = Vector3f(Float.MAX_VALUE); val max = Vector3f(-Float.MAX_VALUE)
        for (c in cells) { min.min(c.min); max.max(c.max) }
        if (cells.isNotEmpty()) { state.centre.set(min).add(max).mul(0.5f); state.radius = state.centre.distance(max) }
        patches[draw.key] = state
        return state
    }

    private fun sameTypes(a: List<Prepared?>, b: List<Prepared?>): Boolean {
        if (a.size != b.size) return false
        for (i in a.indices) if (a[i] !== b[i]) return false
        return true
    }

    private fun buildCell(cell: FoliageCell, prepared: List<Prepared?>): CellState {
        val state = CellState(cell, prepared.size)
        var pad = 0.5f
        for ((i, p) in prepared.withIndex()) {
            val layer = cell.layers.getOrNull(i) ?: continue
            if (p == null || layer.count == 0) continue
            var maxScale = 0f
            for (k in 0 until layer.count) maxScale = maxOf(maxScale, layer.scales[k])
            pad = maxOf(pad, p.radius * 2f * maxScale)
            if (p.isGrass) {
                state.grass[i] = p.lods[0].map { (part, material) ->
                    InstanceBatch(part, material).also { b -> for (k in 0 until layer.count) b.addRecord(layer.data, k * InstancePacking.FLOATS) }
                }
            } else {
                state.lod[i] = IntArray(layer.count) { VegetationLod.CULLED }
                state.previous[i] = IntArray(layer.count) { VegetationLod.CULLED }
                state.fade[i] = FloatArray(layer.count) { 1f }
            }
        }
        if (!cell.isEmpty) {
            state.min.set(cell.minX - pad, cell.minY - pad * 0.25f, cell.minZ - pad)
            state.max.set(cell.maxX + pad, cell.maxY + pad, cell.maxZ + pad)
        }
        return state
    }

    /**
     * Once per frame, before any vegetation draw: frustum-culls cells for [viewProjection] and fills the mesh LOD
     * buckets for a camera at [camera] with vertical [fovY] (radians), at time [now] (seconds, for the cross-fades).
     */
    fun update(viewProjection: Matrix4f, camera: Vector3f, fovY: Float, now: Float) {
        frustum.set(this.viewProjection.set(viewProjection))
        val dt = if (lastTime.isNaN()) 0f else (now - lastTime).coerceIn(0f, 0.25f)
        lastTime = now
        val scale = VegetationLod.projectionScale(fovY)
        for (draw in draws) {
            val state = sync(draw)
            for (c in state.cells) c.visible = frustum.testAab(c.min.x, c.min.y, c.min.z, c.max.x, c.max.y, c.max.z)
            var hash = ShadowSignature.mix(ShadowSignature.SEED, state.version)
            for ((i, p) in state.prepared.withIndex()) {
                val colour = state.colour[i] ?: continue
                p ?: continue
                colour.forEach { l -> l.forEach(InstanceBatch::clear) }
                val shadow = state.shadow[i]
                shadow?.forEach { l -> l.forEach(InstanceBatch::clear) }
                val last = p.meshLods - 1
                for (c in state.cells) {
                    val layer = c.cell.layers[i]
                    val lod = c.lod[i] ?: continue
                    val previous = c.previous[i]!!
                    val fade = c.fade[i]!!
                    for (k in 0 until layer.count) {
                        val dx = layer.x(k) - camera.x; val dy = layer.y(k) - camera.y; val dz = layer.z(k) - camera.z
                        val distance = sqrt(dx * dx + dy * dy + dz * dz)
                        val screen = p.radius * layer.scales[k] * scale / distance.coerceAtLeast(1e-3f)
                        val selected = VegetationLod.select(screen, p.minScreen, p.lods.size, p.type.cullScreenSize, lod[k])
                        if (selected != lod[k]) {
                            previous[k] = lod[k]; lod[k] = selected
                            fade[k] = if (!state.shown) 1f else 0f
                        } else if (fade[k] < 1f) {
                            fade[k] = (fade[k] + dt / FADE_SECONDS).coerceAtMost(1f)
                        }
                        val offset = k * InstancePacking.FLOATS
                        if (c.visible) {
                            val f = fade[k]
                            if (lod[k] != VegetationLod.CULLED) for (b in colour[lod[k]]) b.addRecord(layer.data, offset, f)
                            // The outgoing LOD keeps the pixels the incoming one drops (shader: -1 - f)
                            if (f < 1f && previous[k] != VegetationLod.CULLED) for (b in colour[previous[k]]) b.addRecord(layer.data, offset, outgoingFade(f))
                        }
                        // Shadows: one LOD coarser; far instances (LOD >= 2) don't cast
                        if (shadow != null && lod[k] in 0 until minOf(MAX_SHADOW_LOD, p.meshLods)) {
                            val s = minOf(lod[k] + 1, last)
                            for (b in shadow[s]) b.addRecord(layer.data, offset, 1f)
                            hash = ShadowSignature.mix(ShadowSignature.mix(hash, k), s)
                        }
                    }
                }
            }
            state.shadowHash = hash
            state.shown = true
        }
    }

    /**
     * Colour pass: every visible grass cell within [grassFadeEnd] of [camera] and every mesh LOD bucket, with [program]
     * (the INSTANCED + WIND mesh shader, frame uniforms uploaded). [selectLights] picks the lights of a sphere.
     */
    fun drawColour(program: Shader, camera: Vector3f, selectLights: (Vector3f, Float) -> Unit) {
        instancesDrawn = 0; drawsIssued = 0
        for (draw in draws) {
            val state = patches[draw.key] ?: continue
            for ((i, p) in state.prepared.withIndex()) {
                p ?: continue
                if (p.isGrass) {
                    uploadType(program, p, grass = true)
                    for (c in state.cells) {
                        val batches = c.grass[i] ?: continue
                        if (!c.visible || distanceToBox(camera, c.min, c.max) > grassFadeEnd) continue
                        selectLights(centre.set(c.min).add(c.max).mul(0.5f), c.min.distance(c.max) * 0.5f)
                        for (b in batches) draw(b, program, simple = false)
                    }
                } else {
                    val buckets = state.colour[i] ?: continue
                    uploadType(program, p, grass = false)
                    selectLights(state.centre, state.radius)
                    for (l in 0 until p.meshLods) for (b in buckets[l]) draw(b, program, simple = false)
                }
            }
        }
        EngineStats.foliageInstances.addAndGet(instancesDrawn)
        EngineStats.foliageDraws.addAndGet(drawsIssued)
    }

    /** Whether any collected patch has impostors to draw ([drawImpostors]). */
    fun hasImpostors(): Boolean = draws.any { d -> patches[d.key]?.prepared?.any { it?.impostor != null } == true }

    /**
     * The far LOD: every impostor bucket with [program] (the INSTANCED + IMPOSTOR mesh shader, frame uniforms
     * uploaded). Counted with the colour pass's stats; call after [drawColour].
     */
    fun drawImpostors(program: Shader, selectLights: (Vector3f, Float) -> Unit) {
        val instances = instancesDrawn; val issued = drawsIssued
        for (draw in draws) {
            val state = patches[draw.key] ?: continue
            for ((i, p) in state.prepared.withIndex()) {
                val frame = p?.impostor ?: continue
                val buckets = state.colour[i] ?: continue
                uploadType(program, p, grass = false)
                program.uploadVec3f(Uniforms.IMPOSTOR_FRAME, impostorFrame.set(frame.side, frame.bottom, ImpostorFrame.VIEWS.toFloat()))
                selectLights(state.centre, state.radius)
                for (b in buckets[p.meshLods]) draw(b, program, simple = false)
            }
        }
        EngineStats.foliageInstances.addAndGet(instancesDrawn - instances)
        EngineStats.foliageDraws.addAndGet(drawsIssued - issued)
    }

    /** Picking: the instances of every patch [include] accepts, after [entityId] uploads its id (a click selects the patch). */
    fun drawPicking(program: Shader, camera: Vector3f, include: (GameObject) -> Boolean = { true }, entityId: (GameObject) -> Unit) {
        for (draw in draws) {
            if (!include(draw.go)) continue
            val state = patches[draw.key] ?: continue
            entityId(draw.go)
            for ((i, p) in state.prepared.withIndex()) {
                p ?: continue
                uploadType(program, p, grass = p.isGrass)
                if (p.isGrass) {
                    for (c in state.cells) {
                        val batches = c.grass[i] ?: continue
                        if (!c.visible || distanceToBox(camera, c.min, c.max) > grassFadeEnd) continue
                        for (b in batches) modelRenderer.drawInstanced(b, program, simple = true)
                    }
                } else state.colour[i]?.let { buckets -> for (l in 0 until p.meshLods) for (b in buckets[l]) modelRenderer.drawInstanced(b, program, simple = true) }
            }
        }
    }

    /** Shadow casters into the bound layer with [program] (INSTANCED shadow shader, light matrix uploaded). */
    fun drawShadow(program: Shader, wind: Boolean) {
        for (draw in draws) {
            val state = patches[draw.key] ?: continue
            for ((i, p) in state.prepared.withIndex()) {
                val buckets = state.shadow[i] ?: continue
                p ?: continue
                if (wind) uploadWind(program, p)
                for (lod in buckets) for (b in lod) modelRenderer.drawInstanced(b, program, simple = true, shadow = true)
            }
        }
    }

    /** What the shadow casters draw: patches, their placement and the instances' shadow LODs. */
    fun shadowSignature(seed: Long): Long {
        var h = seed
        for (draw in draws) {
            val state = patches[draw.key] ?: continue
            if (state.shadow.all { it == null }) continue
            h = ShadowSignature.mix(h, System.identityHashCode(draw.key))
            h = ShadowSignature.mix(h, state.shadowHash)
        }
        return h
    }

    /** Whether any collected patch has shadow casters. */
    fun hasShadowCasters(): Boolean = draws.any { d -> patches[d.key]?.shadow?.any { it != null } == true }

    private fun draw(batch: InstanceBatch, program: Shader, simple: Boolean) {
        if (batch.count == 0) return
        if (modelRenderer.drawInstanced(batch, program, simple)) {
            instancesDrawn += batch.count
            drawsIssued++
        }
    }

    private fun uploadType(program: Shader, p: Prepared, grass: Boolean) {
        uploadWind(program, p)
        program.uploadFloat(Uniforms.FOLIAGE_TINT, p.type.tintVariation.coerceIn(0f, 1f))
        if (grass) program.uploadVec2f(Uniforms.FOLIAGE_FADE, vec2.set(grassFadeEnd * 0.5f, grassFadeEnd))
        else program.uploadVec2f(Uniforms.FOLIAGE_FADE, vec2.set(0f, 0f))
    }

    private fun uploadWind(program: Shader, p: Prepared) {
        program.uploadInt(Uniforms.WIND_PROFILE, p.type.wind.profile.shaderValue)
        program.uploadVec2f(Uniforms.WIND_BEND, vec2.set(p.type.wind.stiffness.coerceIn(0f, 1f), p.type.wind.flutter.coerceIn(0f, 1f)))
        program.uploadVec2f(Uniforms.WIND_HEIGHT, vec2.set(p.rootY, p.height))
    }

    fun destroy() {
        patches.values.forEach { it.close() }
        patches.clear()
        val loader = vaoLoader()
        grassMeshes.values.forEach { loader?.deleteVAO(it.vaoId) }
        grassMeshes.clear()
        quad?.let { loader?.deleteVAO(it.vaoId) }
        quad = null
        types.clear()
        draws.clear()
        terrainFoliage.clear()
    }

    companion object {
        const val FADE_SECONDS = 0.3f
        const val DEFAULT_GRASS_DISTANCE = 60f

        /** Instances at this LOD or coarser cast no shadow. */
        const val MAX_SHADOW_LOD = 2

        /** The `lodFade` of an outgoing LOD at cross-fade progress [f]: below 0, so the shader keeps the other pixels. */
        fun outgoingFade(f: Float): Float = -1f - f

        fun distanceToBox(p: Vector3f, min: Vector3f, max: Vector3f): Float {
            val dx = maxOf(min.x - p.x, 0f, p.x - max.x)
            val dy = maxOf(min.y - p.y, 0f, p.y - max.y)
            val dz = maxOf(min.z - p.z, 0f, p.z - max.z)
            return sqrt(dx * dx + dy * dy + dz * dz)
        }
    }
}
