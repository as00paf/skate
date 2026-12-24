package com.pafoid.skate.engine.render.graph

/**
 * Read-only description of the render graph for tools. Pure data: readers never touch passes, GL or the RHI. A new
 * instance with a higher [version] is built whenever the pass list or any pass/stage enabled flag changes.
 *
 * @param passes In execution order, compiled from the declared reads and writes.
 * @param problems Validation messages (a read without a writer, a cycle); empty when the graph is valid.
 */
data class RenderGraphInfo(
    val version: Int,
    val passes: List<PassInfo>,
    val problems: List<String> = emptyList(),
)

/**
 * @param writes May be empty (e.g. no shadow maps on the device).
 * @param onDemand True when the pass renders only when requested (picking), so most frames have no timing.
 * @param skipped Enabled, but the graph skips it: no running pass and no graph output needs what it writes.
 */
data class PassInfo(
    val id: String,
    val labelKey: String,
    val descriptionKey: String,
    val reads: List<String>,
    val writes: List<String>,
    val required: Boolean,
    val enabled: Boolean,
    val onDemand: Boolean,
    val stages: List<StageInfo>,
    val skipped: Boolean = false,
)

/**
 * @param active False when the stage cannot run at all in this renderer (e.g. post-processing without the scene
 * framebuffer in an exported game), whatever [enabled] says.
 */
data class StageInfo(
    val id: String,
    val labelKey: String,
    val enabled: Boolean,
    val canToggle: Boolean,
    val active: Boolean,
)

/**
 * Filled in place by [RenderGraph.readTimings]. Index *i* is pass *i* of the info with the same [version]. Nanoseconds,
 * -1 unknown; GPU times arrive a few frames late.
 */
class PassTimings(capacity: Int = 0) {
    var version: Int = -1
    var size: Int = 0
        private set
    var cpuNs = LongArray(capacity)
        private set
    var gpuNs = LongArray(capacity)
        private set

    /** Draw calls the pass issued in the last frame. */
    var draws = IntArray(capacity)
        private set

    /**
     * GPU, else CPU. For on-demand passes, the CPU time of the last frame they rendered: their GPU results arrive
     * frames late and mostly time idle frames.
     */
    var lastMeasuredNs = LongArray(capacity)
        private set

    /** There is no whole-frame timer; -1 if none. */
    var frameGpuNs: Long = -1

    var frameCpuNs: Long = 0
    var gpuTimersAvailable: Boolean = false

    internal fun resize(count: Int) {
        if (count > cpuNs.size) {
            cpuNs = LongArray(count)
            gpuNs = LongArray(count)
            draws = IntArray(count)
            lastMeasuredNs = LongArray(count).also { it.fill(-1) }
        }
        if (count != size) lastMeasuredNs.fill(-1)
        size = count
    }
}

/** Translation keys are `lbl.render_resource.<snake_case id>`. */
object RenderResourceIds {
    const val SHADOW_MAP = "ShadowMap"
    const val LOCAL_SHADOW_MAP = "LocalShadowMap"
    const val PICKING_IDS = "PickingIds"

    /** The presented image in the editor. Post-processing ping-pong targets are internal. */
    const val SCENE_COLOR = "SceneColor"
    const val SCENE_DEPTH = "SceneDepth"

    /** The water pass's copy of the scene colour and depth, sampled for refraction and reflections. */
    const val SCENE_COLOR_COPY = "SceneColorCopy"
    const val SCENE_DEPTH_COPY = "SceneDepthCopy"

    /** The volumetric clouds' low-resolution scattering and transmittance, composited over the sky. */
    const val CLOUD_LAYER = "CloudLayer"

    /** The sunlight that passes the cloud layer, around the camera. */
    const val CLOUD_SHADOW_MAP = "CloudShadowMap"

    /** Read outside the graph: the presented image and the editor's picking ids. */
    val GRAPH_OUTPUTS: Set<String> = setOf(SCENE_COLOR, PICKING_IDS)

    val ALL = listOf(
        SHADOW_MAP, LOCAL_SHADOW_MAP, PICKING_IDS, SCENE_COLOR, SCENE_DEPTH, SCENE_COLOR_COPY, SCENE_DEPTH_COPY,
        CLOUD_LAYER, CLOUD_SHADOW_MAP,
    )

    fun labelKey(id: String): String = "lbl.render_resource.${RenderLabelKeys.snake(id)}"
}

object RenderLabelKeys {
    /** "GeometryPass" -> "lbl.render_pass.geometry". */
    fun passLabelKey(passId: String): String = "lbl.render_pass.${snake(passId.removeSuffix("Pass"))}"

    fun passDescriptionKey(passId: String): String = passLabelKey(passId) + ".desc"

    fun snake(id: String): String = id.replace(Regex("(?<=[a-z0-9])(?=[A-Z])"), "_").lowercase()
}
