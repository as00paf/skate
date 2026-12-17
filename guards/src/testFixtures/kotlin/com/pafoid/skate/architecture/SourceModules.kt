package com.pafoid.skate.architecture

import java.io.File

/**
 * The Gradle modules, read from `settings.gradle`, as repo-relative directories: `""` is the root project (the editor),
 * then every `include(':a:b')` as `a/b`, including `:android`, which settings includes only on request. Guards that
 * walk sources take their roots from here, so a new module is scanned without editing every guard.
 */
object SourceModules {
    /** The repository root: tests run with the root as their working directory. */
    val repo: File = File(System.getProperty("user.dir")).absoluteFile

    /** Modules that are not engine or editor code: the tools (CLI, MCP), the Android player app and the guards. */
    private val NOT_PRODUCT = setOf("tools/cli", "tools/mcp", "android", "guards")

    /** Every module directory, the root (`""`) first. */
    val all: List<String> by lazy { listOf("") + included(File(repo, "settings.gradle").readText()) }

    /** The modules whose main sources are the engine and the editor: the root and every `engine-*` module. */
    val product: List<String> by lazy { all.filterNot { it in NOT_PRODUCT } }

    /** The engine modules (`engine-runtime`, `engine-desktop`). */
    val engine: List<String> by lazy { product.filter { it.startsWith("engine-") } }

    /** Every JVM module: all but `:android`. */
    val jvm: List<String> by lazy { all.filterNot { it == "android" } }

    private val INCLUDE = Regex("""include\s*\(?([^)\n]*)""")
    private val PROJECT_PATH = Regex("""['"]:([\w:-]+)['"]""")

    /** The module directories named by the `include` lines of a settings script, in order. */
    fun included(settings: String): List<String> = settings.lines()
        .filterNot { it.trimStart().startsWith("//") }
        .flatMap { line -> INCLUDE.findAll(line).flatMap { PROJECT_PATH.findAll(it.groupValues[1]) } }
        .map { it.groupValues[1].replace(':', '/') }
        .distinct()

    /**
     * The files allowed in any module's `src/main/kotlin/com/pafoid/skate/game` package: empty since skate moved into
     * the engine, and it stays empty. Here, not in root's `EngineGameBoundaryGuardTest` (rule 2), because
     * `ModuleLayoutGuardTest` in `:guards` reads it too.
     */
    val GAME_PACKAGE_ALLOWED: Set<String> = emptySet()

    /** `<module>/<path>`, or [path] alone for the root. */
    fun path(module: String, path: String): String = if (module.isEmpty()) path else "$module/$path"
}
