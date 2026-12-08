package com.pafoid.skate.editor.animation.clipeditor

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.RootMotion
import com.pafoid.skate.engine.animation.RootTrack
import com.pafoid.skate.engine.animation.WarpPoint
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.edit.SkWarpWindow
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix4f
import org.joml.Vector3f
import kotlin.math.cos
import kotlin.math.sin

/**
 * The root path the Animation editor draws while a warp window is selected (ANI-47): where the root goes over the clip
 * in model space ([authored]), the window's [target] (its authored landing point moved by the preview offset), and
 * the path [warped] onto it. [moves] is false when the clip does not move its root (nothing to warp).
 */
data class RootPathPreview(
    val authored: List<WarpPoint>,
    val warped: List<WarpPoint>,
    val target: WarpPoint?,
    val moves: Boolean,
)

object WarpPreviewPath {
    /** Samples per second of clip. */
    private const val RATE = 30f

    /**
     * [clip]'s root path on [skeleton], with [window] warped to its authored end moved by [offset] (metres: x to the
     * side, y up, z forward, in the direction the root faces there) and turned by [turnDegrees]. Null without a root bone.
     */
    fun compute(clip: SkClip, skeleton: Skeleton, window: SkWarpWindow?, offset: Vector3f, turnDegrees: Float): RootPathPreview? {
        val root = RootBone.resolve(skeleton) ?: return null
        val animation = SkAnimFormat.toAnimation(clip, clip.name)
        val track = RootTrack.of(animation, root.name)
        val count = (clip.duration * RATE).toInt().coerceAtLeast(1)
        val local = Matrix4f()
        val authored = (0..count).map { i ->
            val t = clip.duration * i / count
            val pos = Vector3f()
            val yaw = if (track != null) RootMotion.heading(root, track.local(root, t, local), pos)
            else { root.parentModel.mul(root.bindLocal, local).getTranslation(pos); 0f }
            WarpPoint(t, pos, yaw)
        }
        val moves = authored.any { it.position.distance(authored.first().position) > 1e-3f }
        if (window == null) return RootPathPreview(authored, authored, null, moves)
        val end = MotionWarp.sample(authored, window.end)
        val c = cos(end.yaw)
        val s = sin(end.yaw)
        val shifted = Vector3f(offset.x * c + offset.z * s, offset.y, -offset.x * s + offset.z * c).add(end.position)
        val target = WarpPoint(window.end, shifted, end.yaw + Math.toRadians(turnDegrees.toDouble()).toFloat())
        val warped = MotionWarp.solve(authored, listOf(window.toRuntime()), mapOf(window.name to target))
        return RootPathPreview(authored, warped, target, moves)
    }
}
