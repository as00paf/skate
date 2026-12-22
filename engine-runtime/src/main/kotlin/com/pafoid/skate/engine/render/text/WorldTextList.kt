package com.pafoid.skate.engine.render.text

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.render.ui.SdfFontData
import org.joml.Matrix4f
import org.joml.Matrix4fc
import org.joml.Vector3fc
import org.joml.Vector4f
import kotlin.math.atan2
import kotlin.math.sqrt

/** One text to draw. [WorldTextSystem] keeps it up to date and reuses it from frame to frame. */
class WorldTextLabel internal constructor(val entity: GameObject, font: SdfFontData, block: WorldTextBlock) {
    /** The atlas (size, distances) that the glyphs of [block] index; compare it by identity to group draws. */
    var font: SdfFontData = font
        internal set
    var block: WorldTextBlock = block
        internal set

    /** From [block] units to the world, before a camera-facing text turns: see [modelMatrix]. */
    val matrix = Matrix4f()

    /** sRGB and alpha. */
    val color = Vector4f()
    var outline = 0f
        internal set
    var facesCamera = false
        internal set

    /** From [block] units to the world for a view from [cameraPosition], written to [dest]. */
    fun modelMatrix(cameraPosition: Vector3fc, dest: Matrix4f): Matrix4f {
        if (!facesCamera) return dest.set(matrix)
        val x = matrix.m30()
        val z = matrix.m32()
        val scaleX = length(matrix.m00(), matrix.m01(), matrix.m02())
        val scaleY = length(matrix.m10(), matrix.m11(), matrix.m12())
        val scaleZ = length(matrix.m20(), matrix.m21(), matrix.m22())
        return dest.translation(x, matrix.m31(), z)
            .rotateY(atan2(cameraPosition.x() - x, cameraPosition.z() - z))
            .scale(scaleX, scaleY, scaleZ)
    }

    internal fun place(world: Matrix4fc, facing: WorldTextFacing, size: Float) {
        matrix.set(world)
        if (facing == WorldTextFacing.FLOOR) matrix.rotateX(-HALF_PI)
        matrix.scale(size)
        facesCamera = facing == WorldTextFacing.CAMERA
    }

    private fun length(x: Float, y: Float, z: Float): Float = sqrt(x * x + y * y + z * z)

    private companion object {
        const val HALF_PI = (Math.PI / 2.0).toFloat()
    }
}

/** The texts visible in the scene this frame, in no particular order and not culled by any camera. */
class WorldTextList {
    private val recorded = ArrayList<WorldTextLabel>()

    val labels: List<WorldTextLabel> get() = recorded

    var glyphCount = 0
        private set

    fun add(label: WorldTextLabel) {
        recorded.add(label)
        glyphCount += label.block.glyphCount
    }

    fun clear() {
        recorded.clear()
        glyphCount = 0
    }
}
