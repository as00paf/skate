package com.pafoid.skate.architecture

import java.io.File

object TestSources {
    private val SETS = listOf("test", "testFixtures")

    val kotlinRoots: List<File> = SourceModules.all
        .flatMap { module -> SETS.map { SourceModules.path(module, "src/$it/kotlin") } }
        .map { File(SourceModules.repo, it) }.filter { it.isDirectory }
}
