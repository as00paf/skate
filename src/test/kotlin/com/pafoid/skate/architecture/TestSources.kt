package com.pafoid.skate.architecture

import java.io.File

/**
 * The test Kotlin sources of every module ([SourceModules.all]): each module's `src/test/kotlin`, and its test
 * fixtures (`src/testFixtures/kotlin`) once it has them. Tests move from the root project into the module of the code
 * they test, so a guard that reads test sources walks every root, not only the root project's `src/test`. Paths named
 * here are relative to `com/pafoid/skate/`, as in [MainSources].
 */
object TestSources {
    private const val PKG = "com/pafoid/skate"

    /** The test source sets a guard reads. */
    private val SETS = listOf("test", "testFixtures")

    /** The `src/<set>/kotlin` directories that exist, root project first. */
    val kotlinRoots: List<File> = SourceModules.all
        .flatMap { module -> SETS.map { SourceModules.path(module, "src/$it/kotlin") } }
        .map { File(SourceModules.repo, it) }.filter { it.isDirectory }

    /** `com/pafoid/skate/<dir>` in every test root that has it. */
    fun dirs(dir: String = ""): List<File> =
        kotlinRoots.map { File(it, "$PKG/$dir".trimEnd('/')) }.filter { it.isDirectory }

    /** Every `.kt` file under `com/pafoid/skate/<dir>` in every test root. */
    fun files(dir: String = ""): List<File> =
        dirs(dir).flatMap { root -> root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
}
