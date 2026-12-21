package com.pafoid.skate.architecture

import java.io.File

object SourceModules {
    val repo: File = File(System.getProperty("user.dir")).absoluteFile

    private val NOT_PRODUCT = setOf("tools/cli", "tools/mcp", "android", "guards")

    val all: List<String> by lazy { listOf("") + included(File(repo, "settings.gradle").readText()) }

    val product: List<String> by lazy { all.filterNot { it in NOT_PRODUCT } }

    val engine: List<String> by lazy { product.filter { it.startsWith("engine-") } }

    val jvm: List<String> by lazy { all.filterNot { it == "android" } }

    private val INCLUDE = Regex("""include\s*\(?([^)\n]*)""")
    private val PROJECT_PATH = Regex("""['"]:([\w:-]+)['"]""")

    fun included(settings: String): List<String> = settings.lines()
        .filterNot { it.trimStart().startsWith("//") }
        .flatMap { line -> INCLUDE.findAll(line).flatMap { PROJECT_PATH.findAll(it.groupValues[1]) } }
        .map { it.groupValues[1].replace(':', '/') }
        .distinct()

    val GAME_PACKAGE_ALLOWED: Set<String> = emptySet()

    fun path(module: String, path: String): String = if (module.isEmpty()) path else "$module/$path"
}
