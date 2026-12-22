package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event
import java.io.File

data class ScriptSaved(val file: File, val text: String) : Event("script.saved")
