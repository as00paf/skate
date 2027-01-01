package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.assets.pack.PackedStrings
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.project.ProjectRuntime
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.engine.utils.Atlas
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer

class ProjectStringsTest {
    @TempDir
    lateinit var dir: File

    private fun project(name: String, vararg tables: Pair<String, String>): File {
        val projectDir = File(dir, name)
        val assets = ProjectLayout.assetsDir(projectDir).also { it.mkdirs() }
        tables.forEach { (file, text) -> File(assets, file).writeText(text, Charsets.UTF_8) }
        return projectDir
    }

    /** Game strings with one engine table already loaded, as the editor has them before a project opens. */
    private fun gameStrings(): StringManager =
        StringManager(mockk(relaxed = true), logSource = "game").also { it.addStrings(engineTables().path) }

    private fun engineTables(): File {
        val engineDir = File(dir, "engine").also { it.mkdirs() }
        File(engineDir, "hud.properties").writeText("pause.title=Paused\nshared=engine\n")
        File(engineDir, "hud_fr.properties").writeText("pause.title=Pause\n")
        return engineDir
    }

    @Test
    fun Load_LayersTheProjectTableOverTheEngineTables() {
        val strings = gameStrings()
        val projectDir = project("Marble", "strings.properties" to "marble.level=Level %s: %s\nshared=project\n")

        assertTrue(ProjectStrings.load(strings, projectDir))

        assertEquals("Level 1: Start", strings.getString("marble.level", "1", "Start"))
        assertEquals("project", strings.getString("shared"))
        assertEquals("Paused", strings.getString("pause.title"))
    }

    @Test
    fun Load_ATranslationFallsBackToTheDefaultTextForMissingKeys() {
        val strings = gameStrings()
        val projectDir = project(
            "Marble",
            "strings.properties" to "marble.over=GAME OVER\nmarble.win=YOU WIN!\n",
            "strings_fr.properties" to "marble.over=PARTIE TERMINÉE\n",
        )
        ProjectStrings.load(strings, projectDir)

        strings.setLocale("fr-CA")

        assertEquals("PARTIE TERMINÉE", strings.getString("marble.over"))
        assertEquals("YOU WIN!", strings.getString("marble.win"))
        assertEquals("Pause", strings.getString("pause.title"))
    }

    @Test
    fun Load_AnotherProjectReplacesTheFirstOne() {
        val strings = gameStrings()
        ProjectStrings.load(strings, project("Marble", "strings.properties" to "marble.over=GAME OVER\n"))

        ProjectStrings.load(strings, project("FallingBlocks", "strings.properties" to "blocks.next=NEXT\n"))

        assertEquals("NEXT", strings.getString("blocks.next"))
        assertFalse(strings.hasString("marble.over"))
    }

    @Test
    fun Load_AProjectWithoutATableDropsThePreviousOne() {
        val strings = gameStrings()
        ProjectStrings.load(strings, project("Marble", "strings.properties" to "marble.over=GAME OVER\n"))

        assertFalse(ProjectStrings.load(strings, project("Empty")))

        assertFalse(strings.hasString("marble.over"))
        assertEquals("Paused", strings.getString("pause.title"))
    }

    @Test
    fun Unload_KeepsTheEngineTables() {
        val strings = gameStrings()
        ProjectStrings.load(strings, project("Marble", "strings.properties" to "shared=project\n"))

        ProjectStrings.unload(strings)

        assertEquals("engine", strings.getString("shared"))
    }

    @Test
    fun PackInputs_PacksTheTableAndItsTranslationsUnderThePackDir() {
        val projectDir = project(
            "Marble",
            "strings.properties" to "a=A\n",
            "strings_fr.properties" to "a=AA\n",
            "other.properties" to "b=B\n",
            "strings_backup.properties" to "c=C\n",
        )

        val inputs = ProjectStrings.packInputs(projectDir)

        assertEquals(listOf("strings/game/strings.properties", "strings/game/strings_fr.properties"), inputs.map { it.relativePath })
        assertTrue(inputs.all { it.type == PackedStrings.TYPE })
        assertTrue(ProjectStrings.packInputs(project("Empty")).isEmpty())
    }

    @Test
    fun PackInputs_TheGameReadsThemBackWithTheEngineTables() {
        val projectDir = project(
            "Marble",
            "strings.properties" to "marble.over=GAME OVER\nmarble.win=YOU WIN!\n",
            "strings_fr.properties" to "marble.over=PARTIE TERMINÉE\n",
        )
        val packed = (PackedStrings.inputs(engineTables()) + ProjectStrings.packInputs(projectDir))
            .associate { it.relativePath to it.bytes }
        val strings = StringManager(mockk(relaxed = true), logSource = "game")

        assertTrue(strings.addStrings(PackedStrings.source(packed)))
        assertEquals("GAME OVER", strings.getString("marble.over"))
        assertEquals("Paused", strings.getString("pause.title"))
        strings.setLocale("fr")
        assertEquals("PARTIE TERMINÉE", strings.getString("marble.over"))
        assertEquals("YOU WIN!", strings.getString("marble.win"))
        assertEquals("Pause", strings.getString("pause.title"))
    }

    @Test
    fun Export_ShipsTheProjectTablesAndTheGameReadsThem() {
        val projectDir = project(
            "FallingBlocks",
            "strings.properties" to "blocks.next=NEXT\n",
            "strings_fr.properties" to "blocks.next=SUIVANT\n",
        )
        val file = File(projectDir, "FallingBlocks.skateproject").also { it.writeText("{}") }
        val packer = AssetsPacker(mockk(relaxed = true), engineTables())
        val project = Project(
            name = "FallingBlocks", projectPath = file.absolutePath, defaultScene = "", scenesPath = emptyList(),
        )
        assertTrue(packer.pack(project, onlyReferenced = false))

        val bin = File(projectDir, AssetsPacker.BUILDS_DIR + "/" + AssetsPacker.BIN_FILE).readBytes()
        val header = ByteBuffer.wrap(bin, 0, 4).int + 4
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(4, header).toString(Charsets.UTF_8))
        val resolver = AssetsResolver(Serializer(), mockk(relaxed = true)).also { it.initialize(atlas, bin, header) }
        val strings = StringManager(mockk(relaxed = true), logSource = "game")
        assertTrue(strings.addStrings(PackedStrings.source(resolver.readAll(PackedStrings::isTable))))

        assertEquals("NEXT", strings.getString("blocks.next"))
        assertEquals("Paused", strings.getString("pause.title"))
        strings.setLocale("fr")
        assertEquals("SUIVANT", strings.getString("blocks.next"))
    }

    @Test
    fun ProjectRuntime_LoadsTheTablesFromTheFolderAndDropsThemOnReset() {
        val engine = Engine()
        val runtime = ProjectRuntime(engine, PostProcessConfig())
        val projectDir = project("Marble", "strings.properties" to "marble.over=GAME OVER\n")
        val project = Project(name = "Marble", projectPath = File(projectDir, "Marble.skateproject").path, defaultScene = "", scenesPath = emptyList())
        try {
            runtime.apply(project, packed = false)
            assertEquals("GAME OVER", engine.gameStrings.getString("marble.over"))
        } finally {
            runtime.reset()
        }
        assertFalse(engine.gameStrings.hasString("marble.over"))
    }

    @Test
    fun ProjectRuntime_PackedGamesTakeTheirTextFromThePack() {
        val engine = Engine()
        val runtime = ProjectRuntime(engine, PostProcessConfig())
        val projectDir = project("Marble", "strings.properties" to "marble.over=GAME OVER\n")
        val project = Project(name = "Marble", projectPath = File(projectDir, "Marble.skateproject").path, defaultScene = "", scenesPath = emptyList())
        try {
            runtime.apply(project, packed = true)
            assertFalse(engine.gameStrings.hasString("marble.over"))
        } finally {
            runtime.reset()
        }
    }
}
