package com.pafoid.skate.architecture

import java.io.File
import java.nio.file.Path

object MainSources {
    val repo: File = SourceModules.repo

    val mainRoots: List<File> = SourceModules.product
        .map { File(repo, SourceModules.path(it, "src/main")) }.filter { it.isDirectory }

    val kotlinRoots: List<File> = mainRoots.map { File(it, "kotlin") }.filter { it.isDirectory }

    private const val PKG = "com/pafoid/skate"

    fun dirs(dir: String = ""): List<File> =
        kotlinRoots.map { File(it, "$PKG/$dir".trimEnd('/')) }.filter { it.isDirectory }

    fun files(dir: String = ""): List<File> = kotlinRoots.map { File(it, "$PKG/$dir".trimEnd('/')) }.filter { it.exists() }
        .flatMap { if (it.isFile) listOf(it).filter { f -> f.extension == "kt" } else SourceIndex.kotlinFiles(it) }
        .sortedBy { relative(it) }

    fun texts(dir: String = ""): List<Pair<File, String>> =
        files(dir).also(SourceIndex::preload).map { it to SourceIndex.text(it) }

    fun paths(dir: String = ""): List<Path> = files(dir).map { it.toPath() }

    fun file(rel: String): File =
        kotlinRoots.map { File(it, "$PKG/$rel") }.firstOrNull { it.exists() } ?: File(repo, "src/main/kotlin/$PKG/$rel")

    fun path(rel: String): Path = file(rel).toPath()

    fun relative(file: File): String {
        val abs = file.absoluteFile.invariantSeparatorsPath
        val root = kotlinRoots.map { "${it.invariantSeparatorsPath}/$PKG/" }.firstOrNull { abs.startsWith(it) }
            ?: error("$file is not under a main source root")
        return abs.removePrefix(root)
    }

    fun relative(path: Path): String = relative(path.toFile())
}
