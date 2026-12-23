package com.pafoid.skate.engine.render.text

import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.render.state.DrawQueue
import com.pafoid.skate.engine.render.state.TransparentOrder
import org.joml.FrustumIntersection
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector3fc
import kotlin.math.sqrt

/**
 * The texts a camera sees, the farthest first; texts at one distance keep the scene's order, whatever their fonts.
 * Allocates nothing once it has held as many texts.
 */
class WorldTextView {
    class Entry internal constructor() {
        private var current: WorldTextLabel? = null
        val label: WorldTextLabel get() = checkNotNull(current) { "an entry outside its view" }

        /** Turned to the camera when the text faces it. */
        val model = Matrix4f()

        /** 1, or less for a text about to become too small to read. */
        var fade = 1f
            internal set

        internal fun hold(label: WorldTextLabel?) {
            current = label
        }
    }

    private val pool = ArrayList<Entry>()
    private val queue = DrawQueue<Entry>()
    private val frustum = FrustumIntersection()
    private val viewProjection = Matrix4f()
    private val centre = Vector3f()

    val size: Int get() = queue.size

    /** Glyphs of every entry. */
    var glyphCount = 0
        private set

    operator fun get(index: Int): Entry = queue.itemAt(index)

    /** Replaces the entries with the texts of [labels] that [camera] sees from [eye] and [accept] keeps. */
    fun select(
        labels: List<WorldTextLabel>, camera: CameraComponent, eye: Vector3fc,
        accept: (WorldTextLabel) -> Boolean = ALL,
    ) {
        clear()
        frustum.set(viewProjection.set(camera.projection).mul(camera.view))
        val pixelsPerUnit = camera.projection.m11() * camera.viewportHeight / 2f
        val orthographic = camera.projection.m33() != 0f
        for (i in labels.indices) {
            val label = labels[i]
            if (accept(label)) add(label, eye, pixelsPerUnit, orthographic)
        }
        queue.sort()
    }

    private fun add(label: WorldTextLabel, eye: Vector3fc, pixelsPerUnit: Float, orthographic: Boolean) {
        val entry = entryAt(queue.size)
        label.modelMatrix(eye, entry.model)
        if (!isInFrustum(label.block, entry.model)) return
        val distance = centre.distance(eye)
        entry.fade = fadeAt(lineHeight(entry.model) * pixelsPerUnit / if (orthographic) 1f else distance)
        if (entry.fade <= 0f) return
        entry.hold(label)
        queue.add(TransparentOrder.key(distance * distance), entry)
        glyphCount += label.block.glyphCount
    }

    fun clear() {
        for (i in 0 until queue.size) queue.itemAt(i).hold(null)
        queue.clear()
        glyphCount = 0
    }

    private fun entryAt(index: Int): Entry = if (index < pool.size) pool[index] else Entry().also(pool::add)

    /** Leaves the middle of the text in [centre]. */
    private fun isInFrustum(block: WorldTextBlock, model: Matrix4f): Boolean {
        val halfWidth = (block.maxX - block.minX) / 2f + OUTLINE_MARGIN
        val halfHeight = (block.maxY - block.minY) / 2f + OUTLINE_MARGIN
        val scale = sqrt(maxOf(model.m00() * model.m00() + model.m01() * model.m01() + model.m02() * model.m02(),
            model.m10() * model.m10() + model.m11() * model.m11() + model.m12() * model.m12()))
        model.transformPosition(centre.set((block.minX + block.maxX) / 2f, (block.minY + block.maxY) / 2f, 0f))
        return frustum.testSphere(centre, scale * sqrt(halfWidth * halfWidth + halfHeight * halfHeight))
    }

    private fun lineHeight(m: Matrix4f): Float = sqrt(m.m10() * m.m10() + m.m11() * m.m11() + m.m12() * m.m12())

    companion object {
        /** On-screen line heights, in pixels, between which a text fades in. */
        const val HIDDEN_PIXELS = 4f
        const val READABLE_PIXELS = 8f

        /** Line heights the outline may reach past the block's bounds. */
        private const val OUTLINE_MARGIN = 0.1f

        private val ALL: (WorldTextLabel) -> Boolean = { true }

        fun fadeAt(pixels: Float): Float =
            ((pixels - HIDDEN_PIXELS) / (READABLE_PIXELS - HIDDEN_PIXELS)).coerceIn(0f, 1f)
    }
}
