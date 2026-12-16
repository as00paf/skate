package com.pafoid.skate.engine.render.material

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.DayNightCycleComponent
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.RuntimeMeshPool
import com.pafoid.skate.engine.render.post.ToneCurve
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.MAIN
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.RhiBackend
import com.pafoid.skate.engine.render.rhi.vulkan.VulkanDevice
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.abs

/**
 * A grey swatch of sRGB 128 (linear 0.216) on flat quads facing the camera, drawn by the geometry pass alone (no
 * bloom or FXAA), on the backend SKATE_RHI selects. Each quad's centre pixel is turned back into radiance through the
 * tone curve, minus a black quad's (whatever sky light is left):
 * - emissive, no sun: the swatch as an emissive colour, as an RGBA8 texture (the shader decodes it) and as an SRGBA8
 *   texture (the GPU decodes it) each emit 0.216, not 0.502;
 * - base colour, lit by the sun: the swatch reflects 0.216 of what white reflects, whichever way it is given.
 * Writes `build/ren108/{emissive,albedo}-<backend>.png`.
 */
@GpuTest
class SrgbSwatchGpuTest {
    private val out = File("build/ren108")
    private val added = ArrayList<GameObject>()

    /** Width of the view at [DISTANCE], from the camera that draws the frames (read in [stage]). */
    private var viewWidth = 0f

    @Test
    fun SrgbSwatch_LightsAsItsLinearValue_ThroughColourParamsAndBothTextureFormats() {
        assumeTrue(glfwInit(), "no GLFW")
        val vulkan = RhiBackend.selected() == RhiBackend.VULKAN
        if (vulkan) assumeTrue(runCatching { VulkanDevice.create().close() }.isSuccess, "no Vulkan driver")
        val backend = if (vulkan) "vulkan" else "gl"
        val views = listOf(
            ParityView("emissive", MAIN, geometryOnly) { e -> stage(e, sunOn = false) },
            ParityView("albedo", MAIN, geometryOnly) { e -> stage(e, sunOn = true) },
        )
        val harness = BackendParityHarness(out, W, H)
        val frames = harness.renderAll({ if (vulkan) VulkanDevice.create() else OpenGlDevice.create() }, gl = !vulkan,
            views)
        frames.forEach { (name, rgba) -> harness.png("$name-$backend", rgba) }

        val failures = ArrayList<String>()
        val expected = Srgb.toLinear(SWATCH / 255f)

        val emissive = frames.getValue("emissive")
        val black = radiance(emissive, 0)
        val param = radiance(emissive, 1) - black
        println("ren108 $backend emissive: black %.4f, param %.4f, rgba8 %.4f, srgba8 %.4f (expected %.4f)".format(
            black, param, radiance(emissive, 2) - black, radiance(emissive, 3) - black, expected))
        if (abs(param - expected) > EMISSIVE_TOLERANCE) {
            failures += "emissive colour emits %.4f, expected %.4f".format(param, expected)
        }
        for (q in 2..3) if (level(emissive, q) - level(emissive, 1) !in -2..2) {
            failures += "emissive ${QUADS[q]} draws ${level(emissive, q)}, the colour param ${level(emissive, 1)}"
        }

        val albedo = frames.getValue("albedo")
        val dark = radiance(albedo, 0)
        val white = radiance(albedo, 1) - dark
        val ratio = (radiance(albedo, 2) - dark) / white
        println("ren108 $backend albedo: black %.4f, white %.4f, swatch/white %.4f (expected %.4f); levels %s".format(
            dark, white, ratio, expected, (0 until 5).map { level(albedo, it) }))
        if (white < MIN_WHITE) failures += "the sun barely lights white: %.4f".format(white)
        if (abs(ratio - expected) > RATIO_TOLERANCE) {
            failures += "swatch reflects %.4f of white, expected %.4f".format(ratio, expected)
        }
        for (q in 3..4) if (level(albedo, q) - level(albedo, 2) !in -2..2) {
            failures += "base colour ${ALBEDO_QUADS[q]} draws ${level(albedo, q)}, the colour param ${level(albedo, 2)}"
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    private val geometryOnly = { pass: String -> pass == "GeometryPass" || pass == "ShadowPass" }

    /** Quads in a row at [ROW], camera in front; the scene's own lights and sky light off, the sun on request. */
    private fun stage(e: Engine, sunOn: Boolean) {
        val scene = checkNotNull(e.sceneManager.currentScene)
        for (go in added) {
            go.parent?.removeChild(go)
            go.getComponent<RenderComponent>()?.model?.let(RuntimeMeshPool.shared::release)
        }
        added.clear()
        scene.getComponent<EnvironmentComponent>()?.enabled = false
        scene.getComponent<DayNightCycleComponent>()?.enabled = false
        val sun = checkNotNull(findSun(scene)) { "no sun" }
        sun.enabled = sunOn
        sun.direction.set(0f, 0f, -1f)
        sun.color.set(1f, 1f, 1f)
        sun.intensity = SUN

        val unorm = swatchTexture(e, PixelFormat.RGBA8)
        val srgb = swatchTexture(e, PixelFormat.SRGBA8)
        val grey = SWATCH / 255f
        val materials = if (!sunOn) {
            listOf(
                Material(baseColor = Vector4f(0f, 0f, 0f, 1f), roughnessFactor = 1f),
                Material(baseColor = Vector4f(0f, 0f, 0f, 1f), roughnessFactor = 1f, emissiveFactor = Vector3f(grey)),
                Material(baseColor = Vector4f(0f, 0f, 0f, 1f), roughnessFactor = 1f, emissiveFactor = Vector3f(1f),
                    emissiveTexture = unorm),
                Material(baseColor = Vector4f(0f, 0f, 0f, 1f), roughnessFactor = 1f, emissiveFactor = Vector3f(1f),
                    emissiveTexture = srgb),
            )
        } else {
            listOf(
                Material(baseColor = Vector4f(0f, 0f, 0f, 1f), roughnessFactor = 1f),
                Material(baseColor = Vector4f(1f), roughnessFactor = 1f),
                Material(baseColor = Vector4f(grey, grey, grey, 1f), roughnessFactor = 1f),
                Material(baseColor = Vector4f(1f), roughnessFactor = 1f, baseColorTexture = unorm),
                Material(baseColor = Vector4f(1f), roughnessFactor = 1f, baseColorTexture = srgb),
            )
        }
        for ((i, m) in materials.withIndex()) {
            val part = RuntimeMeshPool.shared.upload(QUAD_POS, QUAD_NORMAL, QUAD_UV, QUAD_INDEX, m)
            val go = GameObject("Swatch$i").addComponent(Transform(Vector3f(x(i), ROW.y, ROW.z)))
                .addComponent(RenderComponent(RuntimeMeshPool.shared.model(listOf(part)), castShadow = false,
                    receiveShadow = false))
            scene.addChild(go)
            added += go
        }
        e.look(Vector3f(0f, ROW.y, ROW.z + DISTANCE), Vector3f(0f, ROW.y, ROW.z))
        viewWidth = 2f * DISTANCE * Math.tan(Math.toRadians(e.cameraManager.camera.fov / 2.0)).toFloat() * W / H
    }

    private fun findSun(root: GameObject): DirectionalLightComponent? =
        root.getComponent<DirectionalLightComponent>() ?: root.children.firstNotNullOfOrNull { findSun(it) }

    private fun swatchTexture(e: Engine, format: PixelFormat): Texture {
        val rhi = e.device.createTexture(TextureDesc(TextureType.TEXTURE_2D, format, 4, 4))
        val bytes = ByteBuffer.allocateDirect(4 * 4 * 4)
        repeat(16) { bytes.put(SWATCH.toByte()).put(SWATCH.toByte()).put(SWATCH.toByte()).put(255.toByte()) }
        bytes.flip()
        rhi.upload(0, 0, bytes)
        return Texture(width = 4, height = 4).also { it.rhi = rhi }
    }

    private fun x(i: Int) = (i - 2) * SPACING

    /** Green channel at the centre of quad [i] (frames are bottom-up, the row is at mid-height). */
    private fun level(frame: ByteArray, i: Int): Int {
        // The camera looks down -z with +x to the right: quad i sits left to right in the frame
        val px = (W / 2 + x(i) / viewWidth * W).toInt()
        val o = ((H / 2) * W + px) * 4
        return frame[o + 1].toInt() and 0xFF
    }

    private fun radiance(frame: ByteArray, i: Int) = ToneCurve.ACES_FITTED.unmap(level(frame, i) / 255f)

    private companion object {
        const val W = 640
        const val H = 360
        const val SWATCH = 128
        const val SUN = 0.6f
        const val SPACING = 1.2f
        const val DISTANCE = 6f
        const val EMISSIVE_TOLERANCE = 0.02f
        const val RATIO_TOLERANCE = 0.04f
        const val MIN_WHITE = 0.05f
        val ROW = Vector3f(0f, 300f, 0f)
        val QUADS = listOf("black", "colour", "RGBA8 texture", "SRGBA8 texture")
        val ALBEDO_QUADS = listOf("black", "white", "colour", "RGBA8 texture", "SRGBA8 texture")

        // A 1 m quad facing +z, normal toward the camera
        val QUAD_POS = floatArrayOf(-0.5f, -0.5f, 0f, 0.5f, -0.5f, 0f, 0.5f, 0.5f, 0f, -0.5f, 0.5f, 0f)
        val QUAD_NORMAL = floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f)
        val QUAD_UV = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)
        val QUAD_INDEX = intArrayOf(0, 1, 2, 0, 2, 3)
    }
}
