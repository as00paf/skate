package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.render.rhi.BufferDesc
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.RhiBuffer
import com.pafoid.skate.engine.render.rhi.RhiCommandList
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.state.PipelineCache
import com.pafoid.skate.engine.render.state.PipelineStates
import com.pafoid.skate.engine.render.rhi.RhiVertexInput
import com.pafoid.skate.engine.render.data.VertexLayouts
import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms.PROJECTION
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms.VIEW
import com.pafoid.skate.engine.utils.UNIT_X
import com.pafoid.skate.engine.utils.UNIT_Z
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Quaternionf
import org.joml.Vector3f
import com.pafoid.skate.engine.platform.memory.NativeMemory
import java.nio.FloatBuffer
import java.util.logging.Logger
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Initial buffer capacities; both grow (doubling) to whatever a frame queues, up to the hard limits below. */
private const val INITIAL_LINES = 3000
private const val INITIAL_TRIANGLES = 1000

/**
 * REN-79: guards against a caller that leaks long-lived primitives (48 MB of line vertices, 18 MB of triangles).
 * Past these, further additions are dropped in add order and one warning is logged; nothing real comes close (a
 * terrain heightfield collider is about 8,000 lines).
 */
internal const val MAX_DEBUG_LINES = 1 shl 20
internal const val MAX_DEBUG_TRIANGLES = 1 shl 18

private const val FLOATS_PER_VERTEX = 6
private val log: Logger = Logger.getLogger("skate.render.debug")
private const val CAMERA_POS_UNIFORM = "uCameraPos"
private const val PIXEL_ANGLE_UNIFORM = "uPixelAngle"
private const val GROUND_UNIFORM = "uGround"

class DebugRenderer(
    private val shader: Shader,
    private val cameraManager: CameraManager,
    /** Hard limits (REN-79); tests lower them. */
    private val maxLines: Int = MAX_DEBUG_LINES,
    private val maxTriangles: Int = MAX_DEBUG_TRIANGLES,
) {

    private val lines = mutableListOf<Line3D>()
    private val groundLines = mutableListOf<Line3D>()
    private val groundTriangles = mutableListOf<Triangle3D>()
    private val triangles = mutableListOf<Triangle3D>()
    
    /** Vertex staging (direct, so neither backend copies it again); sized for [lineCapacity] / [triangleCapacity]. */
    private var lineVertexData: FloatBuffer? = null
    private var triangleVertexData: FloatBuffer? = null

    /** Lines / triangles the GPU buffers hold now; grown by [ensureLines] / [ensureTriangles]. */
    internal var lineCapacity = INITIAL_LINES
        private set
    internal var triangleCapacity = INITIAL_TRIANGLES
        private set

    private var warnedLines = false
    private var warnedTriangles = false

    private var vao: RhiVertexInput? = null
    private var vbo: RhiBuffer? = null
    private var triangleVao: RhiVertexInput? = null
    private var triangleVbo: RhiBuffer? = null
    private val linePipelines = PipelineCache(PipelineStates.DEBUG_LINES)
    private val trianglePipelines = PipelineCache(PipelineStates.DEBUG_TRIANGLES)
    
    private var started = false

    /** Frees all GL objects; [start] may be called again afterwards. */
    fun destroy() {
        listOf(vao, vbo, triangleVao, triangleVbo).forEach { it?.close() }
        vao = null; vbo = null; triangleVao = null; triangleVbo = null
        lineVertexData?.let(NativeMemory::free); lineVertexData = null
        triangleVertexData?.let(NativeMemory::free); triangleVertexData = null
        lineCapacity = INITIAL_LINES; triangleCapacity = INITIAL_TRIANGLES
        linePipelines.close()
        trianglePipelines.close()
        started = false
    }

    fun start() {
        started = true

        if (vao != null) return

        val device = RhiContext.require()
        val layout = device.createVertexLayout(VertexLayouts.DEBUG)
        lineVertexData = NativeMemory.allocFloats(lineCapacity * 2 * FLOATS_PER_VERTEX)
        triangleVertexData = NativeMemory.allocFloats(triangleCapacity * 3 * FLOATS_PER_VERTEX)
        val lineBuffer = device.createBuffer(BufferDesc(BufferUsage.VERTEX, lineBytes(lineCapacity), BufferUpdate.DYNAMIC))
        vbo = lineBuffer
        vao = device.createVertexInput(layout, listOf(lineBuffer))
        val triangleBuffer = device.createBuffer(BufferDesc(BufferUsage.VERTEX, triangleBytes(triangleCapacity), BufferUpdate.DYNAMIC))
        triangleVbo = triangleBuffer
        triangleVao = device.createVertexInput(layout, listOf(triangleBuffer))
    }

    fun beginFrame() {
        if (!started) start()
        lines.removeIf { it.beginFrame() < 0 }
        groundLines.removeIf { it.beginFrame() < 0 }
        groundTriangles.removeIf { it.beginFrame() < 0 }
        triangles.removeIf { it.beginFrame() < 0 }
    }

    fun draw() {
        if (!started) {
            start()
        }
        
        shader.start()
        val camera = cameraManager.camera

        shader.uploadMat4f(PROJECTION, camera.projection)
        shader.uploadMat4f(VIEW, camera.view)

        shader.uploadVec3f(CAMERA_POS_UNIFORM, cameraManager.transform.worldMatrix.getTranslation(cameraPosition))
        shader.uploadFloat(PIXEL_ANGLE_UNIFORM, pixelAngle)
        val cmd = RhiContext.require().commandList()
        drawTriangles(cmd)
        drawLines(cmd)
        shader.stop()
    }

    /** Radians per pixel at the view centre ([GroundDepthPull.pixelAngle]); set by the debug pass every frame. */
    var pixelAngle: Float = GroundDepthPull.pixelAngle(Math.toRadians(45.0).toFloat(), 1080)

    private val cameraPosition = Vector3f()

    /** Ground triangles then the others, uploaded once and drawn as two ranges (ground pull on, then off). */
    private fun drawTriangles(cmd: RhiCommandList) {
        if (groundTriangles.isEmpty() && triangles.isEmpty()) return
        val data = ensureTriangles(groundTriangles.size + triangles.size)
        data.clear()
        for (batch in arrayOf(groundTriangles, triangles)) for (tri in batch) {
            vertex(data, tri.v1, tri.color); vertex(data, tri.v2, tri.color); vertex(data, tri.v3, tri.color)
        }
        data.flip()
        triangleVbo?.update(0, data)
        val input = triangleVao ?: return
        cmd.setPipeline(trianglePipelines.get(shader, input.layout) ?: return)
        cmd.setVertexInput(input)
        if (groundTriangles.isNotEmpty()) {
            shader.uploadInt(GROUND_UNIFORM, 1)
            cmd.draw(groundTriangles.size * 3, 0)
        }
        if (triangles.isNotEmpty()) {
            shader.uploadInt(GROUND_UNIFORM, 0)
            cmd.draw(triangles.size * 3, groundTriangles.size * 3)
        }
    }

    /** Ground lines then the others, uploaded once into one buffer and drawn as two ranges (ground pull on, then off). */
    private fun drawLines(cmd: RhiCommandList) {
        if (groundLines.isEmpty() && lines.isEmpty()) return
        val data = ensureLines(groundLines.size + lines.size)
        data.clear()
        for (batch in arrayOf(groundLines, lines)) for (line in batch) {
            vertex(data, line.from, line.color); vertex(data, line.to, line.color)
        }
        data.flip()
        vbo?.update(0, data)
        val input = vao ?: return
        cmd.setPipeline(linePipelines.get(shader, input.layout) ?: return)
        cmd.setVertexInput(input)
        if (groundLines.isNotEmpty()) {
            shader.uploadInt(GROUND_UNIFORM, 1)
            cmd.draw(groundLines.size * 2, 0)
        }
        if (lines.isNotEmpty()) {
            shader.uploadInt(GROUND_UNIFORM, 0)
            cmd.draw(lines.size * 2, groundLines.size * 2)
        }
    }

    private fun vertex(data: FloatBuffer, p: Vector3f, color: Vector3f) {
        data.put(p.x).put(p.y).put(p.z).put(color.x).put(color.y).put(color.z)
    }

    private fun lineBytes(lines: Int) = lines.toLong() * 2 * FLOATS_PER_VERTEX * Float.SIZE_BYTES
    private fun triangleBytes(triangles: Int) = triangles.toLong() * 3 * FLOATS_PER_VERTEX * Float.SIZE_BYTES

    /** The line staging, with the GPU buffer grown (doubling) to hold [count] lines. */
    private fun ensureLines(count: Int): FloatBuffer {
        if (count > lineCapacity) {
            var capacity = lineCapacity
            while (capacity < count) capacity *= 2
            lineCapacity = capacity
            lineVertexData?.let(NativeMemory::free)
            lineVertexData = NativeMemory.allocFloats(capacity * 2 * FLOATS_PER_VERTEX)
            vbo?.resize(lineBytes(capacity))
        }
        return lineVertexData!!
    }

    /** The triangle staging, with the GPU buffer grown (doubling) to hold [count] triangles. */
    private fun ensureTriangles(count: Int): FloatBuffer {
        if (count > triangleCapacity) {
            var capacity = triangleCapacity
            while (capacity < count) capacity *= 2
            triangleCapacity = capacity
            triangleVertexData?.let(NativeMemory::free)
            triangleVertexData = NativeMemory.allocFloats(capacity * 3 * FLOATS_PER_VERTEX)
            triangleVbo?.resize(triangleBytes(capacity))
        }
        return triangleVertexData!!
    }

    /** False (and one warning) once [maxLines] lines are queued. */
    private fun roomForLine(): Boolean {
        if (lines.size + groundLines.size < maxLines) return true
        if (!warnedLines) { warnedLines = true; log.warning("DebugRenderer: over $maxLines lines queued; further lines are dropped") }
        return false
    }

    /** False (and one warning) when [n] more triangles would pass [maxTriangles]. */
    private fun roomForTriangles(n: Int): Boolean {
        if (triangles.size + groundTriangles.size + n <= maxTriangles) return true
        if (!warnedTriangles) { warnedTriangles = true; log.warning("DebugRenderer: over $maxTriangles triangles queued; further triangles are dropped") }
        return false
    }

    /** Lines and triangles queued for the next [draw] (tests). */
    internal val queuedLines: Int get() = lines.size + groundLines.size
    internal val queuedTriangles: Int get() = triangles.size + groundTriangles.size

    /** Vertices of the ground ribbons queued this frame (tests: they must lie on the floor plane). */
    internal fun groundTriangleVertices(): List<Vector3f> = groundTriangles.flatMap { listOf(it.v1, it.v2, it.v3) }

    /**
     * A line lying on a horizontal floor, e.g. the editor grid: it gets the grazing-angle depth pull
     * ([GroundDepthPull]) so it does not z-fight with the floor far away.
     */
    fun addGroundLine3D(from: Vector3f, to: Vector3f, color: Vector3f, lifetime: Int = 1) {
        if (!roomForLine()) return
        groundLines.add(Line3D(Vector3f(from), Vector3f(to), Vector3f(color), lifetime))
    }

    fun addLine3D(from: Vector3f, to: Vector3f, color: Vector3f = Vector3f(0f, 1f, 0f), lifetime: Int = 1) {
        if (!roomForLine()) return
        lines.add(Line3D(Vector3f(from), Vector3f(to), Vector3f(color), lifetime))
    }

    fun addThickLineQuad3D(
        from: Vector3f,
        to: Vector3f,
        color: Vector3f = Vector3f(0f, 1f, 0f),
        thickness: Float = 0.08f,
        lifetime: Int = 1,
        /** True for a ribbon lying on a horizontal floor (the grid's X/Z axes): it gets the ground depth pull. */
        ground: Boolean = false,
    ) {
        if (!roomForTriangles(2)) return
        
        val direction = Vector3f(to).sub(from)
        val lineLength = direction.length()

        if (lineLength < 0.001f) return
        
        val lineDir = direction.normalize()
        val cameraToLine =
            Vector3f(from).sub(cameraManager.transform.worldMatrix.getTranslation(Vector3f())).normalize()
        
        // Ground ribbons lie flat in the floor plane (a camera-facing one would dip half its width below the floor)
        var perpendicular = if (ground) Vector3f(lineDir).cross(0f, 1f, 0f).normalize() else Vector3f(lineDir).cross(cameraToLine).normalize()
        
        if (perpendicular.length() < 0.01f || !perpendicular.isFinite) {
            val up = if (abs(lineDir.y) > 0.9f) UNIT_Z else WORLD_UP
            perpendicular = Vector3f(lineDir).cross(up).normalize()
        }
        
        perpendicular.mul(thickness * 0.5f)

        val v1 = Vector3f(from).add(perpendicular)
        val v2 = Vector3f(from).sub(perpendicular)
        val v3 = Vector3f(to).add(perpendicular)
        val v4 = Vector3f(to).sub(perpendicular)
        
        val target = if (ground) groundTriangles else triangles
        target.add(Triangle3D(v1, v2, v3, Vector3f(color), lifetime))
        target.add(Triangle3D(v2, v4, v3, Vector3f(color), lifetime))
    }

    fun addTriangle3D(v1: Vector3f, v2: Vector3f, v3: Vector3f, color: Vector3f, lifetime: Int = 1) {
        if (!roomForTriangles(1)) return
        triangles.add(Triangle3D(Vector3f(v1), Vector3f(v2), Vector3f(v3), Vector3f(color), lifetime))
    }

    fun drawCircle(center: Vector3f, radius: Float, axis: Vector3f, color: Vector3f, segments: Int = 32) {
        val ortho1 = if (abs(axis.x) > 0.9f) WORLD_UP else UNIT_X
        val v1 = Vector3f(axis).cross(ortho1).normalize().mul(radius)
        val v2 = Vector3f(axis).cross(v1).normalize().mul(radius)

        var lastPt = Vector3f(center).add(v1)
        for (i in 1..segments) {
            val angle = (i.toFloat() / segments) * Math.PI.toFloat() * 2f
            val nextPt = Vector3f(center)
                .add(Vector3f(v1).mul(cos(angle.toDouble()).toFloat()))
                .add(Vector3f(v2).mul(sin(angle.toDouble()).toFloat()))

            addLine3D(lastPt, nextPt, color)
            lastPt = nextPt
        }
    }

    fun addCylinder3D(
        center: Vector3f,
        rotation: Quaternionf,
        radius: Float,
        height: Float,
        axis: Int,
        color: Vector3f
    ) {
        val halfHeight = height / 2f
        val segments = 16
        val axisVec = when(axis) {
            0 -> UNIT_X
            1 -> WORLD_UP
            else -> UNIT_Z
        }
        val ortho1 = if (abs(axisVec.y()) > 0.9f) UNIT_X else WORLD_UP
        val v1 = Vector3f(axisVec).cross(ortho1).normalize().mul(radius)
        val v2 = Vector3f(axisVec).cross(v1).normalize().mul(radius)

        for (i in 0 until segments) {
            val a1 = (i.toFloat() / segments) * Math.PI.toFloat() * 2f
            val a2 = ((i + 1).toFloat() / segments) * Math.PI.toFloat() * 2f
            val p1 = Vector3f(v1).mul(cos(a1.toDouble()).toFloat()).add(Vector3f(v2).mul(sin(a1.toDouble()).toFloat()))
            val p2 = Vector3f(v1).mul(cos(a2.toDouble()).toFloat()).add(Vector3f(v2).mul(sin(a2.toDouble()).toFloat()))
            val bottom1 = Vector3f(p1).add(Vector3f(axisVec).mul(-halfHeight))
            val bottom2 = Vector3f(p2).add(Vector3f(axisVec).mul(-halfHeight))
            val top1 = Vector3f(p1).add(Vector3f(axisVec).mul(halfHeight))
            val top2 = Vector3f(p2).add(Vector3f(axisVec).mul(halfHeight))
            rotation.transform(bottom1).add(center)
            rotation.transform(bottom2).add(center)
            rotation.transform(top1).add(center)
            rotation.transform(top2).add(center)
            addLine3D(bottom1, bottom2, color)
            addLine3D(top1, top2, color)
            addLine3D(bottom1, top1, color)
        }
    }

    fun addBox3D(center: Vector3f, rotation: Quaternionf, halfExtents: Vector3f, color: Vector3f) {
        val h = halfExtents
        val corners = arrayOf(
            Vector3f(-h.x, -h.y, -h.z), Vector3f(h.x, -h.y, -h.z),
            Vector3f(h.x, h.y, -h.z), Vector3f(-h.x, h.y, -h.z),
            Vector3f(-h.x, -h.y, h.z), Vector3f(h.x, -h.y, h.z),
            Vector3f(h.x, h.y, h.z), Vector3f(-h.x, h.y, h.z)
        )
        corners.forEach { c -> rotation.transform(c).add(center) }
        addLine3D(corners[0], corners[1], color)
        addLine3D(corners[1], corners[2], color)
        addLine3D(corners[2], corners[3], color)
        addLine3D(corners[3], corners[0], color)
        addLine3D(corners[4], corners[5], color)
        addLine3D(corners[5], corners[6], color)
        addLine3D(corners[6], corners[7], color)
        addLine3D(corners[7], corners[4], color)
        addLine3D(corners[0], corners[4], color)
        addLine3D(corners[1], corners[5], color)
        addLine3D(corners[2], corners[6], color)
        addLine3D(corners[3], corners[7], color)
    }
}

private class Line3D(val from: Vector3f, val to: Vector3f, val color: Vector3f, var lifetime: Int) {
    fun beginFrame(): Int = --lifetime
}

private class Triangle3D(val v1: Vector3f, val v2: Vector3f, val v3: Vector3f, val color: Vector3f, var lifetime: Int) {
    fun beginFrame(): Int = --lifetime
}
