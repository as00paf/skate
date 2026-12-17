package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** The repo's `assets/` uses the typed project layout: nothing may name the old folders (`assets/obj`, ...). */
class RepoAssetsLayoutGuardTest {
    private val oldFolder = Regex("""assets[/\\]+(obj|characters|textures|sounds|fonts|strings[/\\]+game)\b""")

    @Test
    fun NoSourceNamesAnOldAssetsFolder() {
        val roots = SourceModules.product
            .flatMap { m -> listOf("src/main", "src/test").map { SourceModules.path(m, it) } } + "tools"
        val extensions = setOf("kt", "kts", "sh", "py", "json", "properties")
        val hits = roots.map(::File).filter { it.isDirectory }.flatMap { root ->
            SourceIndex.files(root, setOf("build", ".gradle"))
                .filter { it.extension in extensions && it.name != "RepoAssetsLayoutGuardTest.kt" }
                .flatMap { file ->
                    val rel = file.relativeTo(SourceModules.repo).invariantSeparatorsPath
                    SourceIndex.lines(file).withIndex()
                        .filter { oldFolder.containsMatchIn(it.value) }.map { "$rel:${it.index + 1}" }
                }
                .toList()
        }
        assertEquals(emptyList<String>(), hits)
    }

    @Test
    fun RepoAssetsUseTheTypedFolders() {
        for (dir in listOf("Models", "Animations", "Textures", "Sounds", "Fonts", "Data")) {
            assertTrue(File("assets", dir).isDirectory, "assets/$dir")
        }
        val old = listOf("obj", "characters").filter { File("assets", it).exists() }
        assertEquals(emptyList<String>(), old)
    }
}
