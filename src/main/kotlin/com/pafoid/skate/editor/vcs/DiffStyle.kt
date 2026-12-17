package com.pafoid.skate.editor.vcs

import com.pafoid.skate.editor.imgui.data.Theme
import org.joml.Vector4f
import java.util.Locale

object DiffStyle {
    enum class Role { HUNK, ADDED, REMOVED, PLAIN }

    data class Style(val prefix: String, val role: Role)

    fun of(kind: DiffLine.Kind): Style = when (kind) {
        DiffLine.Kind.HUNK -> Style("", Role.HUNK)
        DiffLine.Kind.ADDED -> Style("+ ", Role.ADDED)
        DiffLine.Kind.REMOVED -> Style("- ", Role.REMOVED)
        DiffLine.Kind.CONTEXT -> Style("  ", Role.PLAIN)
    }

    fun color(role: Role, theme: Theme): Vector4f? = when (role) {
        Role.HUNK -> theme.accent
        Role.ADDED -> theme.success
        Role.REMOVED -> theme.danger
        Role.PLAIN -> null
    }

    fun size(bytes: Long?): String = when {
        bytes == null -> "-"
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> "%.1f MB".format(Locale.ROOT, bytes / (1024.0 * 1024.0))
    }
}
