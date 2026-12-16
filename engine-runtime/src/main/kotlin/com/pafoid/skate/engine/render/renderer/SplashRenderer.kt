package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.state.PipelineCache
import com.pafoid.skate.engine.render.state.PipelineStates
import com.pafoid.skate.engine.utils.ShaderConst
import org.joml.Vector2f

/**
 * The project's splash image over the first frames of an exported game. [show] starts it; the
 * renderer then draws it over every frame, opaque and letterboxed on black, until it fades out at the end of its time
 * and the game shows. The clock starts at the first drawn frame, so a slow first frame does not eat the splash.
 *
 * @param bindTarget binds the presented target (the scene frame buffer), as the UI pass does.
 */
class SplashRenderer(
    private val vaoLoader: VAOLoader,
    private val shader: () -> Shader,
    private val loadTexture: (String) -> Texture,
    private val bindTarget: () -> Unit = {},
    private val endTarget: () -> Unit = {},
    private val targetSize: () -> Pair<Int, Int> = { 0 to 0 },
    private val clock: () -> Double = { System.nanoTime() / NANOS_PER_SECOND },
) {

    private var quad: MeshPart? = null
    private val pipelines = PipelineCache(PipelineStates.SPLASH)
    private val imageScale = Vector2f(1f, 1f)

    private var texture: Texture? = null
    private var timeline: SplashTimeline? = null
    private var startedAt = Double.NaN

    val isShowing: Boolean get() = texture != null

    fun initialize() {
        if (quad != null) return

        quad = vaoLoader.loadToVAO(
            positions = floatArrayOf(
                -1f, -1f, 0f,
                1f, -1f, 0f,
                1f,  1f, 0f,
                -1f,  1f, 0f
            ),
            textureCoords = floatArrayOf(
                0f, 0f,
                1f, 0f,
                1f, 1f,
                0f, 1f
            ),
            normals = floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f),
            indices = intArrayOf(0, 1, 2, 2, 3, 0)
        )
    }

    /**
     * Shows the image at [path] (a pack path or an `engine:` reference) for [seconds], as [Project.normalizedSplashSeconds]
     * clamps them. A blank path or no time shows nothing: the exporter packs a blank path for "no splash".
     * @return whether a splash is showing.
     */
    fun show(path: String, seconds: Float): Boolean {
        val time = Project.normalizedSplashSeconds(seconds)
        if (path.isBlank() || time <= 0f) return false
        texture = loadTexture(path)
        timeline = SplashTimeline(time)
        startedAt = Double.NaN
        return true
    }

    fun hide() {
        texture = null
        timeline = null
        startedAt = Double.NaN
    }

    /** Draws this frame's splash over the presented target; ends it once its time is over. */
    fun drawFrame() {
        val image = texture ?: return
        val time = timeline ?: return
        val now = clock()
        if (startedAt.isNaN()) startedAt = now
        val elapsed = (now - startedAt).toFloat()
        if (time.isOver(elapsed)) {
            hide()
            return
        }
        val (width, height) = targetSize()
        SplashTimeline.fit(image.width, image.height, width, height, imageScale)
        bindTarget()
        try {
            render(shader(), image, time.progress(elapsed), time.alpha(elapsed))
        } finally {
            endTarget()
        }
    }

    /** [progress] and [alpha] are 0..1. */
    fun render(shader: Shader, texture: Texture, progress: Float, alpha: Float) {
        val q = quad ?: return
        val input = q.input ?: return
        val rhi = texture.rhi ?: return

        shader.start()
        shader.uploadFloat(ShaderConst.Uniforms.PROGRESS, progress)
        shader.uploadFloat(ShaderConst.Uniforms.ALPHA, alpha)
        shader.uploadVec2f(ShaderConst.Uniforms.IMAGE_SCALE, imageScale)
        shader.uploadBoolean(ShaderConst.Uniforms.IMAGE_SRGB, rhi.desc.format.isSrgb)

        val cmd = RhiContext.require().commandList()
        cmd.setTexture(0, rhi)
        shader.uploadInt(ShaderConst.Uniforms.TEXTURE, 0)

        cmd.setPipeline(pipelines.get(shader, input.layout) ?: return)
        cmd.setVertexInput(input)
        cmd.drawIndexed(q.vertexCount)
        shader.stop()
    }

    fun destroy() {
        hide()
        quad?.let {
            vaoLoader.deleteVAO(it.vaoId)
        }
        quad = null
        pipelines.close()
    }

    private companion object {
        const val NANOS_PER_SECOND = 1e9
    }
}

/** Opaque for [seconds], fading out over the last [fadeSeconds]; the bar fills over the whole time. */
class SplashTimeline(val seconds: Float) {
    val fadeSeconds: Float = minOf(FADE_SECONDS, seconds / 2f)

    fun isOver(elapsed: Float): Boolean = elapsed >= seconds

    fun alpha(elapsed: Float): Float = if (fadeSeconds <= 0f) 1f else ((seconds - elapsed) / fadeSeconds).coerceIn(0f, 1f)

    fun progress(elapsed: Float): Float = if (seconds <= 0f) 1f else (elapsed / seconds).coerceIn(0f, 1f)

    companion object {
        const val FADE_SECONDS = 0.5f

        /**
         * The part of a [targetWidth] x [targetHeight] target the image covers when it fits whole with its aspect
         * kept (the rest is black), written to [out] as fractions of the target. Unknown sizes fill the target.
         */
        fun fit(imageWidth: Int, imageHeight: Int, targetWidth: Int, targetHeight: Int, out: Vector2f): Vector2f {
            if (imageWidth <= 0 || imageHeight <= 0 || targetWidth <= 0 || targetHeight <= 0) return out.set(1f, 1f)
            val image = imageWidth.toFloat() / imageHeight
            val target = targetWidth.toFloat() / targetHeight
            return if (image >= target) out.set(1f, target / image) else out.set(image / target, 1f)
        }
    }
}
