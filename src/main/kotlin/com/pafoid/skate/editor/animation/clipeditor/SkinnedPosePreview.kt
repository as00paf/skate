package com.pafoid.skate.editor.animation.clipeditor

import com.pafoid.skate.engine.animation.edit.ClipRig
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.render.preview.PosedModelRenderer
import com.pafoid.skate.engine.render.preview.PreviewCamera
import org.joml.Matrix4f

class SkinnedPosePreview(
    private val renderer: () -> PosedModelRenderer?,
    private val modelFor: () -> `3dModel`?,
) {
    fun draw(rig: ClipRig, locals: Array<Matrix4f>, camera: SkeletonPreview, widthPx: Int, heightPx: Int): Int {
        if (widthPx <= 0 || heightPx <= 0) return 0
        val model = modelFor() ?: return 0
        val skeleton = model.skeleton ?: return 0
        if (skeleton.boneCount != rig.boneCount) return 0
        val r = renderer() ?: return 0
        val view = camera.view()
        val projection = camera.projection(widthPx.toFloat(), heightPx.toFloat())
        return r.render(widthPx, heightPx, model, rig.parents, locals, PreviewCamera(view, projection, camera.eye()))
    }
}
