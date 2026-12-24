package com.pafoid.skate.engine.render.data

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.render.renderer.Renderer2D
import com.pafoid.skate.engine.render.rhi.BufferDesc
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.RhiBuffer
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiVertexInput
import com.pafoid.skate.engine.utils.EntityIdEncoder
import com.pafoid.skate.engine.utils.RenderConsts2D.MAX_BATCH_TEXTURES
import com.pafoid.skate.engine.utils.RenderConsts2D.SAMPLER_INDICES
import com.pafoid.skate.engine.utils.RenderConsts2D.VERTEX_SIZE
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import org.joml.Vector2f
import org.joml.Vector4f

class RenderBatch2D(
    private val maxBatchSize: Int,
    private val zIndex: Int,
    private val renderer: Renderer2D
) : Comparable<RenderBatch2D> {

    private val sprites = arrayOfNulls<Renderable2D>(maxBatchSize * 4)
    private var numSprites = 0
    private var hasRoom = true
    private var vertices: FloatArray = FloatArray(maxBatchSize * 4 * VERTEX_SIZE)
    private val textureSlots = mutableListOf<Texture>()

    private var vbo: RhiBuffer? = null
    private var ebo: RhiBuffer? = null
    private var input: RhiVertexInput? = null

    /** The shader samples a fixed uTextures[MAX_BATCH_TEXTURES] array (GL 3.3 guarantees 16 units). */
    private val maxTextureSlots = MAX_BATCH_TEXTURES

    private val currentPos = Vector4f()

    fun start() {
        val device = RhiContext.require()
        val vertexBytes = vertices.size.toLong() * Float.SIZE_BYTES
        val vertexBuffer = device.createBuffer(BufferDesc(BufferUsage.VERTEX, vertexBytes, BufferUpdate.DYNAMIC))
        vbo = vertexBuffer
        ebo = device.createBuffer(BufferUsage.INDEX, BufferUpdate.STATIC, generateIndices())
        input = device.createVertexInput(device.createVertexLayout(VertexLayouts.BATCH_2D), listOf(vertexBuffer), ebo)
    }

    fun addSprite(renderable2D: Renderable2D) {
        val index = numSprites
        sprites[index] = renderable2D
        numSprites++

        val texture = renderable2D.spriteRenderer.sprite.texture
        if (texture != null) {
            if (!textureSlots.contains(texture)) {
                textureSlots.add(texture)
            }
        }

        loadVertexProperties(index)

        if (numSprites >= maxBatchSize) {
            hasRoom = false
        }
    }

    fun render(shader: Shader) {
        var rebufferData = false
        for (i in 0 until numSprites) {
            loadVertexProperties(i)
            rebufferData = true
        }

        if (rebufferData) {
            vbo?.update(0, vertices)
        }

        shader.start()

        shader.uploadMat4f(Uniforms.PROJECTION, renderer.camera.projection)
        shader.uploadMat4f(Uniforms.VIEW, renderer.camera.view)

        val cmd = RhiContext.require().commandList()
        for (i in 0 until textureSlots.size) cmd.setTexture(i, textureSlots[i].rhi)
        shader.uploadIntArray(Uniforms.TEXTURES, SAMPLER_INDICES)

        val vertexInput = input ?: return
        val pipeline = renderer.pipelines.get(shader, vertexInput.layout) ?: return
        cmd.setPipeline(pipeline)
        cmd.setVertexInput(vertexInput)
        cmd.drawIndexed(numSprites * 6)

        shader.stop()
    }

    /** Slot index of [texture], or -1 when there is no texture. */
    private fun findTextureId(texture: Texture?): Int {
        if (texture == null) return -1
        for (i in textureSlots.indices) {
            if (textureSlots[i] == texture) {
                return i
            }
        }
        return -1
    }

    private fun loadVertex(
        offset: Int,
        position: Vector4f,
        color: Vector4f,
        texCoord: Vector2f,
        texId: Int,
        entityId: Float
    ) {
        vertices[offset] = position.x
        vertices[offset + 1] = position.y

        vertices[offset + 2] = color.x
        vertices[offset + 3] = color.y
        vertices[offset + 4] = color.z
        vertices[offset + 5] = color.w

        vertices[offset + 6] = texCoord.x
        vertices[offset + 7] = texCoord.y

        vertices[offset + 8] = texId.toFloat()

        vertices[offset + 9] = entityId
    }

    private fun loadVertexProperties(index: Int) {
        val renderable = sprites[index] ?: return
        val go = renderable.spriteRenderer.gameObject ?: return

        var offset = index * 4 * VERTEX_SIZE

        val color = renderable.spriteRenderer.color
        val texCoords = renderable.spriteRenderer.sprite.texCoords
        val texId = findTextureId(renderable.spriteRenderer.sprite.texture)
        val entityId = EntityIdEncoder.encode(go.uId)

        for (i in 0..3) {
            currentPos.set(0f, 0f, 0f, 1f)
            when (i) {
                1 -> currentPos.x = 1f
                2 -> {
                    currentPos.x = 1f
                    currentPos.y = 1f
                }

                3 -> currentPos.y = 1f
            }

            currentPos.mul(renderable.position)

            loadVertex(offset, currentPos, color, texCoords[i], texId, entityId)
            offset += VERTEX_SIZE
        }
    }

    private fun generateIndices(): IntArray {
        val elements = IntArray(6 * maxBatchSize)
        for (i in 0 until maxBatchSize) {
            loadElementIndices(elements, i)
        }
        return elements
    }

    private fun loadElementIndices(elements: IntArray, index: Int) {
        val offsetArrayIndex = 6 * index
        val offset = 4 * index

        elements[offsetArrayIndex] = offset + 3
        elements[offsetArrayIndex + 1] = offset + 2
        elements[offsetArrayIndex + 2] = offset + 0

        elements[offsetArrayIndex + 3] = offset + 0
        elements[offsetArrayIndex + 4] = offset + 2
        elements[offsetArrayIndex + 5] = offset + 1
    }

    fun hasRoom(): Boolean {
        return hasRoom
    }

    fun hasTextureRoom(): Boolean {
        return textureSlots.size < maxTextureSlots
    }

    fun hasTexture(tex: Texture): Boolean {
        return textureSlots.contains(tex)
    }

    fun zIndex(): Int {
        return zIndex
    }

    override fun compareTo(other: RenderBatch2D): Int {
        return Integer.compare(this.zIndex, other.zIndex)
    }

    fun clear() {
        numSprites = 0
        textureSlots.clear()
        hasRoom = true
    }

    fun destroy() {
        input?.close()
        vbo?.close()
        ebo?.close()
        input = null; vbo = null; ebo = null
    }
}

