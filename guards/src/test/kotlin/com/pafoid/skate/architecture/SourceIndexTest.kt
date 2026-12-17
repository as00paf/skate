package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class SourceIndexTest {

    private fun write(root: File, rel: String, text: String = rel): File =
        File(root, rel).apply { parentFile.mkdirs(); writeText(text) }

    private fun names(root: File, files: List<File>) =
        files.map { it.relativeTo(root.absoluteFile).invariantSeparatorsPath }

    @Test
    fun SplitLines_MatchesFileReadLines(@TempDir dir: File) {
        val samples = listOf("", "a", "a\n", "a\n\n", "a\r\nb\r\n", "a\rb", "\n", "x\ny")
        samples.forEachIndexed { i, text ->
            val file = File(dir, "s$i.txt").apply { writeText(text) }
            assertEquals(file.readLines(), SourceIndex.splitLines(text), "sample $i")
        }
    }

    @Test
    fun Text_IsReadOncePerJvm(@TempDir dir: File) {
        val file = write(dir, "A.kt", "first")
        assertEquals("first", SourceIndex.text(file))
        file.writeText("second")
        assertEquals("first", SourceIndex.text(File(dir, "./A.kt")), "read once, whatever the path's spelling")
    }

    @Test
    fun Code_BlanksCommentsAndStrings(@TempDir dir: File) {
        val file = write(dir, "B.kt", "val a = \"com.x\" // com.y\nval b = com.z")
        val code = SourceIndex.code(file)
        assertTrue("com.z" in code && "com.x" !in code && "com.y" !in code, code)
    }

    @Test
    fun Files_ListsEveryFileSorted_AndSubdirectoriesFromTheParentListing(@TempDir dir: File) {
        listOf("b/B.kt", "a/A.kt", "a/deep/C.kt", "a/notes.md").forEach { write(dir, it) }
        assertEquals(listOf("a/A.kt", "a/deep/C.kt", "a/notes.md", "b/B.kt"), names(dir, SourceIndex.files(dir)))

        write(dir, "a/Later.kt")
        assertEquals(listOf("a/A.kt", "a/deep/C.kt"), names(dir, SourceIndex.kotlinFiles(File(dir, "a"))),
            "a subdirectory is served from the listing already made, so a file added after it is not seen")
    }

    @Test
    fun Files_SkipsNamedDirectories_ButNotTheRootItself(@TempDir dir: File) {
        listOf("build/Gen.kt", "src/build/Gen.kt", "src/A.kt", "src/.gradle/x.kt").forEach { write(dir, it) }
        val skip = setOf("build", ".gradle")
        assertEquals(listOf("src/A.kt"), names(dir, SourceIndex.files(dir, skip)))
        assertEquals(listOf("build/Gen.kt"), names(dir, SourceIndex.files(File(dir, "build"), skip)),
            "a directory named by skip is still walked when it is the one asked for")
        assertEquals(listOf("src/.gradle/x.kt", "src/A.kt", "src/build/Gen.kt"),
            names(dir, SourceIndex.files(File(dir, "src"))), "a listing made with another skip set is not reused")
    }

    @Test
    fun Files_MissingDirectoryIsEmpty(@TempDir dir: File) {
        assertEquals(emptyList<File>(), SourceIndex.files(File(dir, "absent")))
    }

    @Test
    fun MainSources_AreServedThroughTheIndex() {
        val engine = MainSources.files("engine/core")
        assertTrue(engine.any { it.name == "Engine.kt" } && engine.all { it.extension == "kt" }, "engine/core: $engine")
        assertEquals(engine.map { SourceIndex.text(it) }, MainSources.texts("engine/core").map { it.second })
    }
}
