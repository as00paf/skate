package com.pafoid.skate.engine.render.rhi.vulkan

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.loaders.ShaderLoader
import com.pafoid.skate.engine.render.data.VertexLayouts
import com.pafoid.skate.engine.render.rhi.AttributeType
import com.pafoid.skate.engine.render.rhi.BufferDesc
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.CompareFunc
import com.pafoid.skate.engine.render.rhi.CullMode
import com.pafoid.skate.engine.render.rhi.DepthState
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PipelineState
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.ShaderDesc
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.VertexAttribute
import com.pafoid.skate.engine.render.rhi.VertexBinding
import com.pafoid.skate.engine.render.rhi.VertexLayoutDesc
import com.pafoid.skate.engine.render.rhi.Wrap
import com.pafoid.skate.testing.GpuTest
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

@GpuTest
class VulkanResourcesGpuTest {
    private lateinit var device: VulkanDevice
    private val resources get() = device.resources

    @BeforeEach
    fun setUp() {
        assumeTrue(RhiBackend.selected() == RhiBackend.VULKAN, "Vulkan is opt-in: set SKATE_RHI=vulkan")
        val created = runCatching { VulkanDevice.create() }
        assumeTrue(created.isSuccess, "no Vulkan driver")
        device = created.getOrThrow()
    }

    @AfterEach
    fun tearDown() {
        if (::device.isInitialized) device.close()
    }

    private fun bytes(vararg values: Int) = ByteBuffer.allocateDirect(values.size).also { b -> values.forEach { b.put(it.toByte()) } }.flip()

    private fun rgba(w: Int, h: Int, texel: (Int, Int) -> IntArray): ByteBuffer {
        val b = ByteBuffer.allocateDirect(w * h * 4)
        for (y in 0 until h) for (x in 0 until w) texel(x, y).forEach { b.put(it.toByte()) }
        return b.flip()
    }

    private fun tex(t: Any) = t as VkRhiTexture

    @Test
    fun Texture2D_UploadsAndGeneratesItsMipChain() {
        val size = 64
        val desc = TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, size, size, mipLevels = TextureDesc.fullMipChain(size, size),
            sampler = SamplerDesc(Filter.LINEAR_MIPMAP_LINEAR, Filter.LINEAR))
        val t = tex(device.createTexture(desc))
        val data = rgba(size, size) { x, _ -> if (x < size / 2) intArrayOf(255, 0, 0, 255) else intArrayOf(0, 0, 255, 255) }
        t.upload(0, 0, data.duplicate())
        t.generateMips()
        val level0 = t.read(0, 0)
        assertArrayEquals(ByteArray(size * size * 4).also { data.duplicate().get(it) }, level0)
        val last = t.read(desc.mipLevels - 1, 0).map { it.toInt() and 0xFF }
        assertEquals(1 * 4, last.size, "1x1 top level")
        assertTrue(abs(last[0] - 128) <= 2 && abs(last[2] - 128) <= 2, "half red, half blue averages to purple: $last")
        t.close()
    }

    @Test
    fun Regions_InAnOpenFrame_KeepTheirOrderWithoutAWait() {
        val errors = VulkanDevice.validationErrors
        assertTrue(device.validation, "no Vulkan validation layer")
        val desc = TextureDesc(TextureType.TEXTURE_2D, PixelFormat.R8, 4, 4, mipLevels = 3)
        val a = tex(device.createTexture(desc))
        val b = tex(device.createTexture(desc))
        val target = device.createRenderTarget(RenderTargetDesc(4, 4))
        fun flat(value: Int) = bytes(*IntArray(16) { value })
        a.upload(0, 0, flat(10))
        b.upload(0, 0, flat(10))
        device.beginFrame()
        val waits = device.queueWaits
        a.uploadRegion(0, 0, 4, 4, flat(20))
        a.uploadRegion(1, 1, 2, 1, bytes(30, 31))
        b.uploadRegion(3, 3, 1, 1, bytes(40))
        a.uploadRegion(2, 1, 1, 1, bytes(50))
        device.commandList().beginPass(target)
        device.commandList().endPass()
        assertEquals(waits, device.queueWaits, "regions between passes do not wait")

        val texels = a.read(0, 0).map { it.toInt() }
        assertEquals(List(16) { mapOf(5 to 30, 6 to 50)[it] ?: 20 }, texels, "the last write of a texel wins")
        a.uploadRegion(0, 0, 4, 4, flat(60))
        a.generateMips()
        assertEquals(listOf(60), a.read(2, 0).map { it.toInt() }, "mips follow the region recorded before them")
        a.uploadRegion(0, 0, 1, 1, bytes(70))
        a.upload(0, 0, flat(80))
        assertEquals(List(16) { 80 }, a.read(0, 0).map { it.toInt() }, "a whole upload replaces the region")

        device.commandList().beginPass(target)
        b.uploadRegion(0, 0, 1, 1, bytes(90))
        device.commandList().endPass()
        device.endFrame()
        val other = b.read(0, 0).map { it.toInt() }
        assertEquals(List(16) { mapOf(0 to 90, 15 to 40)[it] ?: 10 }, other, "inside a pass it still arrives")
        listOf(a, b, target).forEach { it.close() }
        assertEquals(errors, VulkanDevice.validationErrors, "Vulkan validation errors")
    }

    @Test
    fun Region_InsideAPass_AfterOneBetweenPasses_ShowsInTheDrawsThatFollow() {
        val errors = VulkanDevice.validationErrors
        val texture = tex(device.createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.R8, 4, 4)))
        fun flat(value: Int) = bytes(*IntArray(16) { value })
        texture.upload(0, 0, flat(10))
        val target = device.createRenderTarget(RenderTargetDesc(4, 4))
        val shader = device.createShader(ShaderDesc("texels", QUAD_VERTEX, TEXELS))
        val corners = floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, -1f, 1f, 1f, -1f, 1f)
        val quad = device.createBuffer(BufferUsage.VERTEX, BufferUpdate.DYNAMIC, corners)
        val binding = VertexBinding(8, listOf(VertexAttribute(0, AttributeType.VEC2, 0)))
        val layout = device.createVertexLayout(VertexLayoutDesc(listOf(binding)))
        val state = PipelineState(depth = DepthState.DISABLED, cull = CullMode.NONE)
        val pipeline = device.createPipeline(state.desc(shader, layout))
        val cmd = device.commandList()

        device.beginFrame()
        texture.uploadRegion(0, 0, 4, 4, flat(20))
        cmd.beginPass(target, clear = ClearValues(floatArrayOf(1f, 1f, 1f, 1f), 1f), viewport = IntRect(0, 0, 4, 3))
        cmd.setPipeline(pipeline)
        cmd.setVertexInput(device.createVertexInput(layout, listOf(quad), null))
        cmd.setTexture(0, texture)
        cmd.setScissor(IntRect(0, 0, 1, 4))
        cmd.draw(6)
        cmd.setScissor(IntRect(3, 0, 1, 4))
        texture.uploadRegion(3, 0, 1, 2, bytes(90, 91))
        cmd.draw(6)
        cmd.endPass()
        cmd.setScissor(null)
        device.endFrame()

        val out = ByteBuffer.allocateDirect(4 * 4 * 4)
        device.readPixels(target, 0, IntRect(0, 0, 4, 4), PixelFormat.RGBA8, out)
        val rows = List(4) { y -> List(4) { x -> out.get((y * 4 + x) * 4).toInt() and 0xFF } }
        val drawn = listOf(listOf(20, 255, 255, 90), listOf(20, 255, 255, 91), listOf(20, 255, 255, 20))
        assertEquals(drawn + listOf(List(4) { 255 }), rows, "the pass goes on with its contents, viewport and scissor")
        assertEquals(List(16) { mapOf(3 to 90, 7 to 91)[it] ?: 20 }, texture.read(0, 0).map { it.toInt() })
        cmd.setTexture(0, null)
        listOf(texture, target, pipeline, shader, quad).forEach { it.close() }
        assertEquals(errors, VulkanDevice.validationErrors, "Vulkan validation errors")
    }

    @Test
    fun ArrayCubeAndRgb8_KeepEveryLayer() {
        val array = tex(device.createTexture(TextureDesc(TextureType.TEXTURE_2D_ARRAY, PixelFormat.RGBA8, 2, 2, layers = 3)))
        for (layer in 0 until 3) array.upload(0, layer, rgba(2, 2) { _, _ -> intArrayOf(layer * 50, 1, 2, 255) })
        for (layer in 0 until 3) assertEquals(layer * 50, array.read(0, layer)[0].toInt() and 0xFF, "array layer $layer")

        val cube = tex(device.createTexture(TextureDesc(TextureType.CUBE, PixelFormat.RGB8, 1, 1, layers = 6)))
        for (face in 0 until 6) cube.upload(0, face, bytes(face * 40, 7, 9))
        for (face in 0 until 6) {
            assertArrayEquals(byteArrayOf((face * 40).toByte(), 7, 9, -1), cube.read(0, face), "cube face $face, widened to RGBA")
        }
        array.close(); cube.close()
    }

    @Test
    fun Texture3D_KeepsEverySlice_AndAveragesThemInItsMips() {
        val desc = TextureDesc(TextureType.TEXTURE_3D, PixelFormat.RGBA8, 4, 4, mipLevels = 3, depth = 4)
        val volume = tex(device.createTexture(desc))
        val data = ByteBuffer.allocateDirect(4 * 4 * 4 * 4)
        for (z in 0 until 4) data.put(rgba(4, 4) { x, y -> intArrayOf(x * 60, y * 60, z * 60, 255) })
        val texels = ByteArray(data.capacity()).also { data.flip().duplicate().get(it) }
        volume.upload(0, 0, data)
        volume.generateMips()
        assertArrayEquals(texels, volume.read(0, 0))
        val half = volume.read(1, 0).map { it.toInt() and 0xFF }
        assertEquals(2 * 2 * 2 * 4, half.size, "level 1 has two slices")
        for (slice in 0 until 2) {
            val blue = half[slice * 16 + 2]
            assertTrue(abs(blue - (30 + slice * 120)) <= 1, "slice $slice averages two: $blue")
        }
        val last = volume.read(2, 0).map { it.toInt() and 0xFF }
        assertTrue(last.take(3).all { abs(it - 90) <= 1 }, "the last level averages the volume: $last")
        volume.close()
    }

    @Test
    fun DepthArray_WithACompareSampler_UploadsFloats() {
        val depth = tex(device.createTexture(TextureDesc(TextureType.TEXTURE_2D_ARRAY, PixelFormat.DEPTH32F, 2, 2, layers = 2,
            sampler = SamplerDesc(Filter.LINEAR, Filter.LINEAR, Wrap.CLAMP_TO_EDGE, compare = CompareFunc.LESS_EQUAL))))
        for (layer in 0 until 2) {
            val b = ByteBuffer.allocateDirect(16).order(ByteOrder.LITTLE_ENDIAN)
            repeat(4) { b.putFloat(0.25f * (layer + 1)) }
            depth.upload(0, layer, b.flip())
        }
        for (layer in 0 until 2) {
            val back = ByteBuffer.wrap(depth.read(0, layer)).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(0.25f * (layer + 1), back.getFloat(0), "depth layer $layer")
        }
        depth.close()
    }

    @Test
    fun Samplers_AreSharedByState() {
        val before = resources.samplers.size
        val a = tex(device.createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, 1, 1)))
        val b = tex(device.createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, 1, 1)))
        assertEquals(a.vkSampler, b.vkSampler)
        b.setSampler(SamplerDesc(wrap = Wrap.CLAMP_TO_EDGE))
        assertNotEquals(a.vkSampler, b.vkSampler)
        assertTrue(resources.samplers.size <= before + 2)
        a.close(); b.close()
    }

    @Test
    fun Buffers_EveryUsageAndUpdate_AndDynamicVersions() {
        val vertices = device.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, FloatArray(30) { it.toFloat() })
        val indices = device.createBuffer(BufferUsage.INDEX, BufferUpdate.STATIC, intArrayOf(0, 1, 2))
        val dynamic = device.createBuffer(BufferDesc(BufferUsage.VERTEX, 1024, BufferUpdate.DYNAMIC)) as VkRhiBuffer
        val stream = device.createBuffer(BufferUsage.INSTANCE, BufferUpdate.STREAM, FloatArray(0))
        val uniform = device.createBuffer(BufferDesc(BufferUsage.UNIFORM, 256, BufferUpdate.DYNAMIC)) as VkRhiBuffer
        vertices.update(0, FloatArray(3) { 9f })
        stream.resize(4096)
        stream.update(0, FloatArray(12) { 1f })
        indices.replace(intArrayOf(2, 1, 0, 0, 2, 3))
        uniform.update(16, floatArrayOf(4f))
        assertEquals(4f, uniform.contents.getFloat(16))

        resources.frames.beginFrame(0)
        dynamic.update(0, FloatArray(8) { 1f })
        fun bound(): Pair<Long, Long> { dynamic.resolve(resources.frames); return dynamic.boundBuffer to dynamic.boundOffset }
        val first = bound()
        assertEquals(first, bound(), "same frame, no write: same version")
        dynamic.update(0, FloatArray(8) { 2f })
        assertNotEquals(first, bound(), "written between draws: new version")
        val pushes = dynamic.versionPushes
        resources.frames.beginFrame(1)
        bound()
        assertEquals(pushes + 1, dynamic.versionPushes, "a new frame pushes again (its slot's ring may be reused)")

        val layout = device.createVertexLayout(VertexLayouts.mesh(listOf(0 to com.pafoid.skate.engine.render.rhi.AttributeType.VEC3)))
        device.createVertexInput(layout, listOf(vertices), indices).close()
        listOf(vertices, indices, dynamic, stream, uniform).forEach { it.close() }
    }

    @Test
    fun RenderTargets_ColorDepthFloatAndLayeredDepth() {
        val scene = device.createRenderTarget(RenderTargetDesc(320, 200)) as VkRhiRenderTarget
        assertEquals(TextureType.TEXTURE_2D, scene.depthTexture().orFail().desc.type)
        scene.resize(64, 32)
        assertEquals(64, scene.colorTexture().desc.width)

        val picking = device.createRenderTarget(RenderTargetDesc(8, 8, colors = listOf(PixelFormat.RGB32F))) as VkRhiRenderTarget
        assertEquals(TextureType.TEXTURE_2D, picking.colors.single().desc.type)

        val shadow = device.createRenderTarget(RenderTargetDesc(256, 256, colors = emptyList(), layers = 4, layered = true,
            depthSampler = SamplerDesc(Filter.LINEAR, Filter.LINEAR, Wrap.CLAMP_TO_EDGE, compare = CompareFunc.LESS_EQUAL))) as VkRhiRenderTarget
        val layer3 = shadow.depth.orFail().layerView(3)
        assertNotEquals(shadow.depth.orFail().view, layer3, "a layered target renders through per-layer views")
        listOf(scene, picking, shadow).forEach { it.close() }
    }

    @Test
    fun ShaderPipelineAndTimer_ForTheDefaultProgram() {
        val shader: Shader = ShaderLoader(device = { device }).loadShader(Assets.Shaders.SHADER_3D_DEFAULT)
        shader.uploadFloat("uTextureScale", 2f)
        shader.uploadInt("u_BaseColorTexture", 0)
        val rhi = shader.rhi as VkRhiShader
        assertTrue(rhi.compiled.bindings.any { it.descriptor.name == "LightBlock" })
        assertTrue(rhi.bindUniformBlock("LightBlock", 1))
        val layout = device.createVertexLayout(VertexLayouts.mesh(listOf(0 to com.pafoid.skate.engine.render.rhi.AttributeType.VEC3)))
        device.createPipeline(PipelineState().desc(rhi, layout)).close()
        assertEquals(-1L, device.createTimer().latestNs)
        shader.destroy()
    }

    @Test
    fun Allocations_AreFreedOnClose() {
        val live = resources.allocator.liveAllocations
        val t = device.createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, 16, 16))
        val b = device.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, FloatArray(16))
        val rt = device.createRenderTarget(RenderTargetDesc(16, 16))
        assertTrue(resources.allocator.liveAllocations > live)
        t.close(); b.close(); rt.close()
        assertEquals(live, resources.allocator.liveAllocations)
    }

    private companion object {
        val QUAD_VERTEX = """
            |#version 330 core
            |layout(location = 0) in vec2 aPos;
            |void main() {
            |    gl_Position = vec4(aPos, 0.0, 1.0);
            |}
            |""".trimMargin()

        val TEXELS = """
            |#version 330 core
            |uniform sampler2D uTexels;
            |out vec4 color;
            |void main() {
            |    color = vec4(texelFetch(uTexels, ivec2(gl_FragCoord.xy), 0).r, 0.0, 0.0, 1.0);
            |}
            |""".trimMargin()
    }
}
