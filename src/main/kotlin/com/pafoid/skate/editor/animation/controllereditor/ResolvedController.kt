package com.pafoid.skate.editor.animation.controllereditor

import java.io.File

/** A controller found for a path: its text, and the file to save to (null for a read-only engine default). */
data class ResolvedController(val path: String, val file: File?, val text: String)
