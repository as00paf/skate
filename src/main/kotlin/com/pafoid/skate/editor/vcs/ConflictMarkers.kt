package com.pafoid.skate.editor.vcs

/** A scene or prefab with Git conflict markers is not JSON. */
object ConflictMarkers {
    private val marker = Regex("""^(<{7}|>{7})( |$)""", RegexOption.MULTILINE)

    fun hasMarkers(text: String): Boolean = marker.containsMatchIn(text)

    fun requireClean(fileName: String, text: String): String {
        if (hasMarkers(text)) throw ConflictMarkersException(fileName)
        return text
    }
}

class ConflictMarkersException(val fileName: String) :
    IllegalStateException("$fileName has unresolved Git conflict markers; resolve it in Version Control (Keep mine or Take theirs) first")
