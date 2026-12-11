package com.pafoid.skate.editor.animation.controllereditor

import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import java.io.File

class ControllerDocument(val path: String, val file: File?, initial: AnimationControllerAsset) {
    var asset: AnimationControllerAsset = initial; private set
    var saved: AnimationControllerAsset = initial; private set
    var revision = 0L; private set

    val readOnly: Boolean get() = file == null
    val dirty: Boolean get() = asset != saved
    val displayName: String get() = file?.name ?: path.substringAfterLast('/')

    fun replace(next: AnimationControllerAsset) {
        if (next == asset) return
        asset = next
        revision++
    }

    fun markSaved(written: AnimationControllerAsset) { saved = written }
}
