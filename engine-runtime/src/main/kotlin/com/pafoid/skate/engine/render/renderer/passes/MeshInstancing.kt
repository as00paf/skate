package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.data.RenderMode
import com.pafoid.skate.engine.render.instancing.InstanceBatch
import com.pafoid.skate.engine.render.lighting.LightCulling
import com.pafoid.skate.engine.render.material.MaterialGroupKey
import com.pafoid.skate.engine.render.renderer.ModelRenderer
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import org.joml.Vector2f
import org.joml.Vector3f

/** What [MeshInstancing.draw] needs from the frame: the camera and the lights of each member. */
interface InstanceFrame {
    val cameraPosition: Vector3f

    /** Into [out], at least [LightCulling.MAX_LIGHTS_PER_OBJECT] long; returns the count. */
    fun objectLights(model: `3dModel`, transform: Transform, out: IntArray): Int

    fun setObjectLights(program: Shader, lights: IntArray, count: Int)
}

/**
 * Draws opaque, unskinned meshes of the default program that share a model, material and texture scale as one
 * instanced call per mesh part and light set, instead of one call per object and part. Batches persist across frames,
 * so a static scene uploads nothing after its first frame; a group unused for a while releases its buffers.
 */
class MeshInstancing(private val newBatch: (MeshPart) -> InstanceBatch = { InstanceBatch(it) }) {
    /**
     * Off: every mesh draws on its own, at its group's place in the draw order. Where two surfaces meet at one depth
     * the first draw wins, so the order must not depend on batching.
     */
    var enabled = true

    class Group internal constructor(internal val key: MaterialGroupKey) {
        /** This frame's members, in submission order. */
        val items = ArrayList<SceneFrame.DrawItem>()
        internal var lastFrame = -1L
        internal val slots = ArrayList<LightSlot>()

        /** The parts [slots] batch. */
        internal var parts: List<MeshPart>? = null
    }

    internal class LightSlot(parts: List<MeshPart>, newBatch: (MeshPart) -> InstanceBatch) {
        val lights = IntArray(LightCulling.MAX_LIGHTS_PER_OBJECT)
        var count = 0
        val batches = parts.map(newBatch)

        fun matches(other: IntArray, n: Int): Boolean {
            var same = n == count
            var i = 0
            while (same && i < n) {
                same = lights[i] == other[i]
                i++
            }
            return same
        }

        fun reset(other: IntArray, n: Int) {
            other.copyInto(lights, 0, 0, n)
            count = n
            for (i in batches.indices) batches[i].clear()
        }
    }

    private val groups = HashMap<MaterialGroupKey, Group>()

    /** Groups with at least one member this frame, in first-submission order. */
    val active = ArrayList<Group>()

    private val probe = MaterialGroupKey()
    private val lights = IntArray(LightCulling.MAX_LIGHTS_PER_OBJECT)
    private val noFoliageFade = Vector2f()
    private var frame = 0L

    val groupCount: Int get() = groups.size

    fun begin() {
        frame++
        active.clear()
        if (frame % EVICT_CHECK_FRAMES == 0L) evict()
    }

    /** Skinned meshes animate per object and custom programs bind their own uniforms, so neither batches. */
    fun accepts(renderComponent: RenderComponent, model: `3dModel`, skinned: Boolean, customProgram: Boolean): Boolean =
        !skinned && !customProgram && model.mesh.isNotEmpty() &&
            renderComponent.renderMode == RenderMode.MESH &&
            renderComponent.hiddenParts.isEmpty() && renderComponent.materialOverrides.isEmpty()

    /** [item] must be [accepts]ed. */
    fun add(item: SceneFrame.DrawItem) {
        val rc = item.renderComponent
        probe.set(checkNotNull(rc.model), rc.material, rc.textureScale)
        val group = groups[probe] ?: Group(probe.copy()).also { groups[it.key] = it }
        if (group.lastFrame != frame) {
            group.lastFrame = frame
            group.items.clear()
            active.add(group)
        }
        group.items.add(item)
    }

    /** [program] is the bound INSTANCED variant of the default program, with the frame's uniforms. */
    fun draw(group: Group, program: Shader, frame: InstanceFrame, modelRenderer: ModelRenderer) {
        val first = group.items.firstOrNull() ?: return
        val model = first.renderComponent.model ?: return
        val parts = modelRenderer.parts.partsOf(first.renderComponent, model)
        if (group.parts !== parts) {
            close(group)
            group.parts = parts
        }
        var used = 0
        for (i in group.items.indices) {
            val item = group.items[i]
            val n = frame.objectLights(model, item.transform, lights)
            var slot: LightSlot? = null
            for (s in 0 until used) if (group.slots[s].matches(lights, n)) { slot = group.slots[s]; break }
            if (slot == null) {
                if (used == group.slots.size) group.slots.add(LightSlot(parts, newBatch))
                slot = group.slots[used++]
                slot.reset(lights, n)
            }
            for (p in slot.batches.indices) slot.batches[p].add(item.transform.worldMatrix)
        }
        program.uploadFloat(Uniforms.TEXTURE_SCALE, first.renderComponent.textureScale)
        program.uploadVec3f(Uniforms.CAMERA_POSITION, frame.cameraPosition)
        program.uploadVec2f(Uniforms.FOLIAGE_FADE, noFoliageFade)
        program.uploadFloat(Uniforms.FOLIAGE_TINT, 0f)
        val material = first.renderComponent.material
        for (s in 0 until used) {
            val slot = group.slots[s]
            frame.setObjectLights(program, slot.lights, slot.count)
            for (p in slot.batches.indices) {
                val b = slot.batches[p]
                b.material = material ?: b.part.material
                modelRenderer.drawInstanced(b, program)
            }
        }
        EngineStats.meshesInstanced.addAndGet(group.items.size)
    }

    private fun evict() {
        val it = groups.values.iterator()
        while (it.hasNext()) {
            val g = it.next()
            if (frame - g.lastFrame > EVICT_AFTER_FRAMES) {
                close(g)
                it.remove()
            }
        }
    }

    private fun close(group: Group) {
        group.slots.forEach { s -> s.batches.forEach { it.close() } }
        group.slots.clear()
        group.parts = null
    }

    fun destroy() {
        groups.values.forEach(::close)
        groups.clear()
        active.clear()
    }
}

private const val EVICT_CHECK_FRAMES = 120L
private const val EVICT_AFTER_FRAMES = 300L
