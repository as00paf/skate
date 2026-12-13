package com.pafoid.skate.editor.animation.clipeditor

import com.pafoid.skate.engine.animation.edit.SkClip
import java.io.File

class ClipDocument(val file: File, initial: SkClip) {
    var clip: SkClip = initial; private set
    var saved: SkClip = initial; private set
    var revision = 0L; private set

    val dirty: Boolean get() = clip != saved

    fun replace(next: SkClip) {
        if (next == clip) return
        clip = next
        revision++
    }

    fun markSaved(written: SkClip) { saved = written }
}
