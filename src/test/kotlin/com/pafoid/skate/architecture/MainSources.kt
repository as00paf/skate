package com.pafoid.skate.architecture

import java.io.File
import java.nio.file.Path

/**
 * The main Kotlin sources of the engine and editor modules ([SourceModules.product]): the editor (`src/main/kotlin`),
 * `engine-runtime` and `engine-desktop`. A package can be split across modules (`engine/core` has `Engine.kt` in the
 * runtime and `Window.kt` in desktop), so a test that reads sources walks every root. Paths named here are relative to
 * `com/pafoid/skate/` (for example `engine/assets` or `engine/physics3d/CookedCollisionMeshReader.kt`).
 */
object MainSources {
    val repo: File = SourceModules.repo

    /** The modules' `src/main` directories that exist, editor first. */
    val mainRoots: List<File> = SourceModules.product
        .map { File(repo, SourceModules.path(it, "src/main")) }.filter { it.isDirectory }

    /** The `src/main/kotlin` directories that exist, editor first. */
    val kotlinRoots: List<File> = mainRoots.map { File(it, "kotlin") }.filter { it.isDirectory }

    private const val PKG = "com/pafoid/skate"

    /** `com/pafoid/skate/<dir>` in every root that has it. */
    fun dirs(dir: String = ""): List<File> = kotlinRoots.map { File(it, "$PKG/$dir".trimEnd('/')) }.filter { it.isDirectory }

    /** Every `.kt` file under `com/pafoid/skate/<dir>` in every root (or the file [dir] names), sorted by [relative] path. */
    fun files(dir: String = ""): List<File> = kotlinRoots.map { File(it, "$PKG/$dir".trimEnd('/')) }.filter { it.exists() }
        .flatMap { if (it.isFile) listOf(it).filter { f -> f.extension == "kt" } else SourceIndex.kotlinFiles(it) }
        .sortedBy { relative(it) }

    /** [files] with their texts, read in parallel through [SourceIndex]. */
    fun texts(dir: String = ""): List<Pair<File, String>> =
        files(dir).also(SourceIndex::preload).map { it to SourceIndex.text(it) }

    /** [files] as paths. */
    fun paths(dir: String = ""): List<Path> = files(dir).map { it.toPath() }

    /** The file at `com/pafoid/skate/<rel>` in the root that has it (the editor root's path when none has it). */
    fun file(rel: String): File =
        kotlinRoots.map { File(it, "$PKG/$rel") }.firstOrNull { it.exists() } ?: File(repo, "src/main/kotlin/$PKG/$rel")

    /** [file] as a path. */
    fun path(rel: String): Path = file(rel).toPath()

    /** [file]'s path relative to `com/pafoid/skate/`, with `/` separators. */
    fun relative(file: File): String {
        val abs = file.absoluteFile.invariantSeparatorsPath
        val root = kotlinRoots.map { "${it.invariantSeparatorsPath}/$PKG/" }.firstOrNull { abs.startsWith(it) }
            ?: error("$file is not under a main source root")
        return abs.removePrefix(root)
    }

    /** [relative] for a path. */
    fun relative(path: Path): String = relative(path.toFile())
}
