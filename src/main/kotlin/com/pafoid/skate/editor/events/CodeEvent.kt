package com.pafoid.skate.editor.events

import com.pafoid.skate.editor.scripting.code.CodeFileKind
import com.pafoid.skate.editor.scripting.code.CodeState
import com.pafoid.skate.engine.events.Event
import java.io.File

/** The project's game code (`Code/`): its compile state and *New > Code file*. */
sealed class CodeEvent(eventName: String) : Event(eventName) {
    /** Published on the main thread whenever the compile state or the error list changes. */
    data class StateChanged(val state: CodeState) : CodeEvent("code.state_changed")

    /** Creates a [kind] file named [input] in [directory] (inside `Code/`) from its template and opens it. */
    data class NewFile(val directory: File, val kind: CodeFileKind, val input: String) : CodeEvent("code.new_file")

    /** Shows the console's Code tab (the status bar's error count was clicked). */
    data object ShowErrors : CodeEvent("code.show_errors")

    /** Recompiles `Code/` now (the watcher does it on every save). */
    data object Rebuild : CodeEvent("code.rebuild")
}
