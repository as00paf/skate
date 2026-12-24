package com.pafoid.skate.engine.render.marks

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.VulkanDevice
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector4f
import org.lwjgl.glfw.GLFW.GLFW_CLIENT_API
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR
import org.lwjgl.glfw.GLFW.GLFW_FALSE
import org.lwjgl.glfw.GLFW.GLFW_NO_API
import org.lwjgl.glfw.GLFW.GLFW_VISIBLE
import org.lwjgl.glfw.GLFW.glfwCreateWindow
import org.lwjgl.glfw.GLFW.glfwDefaultWindowHints
import org.lwjgl.glfw.GLFW.glfwDestroyWindow
import org.lwjgl.glfw.GLFW.glfwMakeContextCurrent
import org.lwjgl.glfw.GLFW.glfwWindowHint
import java.awt.image.BufferedImage
import java.io.File
import java.nio.ByteBuffer
import javax.imageio.ImageIO

internal class MarksGpuStage(private val out: File) {
    class View(val name: String, val passes: (String) -> Boolean, val setup: Engine.() -> Unit)

    val points = HashMap<String, Pair<Int, Int>>()

    fun render(views: List<View>, vulkan: Boolean): Map<String, ByteArray> {
        glfwDefaultWindowHints()
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        if (vulkan) {
            glfwWindowHint(GLFW_CLIENT_API, GLFW_NO_API)
        } else {
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3)
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
        }
        val window = glfwCreateWindow(64, 64, "marks", 0, 0)
        check(window != 0L) { "no window" }
        if (!vulkan) glfwMakeContextCurrent(window)
        val device = if (vulkan) VulkanDevice.create() else OpenGlDevice.create()
        val engine = Engine()
        try {
            engine.start(window, device)
            engine.resizeFrameBuffer(WIDTH, HEIGHT)
            return views.associate { it.name to engine.frame(device, it) }
        } finally {
            runCatching { engine.destroy() }
            runCatching { device.close() }
            glfwDestroyWindow(window)
        }
    }

    private fun Engine.frame(device: RhiDevice, view: View): ByteArray {
        renderer.renderGraph.getAllPasses().forEach { it.isEnabled = view.passes(it.name) }
        view.setup(this)
        repeat(3) { update(0f) }
        val pixels = ByteBuffer.allocateDirect(WIDTH * HEIGHT * 4)
        val target = renderer.frameBuffer.target
        device.readPixels(target, 0, IntRect(0, 0, WIDTH, HEIGHT), PixelFormat.RGBA8, pixels)
        return ByteArray(pixels.capacity()).also { pixels.get(it) }
    }

    fun point(engine: Engine, name: String, world: Vector3f) {
        engine.update(0f)
        val camera = engine.cameraManager.camera
        val ndc = Matrix4f(camera.projection).mul(camera.view).transformProject(Vector3f(world))
        points[name] = ((ndc.x + 1f) / 2f * WIDTH).toInt() to ((ndc.y + 1f) / 2f * HEIGHT).toInt()
    }

    fun save(backend: String, frames: Map<String, ByteArray>) {
        out.mkdirs()
        for ((name, rgba) in frames) {
            val image = BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB)
            for (y in 0 until HEIGHT) for (x in 0 until WIDTH) {
                val (r, g, b) = List(3) { rgba.channel(x, HEIGHT - 1 - y, it) }
                image.setRGB(x, y, (r shl 16) or (g shl 8) or b)
            }
            ImageIO.write(image, "png", File(out, "$backend-$name.png"))
        }
    }
}

internal fun Engine.scene(): Scene = checkNotNull(sceneManager.currentScene)

internal fun Engine.stage(
    eye: Vector3f, target: Vector3f, sun: DirectionalLightComponent = DirectionalLightComponent(),
) {
    val scene = Scene("Marks")
    scene.addComponent(EnvironmentComponent(renderFog = false))
    scene.addChild(SceneSun.create(sun))
    val camera = Transform().apply { translation.set(eye) }
    scene.addChild(GameObject("camera").addComponent(camera).addComponent(CameraComponent(isDefault = true)))
    sceneManager.openScene(scene, forceSingle = true)
    camera.lookAt(target)
}

internal fun Engine.box(at: Vector3f, size: Vector3f, color: Vector4f = GREY, tiltDegrees: Float = 0f) =
    box(at, size, Material(baseColor = color, roughnessFactor = 0.9f), tiltDegrees)

internal fun Engine.box(at: Vector3f, size: Vector3f, material: Material, tiltDegrees: Float = 0f) {
    val transform = Transform().apply {
        translation.set(at)
        scale.set(size).div(CUBE_SIZE)
        rotation.x = tiltDegrees
    }
    val cube = assetsManager.loadModel(EngineDefaults.Models.CUBE)
    scene().addChild(GameObject("box").addComponent(transform).also {
        it.attachComponent(RenderComponent(cube, material))
    })
}

internal fun ByteArray.channel(x: Int, y: Int, channel: Int): Int = this[(y * WIDTH + x) * 4 + channel].toInt() and 255

internal fun ByteArray.green(x: Int, y: Int): Int = channel(x, y, 1)

internal const val WIDTH = 1280
internal const val HEIGHT = 720
internal val UP = Vector3f(0f, 1f, 0f)
internal val OVERLAYS = setOf("DebugPass", "SelectionOutlinePass", "UiPass")
private val GREY = Vector4f(0.6f, 0.6f, 0.6f, 1f)
private const val CUBE_SIZE = 2f
