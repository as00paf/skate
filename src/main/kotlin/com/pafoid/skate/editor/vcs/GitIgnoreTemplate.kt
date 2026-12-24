package com.pafoid.skate.editor.vcs

object GitIgnoreTemplate {
    const val BEGIN = "# --- Skate (managed by the editor; edit outside this block) ---"
    const val END = "# --- end Skate ---"

    val ignoredFolders = listOf("Builds", "builds", ".skate", "Library")

    val gitignoreBlock: String = listOf(
        BEGIN,
        "# Export output",
        "Builds/",
        "builds/",
        "# Per-user editor state for this project",
        ".skate/",
        "# Rebuildable caches",
        "Library/",
        "# Temporary and crash files",
        "*.tmp",
        "*.bak",
        "# OS files",
        "Thumbs.db",
        "desktop.ini",
        ".DS_Store",
        END,
    ).joinToString("\n", postfix = "\n")

    val binaryTypes =
        listOf("png", "jpg", "jpeg", "tga", "hdr", "wav", "ogg", "mp3", "fbx", "glb", "gltf", "obj", "blend")

    val gitattributes: String get() = gitattributes(GitLineEndings.AUTO)

    fun gitattributes(lineEndings: GitLineEndings): String = buildString {
        append(BEGIN).append('\n')
        append(if (lineEndings == GitLineEndings.LF) "* text=auto eol=lf\n" else "* text=auto\n")
        listOf("scene", "prefab", "meta", "skateproject").forEach { append("*.").append(it).append(" text eol=lf\n") }
        binaryTypes.forEach { append("*.").append(it).append(" binary\n") }
        append(END).append('\n')
    }

    fun mergeInto(existing: String?, block: String = gitignoreBlock): String {
        if (existing.isNullOrEmpty()) return block
        if (existing.lines().any { it.trim() == BEGIN }) return existing
        val separator = if (existing.endsWith("\n")) "\n" else "\n\n"
        return existing + separator + block
    }
}
