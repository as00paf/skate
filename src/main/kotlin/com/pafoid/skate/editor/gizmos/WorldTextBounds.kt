package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.text.WorldTextComponent
import com.pafoid.skate.engine.render.text.WorldTextLabel
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector3fc
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

object WorldTextBounds {
    private const val FLOOR_LEAN = 0.5f

    fun labelOf(go: GameObject): WorldTextLabel? = go.getComponent<WorldTextComponent>()
        ?.takeIf { it.enabled && it.size > 0f && it.color.w > 0f }
        ?.label?.takeIf { it.block.glyphCount > 0 }

    fun corners(label: WorldTextLabel, eye: Vector3fc): List<Vector3f> {
        val model = label.modelMatrix(eye, Matrix4f())
        val block = label.block
        return listOf(
            Vector3f(block.minX, block.minY, 0f), Vector3f(block.maxX, block.minY, 0f),
            Vector3f(block.maxX, block.maxY, 0f), Vector3f(block.minX, block.maxY, 0f),
        ).onEach(model::transformPosition)
    }

    fun sphere(label: WorldTextLabel): FrameBounds {
        val block = label.block
        val model = label.modelMatrix(Vector3f(), Matrix4f())
        val middle = if (label.facesCamera) 0f else (block.minX + block.maxX) / 2f
        val halfWidth = if (label.facesCamera) max(abs(block.minX), abs(block.maxX)) else (block.maxX - block.minX) / 2f
        val halfHeight = (block.maxY - block.minY) / 2f
        val scale = model.getScale(Vector3f())
        val center = model.transformPosition(Vector3f(middle, (block.minY + block.maxY) / 2f, 0f))
        return FrameBounds(center, hypot(halfWidth * scale.x, halfHeight * scale.y))
    }

    fun readingDirection(label: WorldTextLabel): Vector3f? {
        if (label.facesCamera) return null
        val normal = label.matrix.transformDirection(Vector3f(0f, 0f, 1f)).normalize()
        val up = label.matrix.transformDirection(Vector3f(0f, 1f, 0f)).normalize()
        return up.mul(normal.y * FLOOR_LEAN).sub(normal).normalize()
    }
}
