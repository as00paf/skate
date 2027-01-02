package com.pafoid.skate.templates

import com.pafoid.skate.editor.project.ProjectFileReader
import com.pafoid.skate.editor.vcs.JGitVcsService
import com.pafoid.skate.editor.vcs.VcsAuthor
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.render.rhi.GraphicsBackend
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import com.pafoid.skate.engine.utils.ExportOptions
import com.pafoid.skate.engine.utils.ExportTarget
import com.pafoid.skate.engine.utils.ProjectExporter
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.nio.file.Files
import java.util.Locale
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProjectCreatorTest {

    private val dir: File = Files.createTempDirectory("skate-creator").toFile()
    private val prefabs = mockk<PrefabsGenerator>(relaxed = true).also {
        every { it.spawnDefaultsSync() } answers { listOf(GameObject("Skater"), GameObject("Skateboard")) }
        every { it.spawn(any(), any(), any()) } answers { GameObject("Prop") }
        every { it.referencesOnly() } returns it
    }
    private val author = VcsAuthor("Test", "test@example.com")

    private fun creator() = ProjectCreator(Serializer(), author = { author })

    private fun create(name: String = "Game", settings: NewProjectSettings = NewProjectSettings(EmptyTemplate.ID, copyEngineDefaults = false)) =
        creator().create(name, dir, settings, prefabs).getOrThrow()

    private fun read(projectDir: File, name: String) =
        ProjectFileReader.read(Serializer(AssetPaths().apply { projectRoot = projectDir }), File(projectDir, "$name.skateproject"))

    private fun png(name: String, bytes: ByteArray = byteArrayOf(1, 2, 3)) = File(dir, name).also { it.writeBytes(bytes) }

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun ProjectCreator_EmptyTemplateWritesAProjectTheReaderDecodes() {
        val project = create()
        val projectDir = File(dir, "Game")
        val read = read(projectDir, "Game")
        assertEquals("Game", read.name)
        assertEquals(listOf("MainScene.scene"), read.scenesPath.map { File(it).name })
        assertEquals(EngineDefaults.Textures.APP_ICON, read.iconPath)
        assertTrue(File(projectDir, "Scenes/MainScene.scene").isFile)
        assertTrue(File(project.projectPath).isAbsolute, "the returned project keeps absolute paths")
        val saved = File(projectDir, "Game.skateproject").readText()
        assertFalse(saved.contains(projectDir.absolutePath.replace("\\", "\\\\")), "saved project-relative")
        assertTrue(File(projectDir, "Assets/strings.properties").readText().startsWith("project.name=Game"))
        assertTrue(read.fullscreen, "a new project exports fullscreen")
        assertTrue(Regex("\"fullscreen\"\\s*:\\s*true").containsMatchIn(saved), "written to the .skateproject")
    }

    @Test
    fun ProjectCreator_SettingsBecomeProjectFields() {
        val splash = png("logo.PNG")
        create(settings = NewProjectSettings(
            EmptyTemplate.ID, targetFps = 60, physicsBackend = PhysicsBackend.JOLT, graphicsBackend = GraphicsBackend.VULKAN,
            splashImage = splash, copyEngineDefaults = false,
        ))
        val projectDir = File(dir, "Game")
        val project = read(projectDir, "Game")
        assertEquals(60, project.targetFps)
        assertEquals(PhysicsBackend.JOLT, project.physicsBackend)
        assertEquals(GraphicsBackend.VULKAN, project.graphicsBackend)
        val copied = File(ProjectLayout.assetsDir(projectDir), "Textures/splash.png")
        assertTrue(copied.isFile)
        assertEquals(copied.canonicalFile, File(project.splashPath).canonicalFile)
    }

    @Test
    fun ProjectCreator_ANewSkateProjectExportsItsVideoEncoder() {
        create("Skate", NewProjectSettings(SkateGameTemplate.ID, copyEngineDefaults = false))
        assertTrue(read(File(dir, "Skate"), "Skate").includeVideoExport)
    }

    @Test
    fun ProjectCreator_EveryTemplateTextHasAFrenchVersionWithTheSameValues() {
        for (template in TemplateRegistry.all()) {
            val settings = NewProjectSettings(template.id, copyEngineDefaults = false, versionControl = false)
            val projectDir = creator().prepare(template.id, dir, settings).getOrThrow()
            fun texts(file: String) = Properties()
                .also { File(ProjectLayout.assetsDir(projectDir), file).takeIf(File::isFile)?.reader()?.use(it::load) }
                .entries.associate { (key, text) -> "$key" to values("$text") }
            val english = texts(ProjectLayout.STRINGS_FILE)
            assertEquals(english, texts(Instructions.FR_STRINGS_FILE), template.id)
        }
    }

    @Test
    fun ProjectCreator_ANewProject_ExportsAGameThatStartsInThePlayersLanguage() {
        create()
        val project = read(File(dir, "Game"), "Game")

        val result = ProjectExporter(mockk(relaxed = true)).export(project, ExportOptions(ExportTarget.PACK_ONLY))

        assertTrue(result.success, "$result")
        val game = GameSettingsStore(gameSettingsFileIn(result.outputDir), mockk(relaxed = true)).settings
        assertEquals(listOf("en", "fr"), game.supportedLanguages)
        assertEquals("fr", game.startLocale(game.supportedLanguages, Locale.CANADA_FRENCH))
        assertEquals("en", game.startLocale(game.supportedLanguages, Locale.JAPAN))
    }

    private fun values(text: String) = Regex("%s|\\{action:[^}]+\\}").findAll(text).map { it.value }.sorted().toList()

    @Test
    fun ProjectCreator_SplashClashGetsANumberedName() {
        val projectDir = File(dir, "Game")
        File(projectDir, "Assets/Textures").mkdirs()
        File(projectDir, "Assets/Textures/splash.png").writeBytes(byteArrayOf(9))
        create(settings = NewProjectSettings(EmptyTemplate.ID, splashImage = png("s.png"), copyEngineDefaults = false))
        assertEquals("splash_2.png", File(read(projectDir, "Game").splashPath).name)
        assertEquals(9, File(projectDir, "Assets/Textures/splash.png").readBytes().single().toInt(), "the user's file is kept")
    }

    @Test
    fun ProjectCreator_RefusesAnExistingProjectButAcceptsANonEmptyFolder() {
        File(dir, "Game").mkdirs()
        File(dir, "Game/notes.txt").writeText("mine")
        create()
        assertEquals("mine", File(dir, "Game/notes.txt").readText())
        val again = creator().create("Game", dir, NewProjectSettings(EmptyTemplate.ID, copyEngineDefaults = false), prefabs)
        assertTrue(again.isFailure)
        assertTrue(again.exceptionOrNull().orFail().message.orFail().contains("already exists"))
    }

    @Test
    fun ProjectCreator_ReportsInvalidSettings() {
        val problems = creator().problems("Bad:Name", File(dir, "missing"), NewProjectSettings("nope", targetFps = 5, splashImage = png("a.gif")))
        assertEquals(5, problems.size, problems.toString())
    }

    @Test
    fun ProjectCreator_CopyModeCopiesTheEngineDefaultsAndReferenceModeDoesNot() {
        create("Copy", NewProjectSettings(EmptyTemplate.ID, copyEngineDefaults = true))
        create("Ref", NewProjectSettings(EmptyTemplate.ID, copyEngineDefaults = false))
        assertTrue(File(dir, "Copy/Assets/Models/cube.obj").isFile)
        assertFalse(File(dir, "Ref/Assets/Models/cube.obj").exists())
        assertTrue(File(dir, "Ref/Assets/Shaders/shader_3d_default.glsl").isFile, "basic shaders in both modes")
    }

    @Test
    fun ProjectCreator_AiFilesOnlyWhenSelectedAndExistingFilesKept() {
        create("Plain")
        assertFalse(File(dir, "Plain/AGENTS.md").exists())

        File(dir, "Ai/.github").mkdirs()
        File(dir, "Ai/.github/copilot-instructions.md").writeText("mine")
        create("Ai", NewProjectSettings(FallingBlocksTemplate.ID, includeAiFiles = true, copyEngineDefaults = false))
        val agents = File(dir, "Ai/AGENTS.md").readText()
        assertTrue(agents.contains("# Ai:") && agents.contains("`falling-blocks` template"),
            agents.lines().take(3).toString())
        assertFalse(agents.contains("{{"))
        assertTrue(File(dir, "Ai/.claude/skills/skate-project/SKILL.md").readText().replace("\r\n", "\n").startsWith("---\nname: skate-project"))
        assertEquals("mine", File(dir, "Ai/.github/copilot-instructions.md").readText())
    }

    @Test
    fun ProjectCreator_VersionControlInitialisesAndCommitsTheProject() {
        create("Plain")
        assertFalse(File(dir, "Plain/.git").exists())
        assertFalse(File(dir, "Plain/.gitignore").exists())

        create("Repo", NewProjectSettings(EmptyTemplate.ID, versionControl = true, copyEngineDefaults = false))
        val repo = File(dir, "Repo")
        assertTrue(File(repo, ".gitignore").readText().contains("Builds/"))
        assertTrue(File(repo, ".gitattributes").isFile)
        val vcs = JGitVcsService(repo)
        assertTrue(vcs.isRepository())
        assertEquals(1, vcs.log(10).size)
        assertTrue(vcs.status().isEmpty(), "everything is in the first commit: ${vcs.status()}")
    }

    @Test
    fun NewProjectSettings_ValidatesFpsAndSplash() {
        assertTrue(NewProjectSettings.isValidTargetFps(0))
        assertTrue(NewProjectSettings.isValidTargetFps(15) && NewProjectSettings.isValidTargetFps(240))
        assertFalse(NewProjectSettings.isValidTargetFps(14) || NewProjectSettings.isValidTargetFps(241))
        assertTrue(NewProjectSettings.isValidSplash(null))
        assertTrue(NewProjectSettings.isValidSplash(png("a.jpg")))
        assertFalse(NewProjectSettings.isValidSplash(png("a.bmp")))
        assertFalse(NewProjectSettings.isValidSplash(File(dir, "missing.png")))
    }
}
