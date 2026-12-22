package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event
import java.io.File

/** The script editor wrote [text] to [file] (`script.save`); its tabs are marked saved, the VCS status refreshes. */
data class ScriptSaved(val file: File, val text: String) : Event("script.saved")
