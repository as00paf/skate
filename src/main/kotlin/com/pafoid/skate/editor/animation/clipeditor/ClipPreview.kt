package com.pafoid.skate.editor.animation.clipeditor

import com.pafoid.skate.editor.animation.mocap.TargetRig
import com.pafoid.skate.engine.animation.edit.ClipEvaluator
import com.pafoid.skate.engine.animation.edit.ClipRig
import com.pafoid.skate.engine.animation.edit.SkWarpWindow
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix4f
import org.joml.Vector3f

internal class ClipPreview(private val rigFor: (TargetRig) -> Skeleton?) {
    var target = TargetRig.SKATER
        set(value) {
            if (field != value) {
                field = value
                rigCache = null
            }
        }

    private var rigCache: Pair<Skeleton, ClipRig>? = null
    private var evaluatorCache: Triple<ClipDocument, Long, ClipEvaluator>? = null
    private var pathCache: Pair<List<Any?>, RootPathPreview?>? = null

    fun skeleton(): Skeleton? = runCatching { rigFor(target) }.getOrNull()

    fun rig(): ClipRig? {
        val skeleton = skeleton() ?: return null
        return rigCache?.takeIf { it.first === skeleton }?.second ?: ClipRig(skeleton).also {
            rigCache = skeleton to it
            evaluatorCache = null
        }
    }

    fun pose(doc: ClipDocument, time: Float): Pair<ClipRig, Array<Matrix4f>>? {
        val rig = rig() ?: return null
        val cached = evaluatorCache?.takeIf { it.first === doc && it.second == doc.revision }?.third
        val evaluator = cached ?: ClipEvaluator(doc.clip, rig).also { evaluatorCache = Triple(doc, doc.revision, it) }
        return rig to evaluator.locals(time)
    }

    fun warpPath(doc: ClipDocument, window: SkWarpWindow, offset: Vector3f, turn: Float): RootPathPreview? {
        val skeleton = skeleton() ?: return null
        val key = listOf(doc, doc.revision, skeleton, window, Vector3f(offset), turn)
        val entry = pathCache?.takeIf { it.first == key }
            ?: (key to WarpPreviewPath.compute(doc.clip, skeleton, window, offset, turn)).also { pathCache = it }
        return entry.second
    }
}
