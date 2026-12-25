package com.pafoid.skate.editor.commands.scene

object CopyNames {
    private val numbered = Regex("""(.*\S) \(\d+\)""")

    fun next(name: String, taken: Collection<String>): String {
        val base = numbered.matchEntire(name)?.groupValues?.get(1) ?: name
        return generateSequence(1) { it + 1 }.map { "$base ($it)" }.first { it !in taken }
    }
}
