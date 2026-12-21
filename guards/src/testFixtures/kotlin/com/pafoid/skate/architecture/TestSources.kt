package com.pafoid.skate.architecture

import java.io.File

object TestSources {
    private const val PKG = "com/pafoid/skate"

    private val SETS = listOf("test", "testFixtures")

    val kotlinRoots: List<File> = SourceModules.all
        .flatMap { module -> SETS.map { SourceModules.path(module, "src/$it/kotlin") } }
        .map { File(SourceModules.repo, it) }.filter { it.isDirectory }

    fun dirs(dir: String = ""): List<File> =
        kotlinRoots.map { File(it, "$PKG/$dir".trimEnd('/')) }.filter { it.isDirectory }

    fun files(dir: String = ""): List<File> =
        dirs(dir).flatMap { SourceIndex.kotlinFiles(it) }
}
